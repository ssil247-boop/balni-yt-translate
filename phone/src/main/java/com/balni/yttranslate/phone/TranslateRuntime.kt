package com.balni.yttranslate.phone

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.balni.yttranslate.shared.audio.AudioInputSource
import com.balni.yttranslate.shared.audio.PcmChunk
import com.balni.yttranslate.shared.caption.SubtitleItem
import com.balni.yttranslate.shared.engine.TranslationOutput
import com.balni.yttranslate.shared.protocol.ApkStartInfo
import com.balni.yttranslate.shared.protocol.GlassesVersion
import com.balni.yttranslate.shared.protocol.Protocol
import com.balni.yttranslate.shared.protocol.SubtitleMessage
import com.balni.yttranslate.shared.protocol.TranslateStatus
import com.balni.yttranslate.shared.protocol.YtTranslateCodec
import com.balni.yttranslate.shared.update.ApkTransfer
import com.balni.yttranslate.shared.update.UpdatePolicy
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * 폰 앱의 중심 런타임 — 설정(Prefs) · 블루투스 SPP 서버 · 업데이트 · 번역 상태를 한곳에서 잇는다.
 * 화면(MainActivity·SettingsActivity)과 `AudioCaptureService` 가 모두 이 객체를 통한다.
 */
object TranslateRuntime {

    private const val TAG = "YtTranslateRuntime"
    private const val AUTO_PUSH_DELAY_MS = 1_800L

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    private var appContext: Context? = null

    lateinit var prefs: Prefs
        private set
    lateinit var glassesLink: GlassesLink
        private set
    lateinit var updater: UpdateManager
        private set

    @Volatile
    var apkPushRunning: Boolean = false
        private set

    @Volatile
    private var autoPushInFlight = false

    // ── 화면이 읽는 상태 ─────────────────────────────────────────────

    /** 번역(소리 캡처) 중인가 */
    @Volatile
    var capturing: Boolean = false
        private set

    /** 연속 0 샘플 — DRM·캡처 차단 안내를 띄울 상태인가 */
    @Volatile
    var captureBlocked: Boolean = false
        private set

    /** 마지막 안내 (차단·복구·중지 사유) */
    @Volatile
    var lastNotice: String = ""
        private set

    /** v1.1 — 지금 번역 중인 캡처의 입력 소스 (내부 소리 / 마이크 듣기) */
    @Volatile
    var activeSource: AudioInputSource = AudioInputSource.INTERNAL
        private set

    /** 마지막 번역 실패 문구 (API 키 없음·한도 초과·네트워크 등) */
    @Volatile
    var lastError: String = ""
        private set

    /** 0..100 표시용 소리 크기 */
    @Volatile
    var audioLevel: Int = 0
        private set

    /** 최근 번역 자막 */
    @Volatile
    var lastSubtitle: SubtitleItem? = null
        private set

    val context: Context get() = appContext ?: error("TranslateRuntime.init 이 먼저 불려야 한다")

    @Synchronized
    fun init(context: Context) {
        if (appContext != null) return
        val app = context.applicationContext
        appContext = app
        prefs = Prefs(app)
        glassesLink = GlassesLink(
            context = app,
            onClientChanged = { onLinkClientsChanged() },
            onMessage = { line -> onGlassesMessage(line) }
        )
        updater = UpdateManager(app, prefs)
        lastSubtitle = prefs.lastSubtitle()
    }

    // ── 번역 (서비스 작업 스레드가 부른다) ───────────────────────────

    /** 지금 설정의 엔진·키로 한 청크를 번역한다. */
    fun translate(chunk: PcmChunk): TranslationOutput? = prefs.newTranslator().translate(chunk)

