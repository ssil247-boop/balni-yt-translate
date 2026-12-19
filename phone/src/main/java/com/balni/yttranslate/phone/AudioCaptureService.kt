package com.balni.yttranslate.phone

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.balni.yttranslate.shared.audio.AudioSpec
import com.balni.yttranslate.shared.audio.VadGate
import com.balni.yttranslate.shared.caption.PipelineEvent
import com.balni.yttranslate.shared.caption.SubtitlePipeline
import com.balni.yttranslate.shared.caption.SubtitleTranslator
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 번역 중 도는 전경 서비스 — **`MediaProjection` + `AudioPlaybackCapture`** 로
 * 폰 내부 재생 소리(유튜브 등 `USAGE_MEDIA`)를 16kHz 모노 PCM 으로 읽는다.
 *
 * · 전경 서비스 타입 `mediaProjection` 정확히 선언 + Android 15/16 `onTimeout()` 안전 종료.
 * · 중지·오류·캡처 해제 시 `AudioRecord`·`MediaProjection` 세션을 **즉시 반납**한다
 *   (다른 앱 영상 소리가 끊기지 않게).
 * · 소리 읽기 스레드와 번역 스레드를 나눠, 번역이 느려도 소리 캡처가 멈추지 않게 한다
 *   (큐가 차면 오래된 조각부터 버려 지연을 줄인다).
 * · 무음 청크는 [SubtitlePipeline] 의 VAD 가 걸러 API 호출을 아끼고,
 *   연속 0 샘플이면 DRM·캡처 차단 안내를 띄운다.
 */
class AudioCaptureService : Service() {

