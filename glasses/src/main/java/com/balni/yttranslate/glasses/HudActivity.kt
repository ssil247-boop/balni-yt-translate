package com.balni.yttranslate.glasses

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.balni.yttranslate.shared.protocol.SubtitleMessage
import com.balni.yttranslate.shared.update.ApkTransfer
import java.io.File

/**
 * 안경 앱 본 화면 — 폰이 보내는 한국어 자막을 480×640 **#00FF66 단색 녹색 HUD 의 위쪽**에만 보여 준다.
 *
 * · 한국어 더빙(TTS) 없음 — 소리를 내지 않고 화면에만 띄운다.
 * · 자막은 `durationMs`(3/5/8초) 동안 보이다가 사라진다.
 * · 한 번 탭: 폰에 마지막 자막 다시 요청 · 두 번 탭: 종료.
 */
class HudActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "YtTranslateHud"
        private const val RC_BT = 200
        private const val ROKID_DOUBLE_BACK_ACTION = "com.rokid.glass.homekey.doubleback"
        private const val CLOSING_MESSAGE = "Balni 유튜브영상번역을 종료합니다"
        private const val CLOSING_MS = 1_500L
        private const val EXIT_ON_STOP_DELAY_MS = 400L
        private const val STATUS_SHOW_MS = 6_000L
    }

    private lateinit var hudView: HudView
    private lateinit var btClient: BluetoothClient
    private var launchingExternal = false
    private var shuttingDown = false
    private val handler = Handler(Looper.getMainLooper())
    private var exitRunnable: Runnable? = null
    private val clearSubtitleRunnable = Runnable {
        hudView.state = hudView.state.cleared()
    }
    private val clearStatusRunnable = Runnable {
        hudView.state = hudView.state.copy(statusText = "", notice = "")
    }

    private val doubleBackReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ROKID_DOUBLE_BACK_ACTION) shutdown()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_hud)
        goFullscreen()
        hudView = findViewById(R.id.hudView)

        hudView.onSingleTap = { btClient.sendNext() }
        hudView.onDoubleTap = { shutdown() }

        btClient = BluetoothClient(
            context = this,
            onSubtitle = { message -> runOnUiThread { showSubtitle(message) } },
            onStatus = { text ->
                runOnUiThread {
                    if (text.isNotBlank()) {
                        hudView.state = hudView.state.copy(statusText = text)
                        handler.removeCallbacks(clearStatusRunnable)
                        handler.postDelayed(clearStatusRunnable, STATUS_SHOW_MS)
                    }
                }
            },
            onConnection = { connected ->
                runOnUiThread { hudView.state = hudView.state.copy(btConnected = connected) }
            },
            onClear = {
                runOnUiThread {
                    handler.removeCallbacks(clearSubtitleRunnable)
                    hudView.state = hudView.state.cleared()
                }
            },
            onApkProgress = { sent, total ->
                runOnUiThread {
                    hudView.state = hudView.state.withNotice("안경 앱 업데이트 중 ${ApkTransfer.progressPercent(sent, total)}%")
                }
            },
            onApkReady = { file, info ->
                runOnUiThread {
                    hudView.state = hudView.state.withNotice("안경 앱 v${info.versionCode} 준비 완료 — 설치 화면")
                    installApk(file)
                }
            },
            onApkFailed = { reason ->
                runOnUiThread {
                    hudView.state = hudView.state.withNotice("안경 앱 받기 실패: $reason")
                }
            },
            appVersionCode = BuildConfig.VERSION_CODE,
            appVersionName = BuildConfig.VERSION_NAME
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(doubleBackReceiver, IntentFilter(ROKID_DOUBLE_BACK_ACTION), Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(doubleBackReceiver, IntentFilter(ROKID_DOUBLE_BACK_ACTION))
        }
        requestPermissions()
        btClient.start()
    }

    /** 폰이 보낸 자막을 상단에 띄우고 `durationMs` 뒤에 지운다 */
    private fun showSubtitle(message: SubtitleMessage) {
        handler.removeCallbacks(clearSubtitleRunnable)
        handler.removeCallbacks(clearStatusRunnable)
        hudView.state = hudView.state.withSubtitle(message)
        val duration = message.durationMs.takeIf { it > 0 } ?: 5000L
        handler.postDelayed(clearSubtitleRunnable, duration)
        Log.d(TAG, "자막 표시: [${message.badge}] ${message.korean.take(30)} (${duration}ms)")
    }

    /** 폰이 보내 준 안경 앱 APK 를 패키지 설치 화면으로 넘긴다 */
    private fun installApk(file: File) {
        try {
            launchingExternal = true
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
            Log.i(TAG, "안경 앱 설치 화면을 열었습니다: ${file.name}")
        } catch (e: Exception) {
            launchingExternal = false
            Log.e(TAG, "설치 화면을 열지 못했습니다: ${e.message}")
            hudView.state = hudView.state.withNotice("설치 화면을 열지 못했습니다 — 폰에서 다시 보내 주세요")
        }
    }

    private fun requestPermissions() {
        val needed = ArrayList<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
                needed.add(Manifest.permission.BLUETOOTH_CONNECT)
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED)
                needed.add(Manifest.permission.BLUETOOTH_SCAN)
        }
        if (needed.isNotEmpty()) ActivityCompat.requestPermissions(this, needed.toTypedArray(), RC_BT)
    }

    /** 안경 터치패드 두 번 탭은 KEYCODE_ENTER 로 들어온다 */
    override fun dispatchKeyEvent(event: KeyEvent?): Boolean {
        if (event != null && event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_ENTER) {
            shutdown()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onStart() {
        super.onStart()
        exitRunnable?.let { handler.removeCallbacks(it) }
        exitRunnable = null
        launchingExternal = false
    }

    override fun onStop() {
        super.onStop()
        if (launchingExternal || isFinishing) return
        val runnable = Runnable { shutdown(showMessage = false) }
        exitRunnable = runnable
        handler.postDelayed(runnable, EXIT_ON_STOP_DELAY_MS)
    }

    private fun shutdown(showMessage: Boolean = true) {
        if (shuttingDown) return
        shuttingDown = true
        exitRunnable?.let { handler.removeCallbacks(it) }
        if (showMessage) {
            hudView.state = hudView.state.copy(closingMessage = CLOSING_MESSAGE)
            handler.postDelayed({ finishNow() }, CLOSING_MS)
        } else {
            finishNow()
        }
    }

    private fun finishNow() {
        btClient.stop()
        finishAndRemoveTask()
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    override fun onDestroy() {
        try { unregisterReceiver(doubleBackReceiver) } catch (_: Exception) {}
        handler.removeCallbacksAndMessages(null)
        btClient.stop()
        super.onDestroy()
    }

    private fun goFullscreen() {
        try { window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) } catch (_: Exception) {}
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                window.decorView.windowInsetsController?.let { ctrl ->
                    ctrl.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                    ctrl.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            }
        } catch (_: Exception) {}
        try {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                )
        } catch (_: Exception) {}
    }
}