    fun onSubtitle(item: SubtitleItem) {
        lastSubtitle = item
        lastNotice = ""
        lastError = ""
        try {
            prefs.saveLastSubtitle(item)
        } catch (_: Exception) {
        }
        val o = prefs.subtitleOptions()
        val message = SubtitleMessage.from(
            item = item,
            fontSizeKey = o.fontSize.key,
            maxLines = o.maxLines,
            durationMs = o.durationMs,
            showOriginal = o.showOriginal,
            showBadge = o.showBadge,
            sentAt = System.currentTimeMillis()
        )
        val json = YtTranslateCodec.encodeSubtitle(message)
        try {
            glassesLink.broadcastSubtitle(json)
        } catch (e: Exception) {
            Log.w(TAG, "안경 자막 전송 실패: ${e.message}")
        }
        val lang = if (item.badge.isBlank()) "" else "${item.badge} "
        prefs.lastStatus = "자막 · $lang${item.oneLine.take(60)}"
        notifyChanged()
    }

    fun onCaptureBlocked(message: String) {
        captureBlocked = true
        lastError = ""
        lastNotice = message
        prefs.lastStatus = message
        try {
            glassesLink.broadcast(YtTranslateCodec.encodeStatus(TranslateStatus(text = message, message = "capture_blocked")))
        } catch (_: Exception) {
        }
        notifyChanged()
    }

    fun onCaptureRecovered(message: String) {
        captureBlocked = false
        lastNotice = message
        prefs.lastStatus = message
        try {
            glassesLink.broadcast(YtTranslateCodec.encodeClear())
        } catch (_: Exception) {
        }
        notifyChanged()
    }

    fun onTranslateFailed(message: String) {
        lastError = message
        lastNotice = message
        prefs.lastStatus = message
        notifyChanged()
    }

    fun onAudioLevel(level: Int) {
        audioLevel = level
    }

    fun onCaptureStarted(source: AudioInputSource = AudioInputSource.INTERNAL) {
        capturing = true
        activeSource = source
        captureBlocked = false
        lastError = ""
        lastNotice = ""
        audioLevel = 0
        notifyChanged()
    }

    /** 화면이 쓰는 현재 입력 소스 — 번역 중이면 실제 캡처 소스, 아니면 설정값 */
    fun currentSourceForUi(): AudioInputSource =
        if (capturing) activeSource else prefs.inputSource

    fun onCaptureStopped(reason: String = "") {
        capturing = false
        captureBlocked = false
        audioLevel = 0
        if (reason.isNotBlank()) {
            lastNotice = reason
            prefs.lastStatus = reason
        }
        notifyChanged()
    }

    // ── 안경 SPP 연결 ────────────────────────────────────────────────

    fun isLinkOn(): Boolean = prefs.glassesLinkOn
    fun linkClientCount(): Int = if (::glassesLink.isInitialized) glassesLink.clientCount else 0

    fun startLink(context: Context) {
        init(context)
        prefs.glassesLinkOn = true
        GlassesLinkService.start(context.applicationContext)
        notifyChanged()
    }

    fun stopLink(context: Context) {
        init(context)
        prefs.glassesLinkOn = false
        try { glassesLink.broadcast(YtTranslateCodec.encodeClear()) } catch (_: Exception) {}
        glassesLink.stop()
        GlassesLinkService.stop(context.applicationContext)
        notifyChanged()
    }

    /** GlassesLinkService 가 전경 서비스로 뜰 때 부른다. */
    fun onLinkServiceStarted(context: Context) {
        init(context)
        if (!prefs.glassesLinkOn) {
            GlassesLinkService.stop(context.applicationContext)
            return
        }
        if (!glassesLink.isRunning) glassesLink.start()
        GlassesLinkService.refresh()
    }

    fun onLinkServiceStopped() {
        if (::glassesLink.isInitialized) glassesLink.stop()
    }

    private fun onLinkClientsChanged() {
        GlassesLinkService.refresh()
        notifyChanged()
        if (linkClientCount() > 0) {
            mainHandler.postDelayed({ maybeAutoPushGlasses("안경 연결") }, AUTO_PUSH_DELAY_MS)
        }
    }