    companion object {
        private const val TAG = "YtTranslateCapture"
        private const val CHANNEL_ID = "yttranslate_capture"
        private const val NOTIFICATION_ID = 202

        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"

        private const val QUEUE_CAPACITY = 40

        /** 100ms @ 16kHz — AudioRecord.read 한 번에 읽는 샘플 수 */
        private const val READ_SAMPLES_PER_CALL = 1600

        /** 지금 번역(캡처) 중인가 */
        @Volatile
        var isActive: Boolean = false
            private set

        @Volatile
        var instance: AudioCaptureService? = null
            private set

        /** 결과 토큰(MediaProjection 권한 결과)을 넘겨 번역을 시작한다. */
        fun start(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, AudioCaptureService::class.java)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_RESULT_DATA, data)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, AudioCaptureService::class.java))
            } catch (_: Exception) {
            }
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val frameQueue = ArrayBlockingQueue<ShortArray>(QUEUE_CAPACITY)
    private val stopping = AtomicBoolean(false)

    private var projection: MediaProjection? = null
    private var projectionCallback: MediaProjection.Callback? = null
    private var audioRecord: AudioRecord? = null
    private var recordThread: Thread? = null
    private var workerThread: Thread? = null
    private var pipeline: SubtitlePipeline? = null

    @Volatile
    private var running = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        TranslateRuntime.init(this)
        instance = this
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        TranslateRuntime.init(this)
        if (running) {
            // 이미 번역 중 — 새 요청은 무시한다(권한 토큰은 한 번만 쓸 수 있다)
            return START_NOT_STICKY
        }
        stopping.set(false)
        try {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification("번역 준비 중…"), type)
        } catch (e: Exception) {
            Log.w(TAG, "전경 서비스 전환 실패: ${e.message}")
            failStart("번역을 시작하지 못했습니다 — 화면·오디오 캡처 권한을 확인해 주세요")
            return START_NOT_STICKY
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        if (resultCode != Activity.RESULT_OK || data == null) {
            failStart("화면·오디오 캡처 권한이 취소되었습니다")
            return START_NOT_STICKY
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            failStart("오디오 권한이 필요합니다 — 번역 시작을 다시 눌러 마이크 권한을 허용해 주세요")
            return START_NOT_STICKY
        }
        return try {
            val manager = getSystemService(MediaProjectionManager::class.java)
            val mp = manager?.getMediaProjection(resultCode, data)
            if (mp == null) {
                failStart("화면·오디오 캡처 세션을 만들지 못했습니다 — 다시 시도해 주세요")
                START_NOT_STICKY
            } else {
                startCapture(mp)
                START_NOT_STICKY
            }
        } catch (e: Exception) {
            Log.w(TAG, "캡처 시작 오류: ${e.message}", e)
            CrashRecorder.append(this, Thread.currentThread().name, e)
            failStart("오디오 캡처를 시작하지 못했습니다: ${e.message ?: "알 수 없는 오류"}")
            START_NOT_STICKY
        }
    }

    private fun failStart(message: String) {
        isActive = false
        running = false
        TranslateRuntime.onCaptureStopped(message)
        stopForegroundCompat()
        try {
            (getSystemService(NOTIFICATION_SERVICE) as? NotificationManager)?.cancel(NOTIFICATION_ID)
        } catch (_: Exception) {
        }
        stopSelf()
    }

    private fun startCapture(mp: MediaProjection) {
        projection = mp
        val callback = object : MediaProjection.Callback() {
            override fun onStop() {
                Log.i(TAG, "MediaProjection onStop — 캡처 세션 종료됨")
                mainHandler.post { stopCapture("화면 캡처가 중지되었습니다") }
            }
        }
        projectionCallback = callback
        mp.registerCallback(callback, mainHandler)

        val config = AudioPlaybackCaptureConfiguration.Builder(mp)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(AudioSpec.SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()
        val minBuf = AudioRecord.getMinBufferSize(
            AudioSpec.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val bufferBytes = maxOf(minBuf * 2, AudioSpec.SAMPLE_RATE * AudioSpec.BYTES_PER_SAMPLE * 2)
        val record = try {
            AudioRecord.Builder()
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufferBytes)
                .setAudioPlaybackCaptureConfig(config)
                .build()
        } catch (e: Exception) {
            throw IllegalStateException("AudioRecord 를 만들지 못했습니다 (${e.message ?: "권한·정책 제한"})")
        }
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            try { record.release() } catch (_: Exception) {}
            throw IllegalStateException("AudioRecord 초기화 실패 — 다른 앱이 마이크를 쓰는 중이거나 캡처가 제한됨")
        }
        audioRecord = record
        running = true
        isActive = true
        frameQueue.clear()

        val translator = SubtitleTranslator { chunk -> TranslateRuntime.translate(chunk) }
        pipeline = SubtitlePipeline(translator, TranslateRuntime.prefs.subtitleOptions())
        updateNotification("번역 중 · 안드로이드 내부 소리를 읽습니다")
        TranslateRuntime.onCaptureStarted()

        recordThread = Thread({ captureLoop(record) }, "yt-capture").apply { start() }
        workerThread = Thread({ workerLoop() }, "yt-translate").apply { start() }
        Log.i(TAG, "오디오 캡처 시작 — 16kHz mono PCM, 청크 ${TranslateRuntime.prefs.chunkIntervalMs}ms")
    }

    private fun captureLoop(record: AudioRecord) {
        val readBuf = ShortArray(READ_SAMPLES_PER_CALL)
        try {
            record.startRecording()
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                mainHandler.post { stopCapture("오디오 캡처를 시작하지 못했습니다 — 다른 앱이 소리를 쓰고 있는지 확인해 주세요") }
                return
            }
            while (running) {
                val n = try {
                    record.read(readBuf, 0, readBuf.size)
                } catch (e: Exception) {
                    Log.w(TAG, "AudioRecord.read 예외: ${e.message}")
                    -1
                }
                if (n > 0) {
                    val copy = readBuf.copyOf(n)
                    // 번역이 느려 큐가 가득 차면 가장 오래된 조각을 버리고 최신 소리를 넣는다 (지연 최소화)
                    if (!frameQueue.offer(copy)) {
                        frameQueue.poll()
                        frameQueue.offer(copy)
                    }
                } else if (n < 0) {
                    if (running) {
                        Log.w(TAG, "AudioRecord.read 오류 코드 $n")
                        mainHandler.post { stopCapture("오디오 캡처가 중단되었습니다 (오류 $n)") }
                    }
                    break
                }
            }
        } catch (e: Exception) {
            if (running) {
                Log.w(TAG, "캡처 루프 오류: ${e.message}", e)
                mainHandler.post { stopCapture("오디오 캡처 오류: ${e.message ?: "알 수 없는 오류"}") }
            }
        }
    }

    private fun workerLoop() {
        while (running || frameQueue.isNotEmpty()) {
            val samples = try {
                frameQueue.poll(200, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                break
            } ?: continue
            try {
                val pipe = pipeline ?: continue
                // 설정이 바뀌었으면 다음 청크부터 반영
                pipe.updateOptions(TranslateRuntime.prefs.subtitleOptions())
                handleEvents(pipe.push(samples))
            } catch (e: Exception) {
                Log.w(TAG, "번역 처리 오류: ${e.message}", e)
                CrashRecorder.append(this, Thread.currentThread().name, e)
            }
        }
    }

    private fun handleEvents(events: List<PipelineEvent>) {
        for (ev in events) {
            when (ev) {
                is PipelineEvent.Subtitle -> {
                    TranslateRuntime.onSubtitle(ev.item)
                    val lang = if (ev.item.badge.isBlank()) "" else "${ev.item.badge} "
                    updateNotification("번역 중 · $lang${ev.item.oneLine.take(36)}")
                }
                is PipelineEvent.SkippedSilence -> {
                    TranslateRuntime.onAudioLevel(VadGate.levelPercent(ev.rms))
                }
                is PipelineEvent.CaptureBlocked -> {
                    TranslateRuntime.onCaptureBlocked(ev.message)
                    updateNotification("⚠ 캡처 차단 — DRM 영상은 자막을 읽을 수 없어요")
                }
                is PipelineEvent.CaptureRecovered -> {
                    TranslateRuntime.onCaptureRecovered(ev.message)
                    updateNotification("번역 중 · 소리를 다시 감지했습니다")
                }
                is PipelineEvent.TranslateFailed -> {
                    TranslateRuntime.onTranslateFailed(ev.message)
                    updateNotification("번역 오류 · ${ev.message.take(36)}")
                }
                is PipelineEvent.NoSpeech -> Unit
            }
        }
    }

    /** 캡처 중지 — AudioRecord·MediaProjection 세션을 즉시 반납한다. 여러 번 불려도 안전하다. */
    private fun stopCapture(reason: String) {
        if (!stopping.compareAndSet(false, true)) return
        val wasActive = isActive
        running = false
        isActive = false

        try {
            val rec = audioRecord
            if (rec != null) {
                try {
                    if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) rec.stop()
                } catch (_: Exception) {
                }
                try { rec.release() } catch (_: Exception) {}
            }
        } catch (_: Exception) {
        }
        audioRecord = null

        try { projectionCallback?.let { cb -> projection?.unregisterCallback(cb) } } catch (_: Exception) {}
        try { projection?.stop() } catch (_: Exception) {}
        projectionCallback = null
        projection = null

        frameQueue.clear()
        pipeline = null

        if (wasActive) TranslateRuntime.onCaptureStopped(reason)
        stopForegroundCompat()
        try {
            (getSystemService(NOTIFICATION_SERVICE) as? NotificationManager)?.cancel(NOTIFICATION_ID)
        } catch (_: Exception) {
        }
        stopSelf()
        Log.i(TAG, "캡처 중지 — AudioRecord·MediaProjection 반납 완료 ($reason)")
    }

    override fun onDestroy() {
        try {
            stopCapture("")
        } catch (e: Exception) {
            Log.w(TAG, "onDestroy 정리 오류: ${e.message}")
        }
        if (instance === this) instance = null
        super.onDestroy()
    }

    /**
     * Android 15/16 — 전경 서비스 시간 초과로 시스템이 정리를 요청하면 예외 없이 안전하게 종료한다
     * (캡처 세션 반납 · 전경 알림 반납).
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "포그라운드 서비스 onTimeout(startId=$startId, type=$fgsType) — 안전 종료")
        try {
            stopCapture("시간 초과로 번역을 멈췄습니다")
        } catch (e: Exception) {
            Log.w(TAG, "onTimeout 정리 실패: ${e.message}")
            try { stopSelf() } catch (_: Exception) {}
        }
    }

    private fun stopForegroundCompat() {
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
            try {
                @Suppress("DEPRECATION")
                stopForeground(true)
            } catch (_: Exception) {
            }
        }
    }

    // ── 알림 ─────────────────────────────────────────────────────────

    private fun createChannel() {
        try {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID, "번역 중 상태", NotificationManager.IMPORTANCE_LOW
            ).apply { description = "폰 내부 소리를 읽어 안경 상단 자막으로 보내는 동안 표시" }
            nm?.createNotificationChannel(channel)
        } catch (_: Exception) {
        }
    }

    private fun buildNotification(text: String): Notification {
        val pending = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("Balni 유튜브영상번역 · 번역 중")
            .setContentText(text)
            .setContentIntent(pending)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun updateNotification(text: String) {
        if (!running) return
        try {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, buildNotification(text))
        } catch (_: Exception) {
        }
    }

}