    private fun onGlassesMessage(line: String) {
        when (YtTranslateCodec.typeOf(line)) {
            Protocol.MessageType.HELLO -> {
                glassesLink.broadcast(
                    YtTranslateCodec.encodeStatus(TranslateStatus(text = prefs.lastStatus, count = 0))
                )
                mainHandler.postDelayed({ maybeAutoPushGlasses("hello") }, AUTO_PUSH_DELAY_MS)
            }
            Protocol.MessageType.NEXT -> {
                glassesLink.replayJson?.let { glassesLink.broadcast(it) }
            }
            Protocol.MessageType.VERSION_INFO -> {
                val version: GlassesVersion = YtTranslateCodec.decodeVersionInfo(line) ?: return
                prefs.glassesVersionCode = version.versionCode
                prefs.glassesVersionName = version.versionName
                Log.i(TAG, "안경 앱 버전: ${version.versionCode} (${version.versionName})")
                maybeAutoPushGlasses("안경 버전 보고")
                notifyChanged()
            }
            Protocol.MessageType.APK_RESULT -> {
                val result = YtTranslateCodec.decodeApkResult(line) ?: return
                prefs.lastStatus = if (result.ok) {
                    val v = prefs.lastPushedGlassesVersionCode
                    "안경 앱 도착 — 안경 화면에서 설치를 확인하세요" + if (v > 0) " (v$v)" else ""
                } else {
                    "안경 앱 확인 실패: ${result.message.ifBlank { "다시 시도해 주세요" }}"
                }
                notifyChanged()
            }
            else -> Unit
        }
    }

    // ── 안경 앱 무선 펌업 (자동 펌업 기본 ON · 새 내려받기는 비밀번호 게이트) ──

    /**
     * 안경이 연결되면(연결 직후 · hello · version_info) `연결 시 안경 자동 펌업`(기본 ON)에 따라
     * 최신 릴리스의 안경 APK 를 스스로 전송한다.
     * **다만 이미 내려받아 둔 APK 만** 보낸다 — 새 내려받기는 ⚙ → 🔄 펌업의 비밀번호 게이트를 거친 수동 경로만.
     */
    fun maybeAutoPushGlasses(reason: String) {
        if (apkPushRunning || autoPushInFlight) return
        if (!prefs.autoPushGlasses) return
        if (glassesLink.clientCount <= 0) return
        autoPushInFlight = true
        executor.execute {
            try {
                val release = updater.fetchReleaseBlocking() ?: return@execute
                val code = release.versionCode
                val asset = release.glassesApk ?: return@execute
                val downloaded = updater.cachedApk(asset.name, code) != null
                val should = UpdatePolicy.shouldPushGlasses(
                    glassesVersionCode = prefs.glassesVersionCode,
                    remoteVersionCode = code,
                    autoPushEnabled = prefs.autoPushGlasses,
                    glassesConnected = glassesLink.clientCount > 0,
                    alreadyPushedVersionCode = prefs.lastPushedGlassesVersionCode,
                    alreadyDownloaded = downloaded
                )
                Log.i(
                    TAG,
                    "자동 펌업 판단($reason): 안경=${prefs.glassesVersionCode} 원격=$code " +
                        "이미보냄=${prefs.lastPushedGlassesVersionCode} 받아둠=$downloaded → $should"
                )
                if (should) mainHandler.post { if (!apkPushRunning) startGlassesUpdate(manual = false) }
            } catch (e: Exception) {
                Log.w(TAG, "자동 펌업 판단 오류: ${e.message}")
            } finally {
                autoPushInFlight = false
            }
        }
    }

    /** 비밀번호 게이트를 통과한 수동 `안경 펌업` — 필요하면 새로 내려받아 안경으로 보낸다. */
    fun pushGlassesNow() {
        if (glassesLink.clientCount <= 0) {
            prefs.lastStatus = "안경이 연결되지 않았습니다 — 먼저 `ROKID 연결`을 켜세요"
            notifyChanged()
            return
        }
        startGlassesUpdate(manual = true)
    }

    private fun startGlassesUpdate(manual: Boolean) {
        if (apkPushRunning) {
            prefs.lastStatus = "이미 안경 앱을 보내는 중입니다"
            notifyChanged()
            return
        }
        if (glassesLink.clientCount <= 0) {
            prefs.lastStatus = "안경이 연결되지 않았습니다 — 먼저 `ROKID 연결`을 켜세요"
            notifyChanged()
            return
        }
        apkPushRunning = true
        prefs.lastStatus = if (manual) "안경 앱 준비 중…" else "새 안경 앱 자동 펌업 준비 중…"
        notifyChanged()

        executor.execute {
            var ok = false
            var message = ""
            try {
                val release = updater.fetchReleaseBlocking(force = true)
                val code = release?.versionCode ?: 0
                val asset = release?.glassesApk
                if (release == null || code <= 0) {
                    message = "릴리스 정보를 확인하지 못했습니다"
                } else if (asset == null) {
                    message = "릴리스에 안경 APK 가 없습니다"
                } else {
                    val download = updater.downloadBlocking(asset, code, { sent, total ->
                        prefs.lastStatus = UpdatePolicy.downloadProgressText(sent, total)
                        notifyChanged()
                    }, allowNetworkDownload = manual)
                    if (!download.ok || download.file == null) {
                        message = download.message
                    } else {
                        message = streamApkToGlasses(download.file, code, release.versionName)
                        ok = message.isBlank()
                        if (ok) {
                            prefs.lastPushedGlassesVersionCode = code
                            message = UpdatePolicy.transferDoneText("v${release.versionName}")
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "안경 펌업 실패", e)
                message = e.message ?: "알 수 없는 오류"
            } finally {
                val finalMessage = if (ok) message else UpdatePolicy.transferFailedText(message)
                prefs.lastStatus = finalMessage
                apkPushRunning = false
                notifyChanged()
            }
        }
    }

    private fun streamApkToGlasses(file: java.io.File, versionCode: Int, versionName: String): String {
        val bytes = file.readBytes()
        if (bytes.isEmpty()) return "APK 파일이 비어 있습니다"
        val total = ApkTransfer.totalChunks(bytes.size.toLong())
        val sha = ApkTransfer.sha256Hex(bytes)
        val start = YtTranslateCodec.encodeApkStart(
            ApkStartInfo(
                totalSize = bytes.size.toLong(),
                totalChunks = total,
                sha256 = sha,
                versionCode = versionCode,
                versionName = versionName,
                target = ApkStartInfo.TARGET_GLASSES
            )
        )
        if (glassesLink.broadcast(start) <= 0) return "안경이 연결되어 있지 않습니다"
        prefs.lastStatus = UpdatePolicy.transferProgressText(0, total)
        notifyChanged()
        var index = 0
        while (index < total) {
            val chunk = ApkTransfer.encodeChunk(bytes, index)
            if (glassesLink.broadcast(YtTranslateCodec.encodeApkChunk(index, chunk)) <= 0) {
                return "안경 연결이 끊겼습니다 ($index/$total)"
            }
            index++
            if (index % 20 == 0 || index == total) {
                prefs.lastStatus = UpdatePolicy.transferProgressText(index, total)
                notifyChanged()
            }
        }
        glassesLink.broadcast(YtTranslateCodec.encodeApkEnd())
        return ""
    }

    // ── UI 갱신 알림 ──────────────────────────────────────────────────

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    fun notifyChanged() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            dispatchListeners()
        } else {
            mainHandler.post { dispatchListeners() }
        }
    }

    private fun dispatchListeners() {
        for (l in listeners.toList()) {
            try {
                l()
            } catch (e: Exception) {
                Log.w(TAG, "listener 오류: ${e.message}")
            }
        }
    }
}
