package com.balni.yttranslate.phone

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.balni.yttranslate.shared.audio.AudioInputSource
import com.balni.yttranslate.shared.caption.SubtitleItem
import com.balni.yttranslate.shared.engine.TranslationEngine
import com.balni.yttranslate.shared.text.LanguageBadge
import com.balni.yttranslate.shared.update.ReleaseInfo
import com.balni.yttranslate.shared.update.UpdatePolicy

/**
 * Balni 유튜브영상번역 v1.1 — **심플 메인 + ⚙ 둥근 드롭다운 팝업**.
 *
 *   ① 헤더: `Balni 유튜브영상번역` + 한 줄 상태(`● 대기 중 · ROKID 미연결` / `● 번역 중 · 🎤 마이크 듣기 · ROKID 연결됨`) + `ROKID 연결` 토글 칩 + 우측 상단 ⚙ (edge-to-edge 인셋)
 *   ② 메인 카드: `▶ 번역 시작 / ■ 번역 중지` 큰 버튼 · 요약 1줄 · 작은 세그먼트 칩(`내부 소리` / `마이크`) · 상태 1줄
 *        — 내부 소리에서 0 샘플이 이어지면 `🎤 마이크 모드로 1탭 전환` 버튼을 보여 준다.
 *   ③ 최근 번역 자막 미리보기 카드: 감지 언어 뱃지 + 1~2줄 한글 + (옵션) 원문
 *
 * ⚙ 를 누르면 그 바로 아래에 둥근 흰색 드롭다운 팝업 4줄이 뜬다 — 각 줄을 누르면 [SettingsActivity] 패널이 열린다.
 *   · ⚙️ 자막 · 번역 설정  → PANEL_CAPTION
 *   · 🔑 API 입력         → PANEL_API
 *   · 🔄 펌업 (업데이트)   → PANEL_UPDATE
 *   · ☕ 후원하기          → PANEL_SUPPORT
 */
class MainActivity : AppCompatActivity() {

    companion object {
        private const val KEY_LAST_CRASH_NOTICE = "last_crash_notice"
        private const val RC_BT = 301
    }

    private lateinit var scroll: ScrollView
    private lateinit var btnSettings: ImageButton
    private lateinit var btnLinkChip: Button
    private lateinit var tvHeaderStatus: TextView

    private lateinit var bannerUpdate: LinearLayout
    private lateinit var tvBannerUpdate: TextView
    private var bannerRemote: ReleaseInfo? = null

    private lateinit var btnTranslate: Button
    private lateinit var tvSummary: TextView
    private lateinit var tvStatusLine: TextView
    private lateinit var btnSourceInternal: Button
    private lateinit var btnSourceMic: Button
    private lateinit var btnSwitchMic: Button

    private lateinit var tvRecentEmpty: TextView
    private lateinit var recentContent: LinearLayout
    private lateinit var tvRecentLang: TextView
    private lateinit var tvRecentKorean: TextView
    private lateinit var tvRecentOriginal: TextView
    private lateinit var tvRecentMeta: TextView

    private var settingsPopup: PopupWindow? = null

    private val runtimeListener: () -> Unit = {
        if (!isFinishing && !isDestroyed) refreshUi()
    }

    /** 화면 캡처(오디오 포함) 동의 결과 → 전경 서비스로 번역 시작 */
    private val projectionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            startCaptureWithConsent(result.resultCode, data)
        } else {
            Toast.makeText(this, "화면·오디오 캡처 권한이 취소되었습니다", Toast.LENGTH_SHORT).show()
        }
    }

    private val recordPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            startForCurrentSource()
        } else {
            Toast.makeText(this, "오디오 권한(RECORD_AUDIO)이 필요합니다 — 번역 시작을 다시 눌러 허용해 주세요", Toast.LENGTH_LONG).show()
        }
    }

    // ── 생명주기 ──────────────────────────────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TranslateRuntime.init(this)
        setContentView(buildRoot())
        applyEdgeToEdge()
        wireEvents()
        showCrashNoticeIfAny()
    }

    override fun onResume() {
        super.onResume()
        TranslateRuntime.addListener(runtimeListener)
        refreshUi()
        // 켜 둔 안경 연결이 프로세스 재시작으로 꺼졌으면 다시 살린다
        if (TranslateRuntime.prefs.glassesLinkOn && !TranslateRuntime.glassesLink.isRunning) {
            GlassesLinkService.start(this)
        }
        // 앱을 열 때마다 apk-latest 확인 (10분 캐시) — 새 버전이 있으면 맨 위 배너
        checkForUpdate(force = false)
    }

    override fun onPause() {
        TranslateRuntime.removeListener(runtimeListener)
        super.onPause()
    }

    // ── 공통 도우미 ──────────────────────────────────────────────────

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun col(id: Int): Int = ContextCompat.getColor(this, id)

    private fun textView(text: String, sp: Float, colorId: Int = R.color.text, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = sp
            setTextColor(col(colorId))
            if (bold) typeface = Typeface.DEFAULT_BOLD
            setLineSpacing(0f, 1.15f)
        }

    private fun sectionTitle(text: String): TextView =
        textView(text, 16f, R.color.text, bold = true)

    private fun note(text: String): TextView =
        textView(text, 12f, R.color.dim).apply { addTopMargin(this, 6, 0) }

    private fun newButton(label: String, primary: Boolean = false, danger: Boolean = false, small: Boolean = false): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            stateListAnimator = null
            minHeight = 0
            minimumHeight = 0
            textSize = if (small) 12f else 14f
            setPadding(dp(10), dp(if (small) 6 else 10), dp(10), dp(if (small) 6 else 10))
            applyButtonStyle(this, primary, danger)
        }

    private fun applyButtonStyle(b: Button, primary: Boolean, danger: Boolean = false) {
        b.background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            if (primary || danger) {
                setColor(col(if (danger) R.color.stop else R.color.primary))
            } else {
                setColor(Color.WHITE)
                setStroke(dp(1), col(R.color.primary))
            }
        }
        b.setTextColor(if (primary || danger) Color.WHITE else col(R.color.primary))
    }

    private fun applyChipStyle(b: Button, active: Boolean) {
        b.background = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            if (active) {
                setColor(col(R.color.primary))
            } else {
                setColor(Color.WHITE)
                setStroke(dp(1), col(R.color.primary))
            }
        }
        b.setTextColor(if (active) Color.WHITE else col(R.color.primary))
    }

    private fun newCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(col(R.color.surface))
            setStroke(dp(1), col(R.color.divider))
        }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = dp(12)
        layoutParams = lp
    }

    private fun addTopMargin(v: View, topDp: Int, bottomDp: Int = 0) {
        val lp = v.layoutParams as? LinearLayout.LayoutParams
            ?: LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(topDp)
        lp.bottomMargin = dp(bottomDp)
        v.layoutParams = lp
    }

    // ── 화면 뼈대 ────────────────────────────────────────────────────

    private fun buildRoot(): View {
        scroll = ScrollView(this).apply {
            setBackgroundColor(col(R.color.bg))
            isFillViewport = true
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(28))
        }
        scroll.addView(content, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // ① 헤더 A: 앱 이름 + 우측 상단 ⚙
        val headerTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        headerTop.addView(
            textView(UiPolicy.APP_TITLE, 20f, R.color.text, bold = true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        btnSettings = ImageButton(this).apply {
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_icon_button)
            contentDescription = getString(R.string.desc_open_settings)
            setPadding(dp(11), dp(11), dp(11), dp(11))
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            setImageResource(R.drawable.ic_settings)
        }
        headerTop.addView(btnSettings, LinearLayout.LayoutParams(dp(46), dp(46)))
        content.addView(headerTop)

        // ① 헤더 B: 한 줄 상태 + `ROKID 연결` 토글 칩
        val headerStatusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(2) }
        }
        tvHeaderStatus = textView("", 12.5f, R.color.primary, bold = true)
        headerStatusRow.addView(tvHeaderStatus, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        btnLinkChip = newButton("ROKID 연결", primary = false, small = true).apply {
            textSize = 11.5f
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }
        headerStatusRow.addView(btnLinkChip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        content.addView(headerStatusRow)

        // 🔔 새 버전 알림 배너
        bannerUpdate = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(col(R.color.primary))
            }
            visibility = View.GONE
            setOnClickListener {
                val remote = bannerRemote ?: return@setOnClickListener
                // 펌업 다운로드는 비밀번호 게이트를 거친다
                UpdatePasswordGate.prompt(this@MainActivity) { runPhoneUpdate(remote) }
            }
        }
        tvBannerUpdate = textView("", 14f, R.color.text, bold = true).apply { setTextColor(Color.WHITE) }
        bannerUpdate.addView(tvBannerUpdate, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bannerUpdate.addView(textView("›", 18f, R.color.text, bold = true).apply { setTextColor(Color.WHITE) })
        addTopMargin(bannerUpdate, 10, 4)
        content.addView(bannerUpdate)

        // ② 메인 카드 — 큰 번역 시작/중지 버튼 + 요약 1줄 + 상태 1줄
        val mainCard = newCard()
        mainCard.addView(sectionTitle("유튜브 소리 → 안경 상단 한글 자막"))
        btnTranslate = newButton("▶ 번역 시작", primary = true).apply {
            textSize = 18f
            setPadding(dp(12), dp(16), dp(12), dp(16))
        }
        addTopMargin(btnTranslate, 12, 0)
        mainCard.addView(btnTranslate)

        tvSummary = textView("", 13f, R.color.primary_dark, bold = true).apply {
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(col(R.color.input_bg))
                setStroke(dp(1), col(R.color.divider))
            }
        }
        addTopMargin(tvSummary, 12, 0)
        mainCard.addView(tvSummary)

        // v1.1 — 입력 소스 작은 세그먼트 칩 (`내부 소리` / `마이크`) — 1탭으로 간편 전환
        val sourceRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        btnSourceInternal = newButton(UiPolicy.SOURCE_INTERNAL_CHIP, small = true).apply {
            textSize = 12.5f
            setPadding(dp(8), dp(9), dp(8), dp(9))
        }
        btnSourceMic = newButton(UiPolicy.SOURCE_MIC_CHIP, small = true).apply {
            textSize = 12.5f
            setPadding(dp(8), dp(9), dp(8), dp(9))
        }
        sourceRow.addView(btnSourceInternal, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        sourceRow.addView(
            btnSourceMic,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(8) }
        )
        addTopMargin(sourceRow, 8, 0)
        mainCard.addView(sourceRow)

        tvStatusLine = textView("", 12.5f, R.color.dim).apply { addTopMargin(this, 10, 0) }
        mainCard.addView(tvStatusLine)

        // v1.1 — 내부 소리에서 0 샘플(캡처 차단)이 이어질 때만 보이는 1탭 전환 버튼
        btnSwitchMic = newButton(UiPolicy.MIC_SWITCH_BUTTON, primary = true).apply {
            textSize = 14f
            setPadding(dp(10), dp(12), dp(10), dp(12))
            visibility = View.GONE
        }
        addTopMargin(btnSwitchMic, 10, 0)
        mainCard.addView(btnSwitchMic)

        mainCard.addView(note("한국어 더빙(TTS)은 하지 않습니다 — 번역 자막만 안경 화면 위쪽에 띄웁니다. 내부 소리는 화면·오디오 캡처 권한을 한 번 묻고, 마이크 듣기는 묻지 않고 바로 시작합니다."))
        content.addView(mainCard)

        // ③ 최근 번역 자막 미리보기 카드
        val recentCard = newCard()
        recentCard.addView(sectionTitle("최근 번역 자막"))
        tvRecentEmpty = note("")
        recentCard.addView(tvRecentEmpty)

        recentContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(4) }
        }
        tvRecentLang = textView("", 13f, R.color.primary, bold = true)
        recentContent.addView(tvRecentLang)
        tvRecentKorean = textView("", 18f, R.color.text, bold = true).apply { addTopMargin(this, 4, 0) }
        recentContent.addView(tvRecentKorean)
        tvRecentOriginal = textView("", 13f, R.color.dim).apply { addTopMargin(this, 4, 0) }
        recentContent.addView(tvRecentOriginal)
        tvRecentMeta = textView("", 12f, R.color.dim).apply { addTopMargin(this, 6, 0) }
        recentContent.addView(tvRecentMeta)
        recentCard.addView(recentContent)
        content.addView(recentCard)

        content.addView(note("자막 크기·줄 수·유지 시간·청크 간격·API 키·펌업·후원은 오른쪽 위 톱니바퀴 버튼에 있습니다. ${UiPolicy.hudNote()}"))
        return scroll
    }

    /** edge-to-edge 인셋 — targetSdk 36 에서 헤더(`Balni 유튜브영상번역` · ⚙)가 상태바에 가리지 않게 한다. */
    private fun applyEdgeToEdge() {
        try {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            @Suppress("DEPRECATION")
            window.statusBarColor = Color.TRANSPARENT
            @Suppress("DEPRECATION")
            window.navigationBarColor = Color.TRANSPARENT
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = true
                isAppearanceLightNavigationBars = true
            }
            ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, windowInsets ->
                val bars = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
                )
                val ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime())
                val p = EdgeInsetPolicy.padding(
                    statusBarsTop = EdgeInsetPolicy.topWithFallback(bars.top, dp(24)),
                    navigationBarsBottom = bars.bottom,
                    left = bars.left,
                    right = bars.right,
                    imeBottom = ime.bottom
                )
                v.setPadding(p.left, p.top, p.right, p.bottom)
                windowInsets
            }
            ViewCompat.requestApplyInsets(scroll)
        } catch (_: Exception) {
        }
    }

    // ── 이벤트 ───────────────────────────────────────────────────────

    private fun wireEvents() {
        btnSettings.setOnClickListener { showSettingsPopup() }
        btnLinkChip.setOnClickListener { toggleLink() }
        btnTranslate.setOnClickListener { toggleTranslate() }
        btnSourceInternal.setOnClickListener { onSourceChipTapped(AudioInputSource.INTERNAL) }
        btnSourceMic.setOnClickListener { onSourceChipTapped(AudioInputSource.MIC) }
        btnSwitchMic.setOnClickListener { onSourceChipTapped(AudioInputSource.MIC) }
    }

    /** ⚙ 버튼 바로 아래에 둥근 흰색 드롭다운 팝업 4줄 */
    private fun showSettingsPopup() {
        settingsPopup?.dismiss()
        val contentView = LayoutInflater.from(this).inflate(R.layout.popup_settings_menu, null)
        val density = resources.displayMetrics.density
        val popupWidth = (UiPolicy.POPUP_WIDTH_DP * density).toInt()
        val popup = PopupWindow(
            contentView,
            popupWidth,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        )
        popup.isOutsideTouchable = true
        popup.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        popup.elevation = 12f * density
        val ids = listOf(R.id.menuCaption, R.id.menuApi, R.id.menuUpdate, R.id.menuSupport)
        ids.forEachIndexed { index, id ->
            val panel = UiPolicy.MENU_ORDER.getOrNull(index) ?: return@forEachIndexed
            contentView.findViewById<View>(id).setOnClickListener {
                popup.dismiss()
                openSettingsPanel(panel)
            }
        }
        popup.setOnDismissListener { settingsPopup = null }
        settingsPopup = popup
        val xOffset = UiPolicy.popupXOffset(btnSettings.width, popupWidth)
        popup.showAsDropDown(btnSettings, xOffset, (UiPolicy.POPUP_Y_OFFSET_DP * density).toInt())
    }

    /** ⚙ 드롭다운에서 고른 설정 패널을 연다 — ActivityNotFoundException·테마 오류를 잡아 앱이 닫히지 않게 한다. */
    private fun openSettingsPanel(panel: String) {
        try {
            startActivity(SettingsActivity.intent(this, panel))
        } catch (e: Exception) {
            CrashRecorder.append(this, Thread.currentThread().name, e)
            try {
                // 한 번 더: 패널 없이 SettingsActivity 자체를 연다
                startActivity(Intent(this, SettingsActivity::class.java))
            } catch (e2: Exception) {
                CrashRecorder.append(this, Thread.currentThread().name, e2)
                Toast.makeText(this, "설정 화면을 열 수 없습니다: ${e2.message ?: "알 수 없는 오류"}", Toast.LENGTH_LONG).show()
            }
        }
    }

    // ── 번역 시작/중지 ───────────────────────────────────────────────

    private fun toggleTranslate() {
        if (TranslateRuntime.capturing || AudioCaptureService.isActive) {
            AudioCaptureService.stop(this)
            Toast.makeText(this, "번역을 멈춥니다", Toast.LENGTH_SHORT).show()
            return
        }
        startForCurrentSource()
    }

    /** 지금 고른 입력 소스로 번역을 시작한다 — 내부 소리는 MediaProjection 동의 창, 마이크 듣기는 바로 시작. */
    private fun startForCurrentSource() {
        val prefs = TranslateRuntime.prefs
        val engine: TranslationEngine = prefs.engine
        if (prefs.apiKeyFor(engine).isBlank()) {
            AlertDialog.Builder(this)
                .setTitle("API 키가 필요합니다")
                .setMessage("번역하려면 본인 API 키를 넣어야 합니다.\n\n지금 엔진: ${engine.label}\n${SettingsPolicy.issueGuide(engine)}\n\n${engine.freeTierNote}")
                .setPositiveButton("🔑 API 입력") { _, _ -> openSettingsPanel(UiPolicy.PANEL_API) }
                .setNegativeButton("닫기", null)
                .show()
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            recordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        if (prefs.inputSource == AudioInputSource.MIC) {
            startMicCapture()
        } else {
            launchProjection()
        }
    }

    /** v1.1 — 마이크 듣기: MediaProjection 동의 창 없이 바로 시작한다. */
    private fun startMicCapture() {
        try {
            AudioCaptureService.startMic(this)
            Toast.makeText(this, "마이크로 듣기 시작합니다 — 유튜브 앱 소리를 스피커로 들려 주세요", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            CrashRecorder.append(this, Thread.currentThread().name, e)
            Toast.makeText(this, "마이크 듣기를 시작하지 못했습니다: ${e.message ?: "알 수 없는 오류"}", Toast.LENGTH_LONG).show()
        }
    }

    /**
     * v1.1 — 입력 소스 세그먼트 칩 · `🎤 마이크 모드로 1탭 전환` 공통 처리.
     * 번역 중이면 지금 캡처를 멈추고 서비스가 내려간 뒤 새 소스로 다시 시작한다.
     */
    private fun onSourceChipTapped(target: AudioInputSource) {
        val prefs = TranslateRuntime.prefs
        if (prefs.inputSource == target) return
        prefs.inputSource = target
        val capturing = TranslateRuntime.capturing || AudioCaptureService.isActive
        if (!capturing) {
            Toast.makeText(this, "입력 소스: ${target.label}", Toast.LENGTH_SHORT).show()
            refreshUi()
            return
        }
        AudioCaptureService.stop(this)
        waitStoppedThenStart(0)
    }

    private fun waitStoppedThenStart(attempt: Int) {
        if (attempt > 30) {
            refreshUi()
            return
        }
        if (AudioCaptureService.isActive || TranslateRuntime.capturing) {
            scroll.postDelayed({ waitStoppedThenStart(attempt + 1) }, 100)
            return
        }
        startForCurrentSource()
    }

    /** MediaProjection 동의(화면·오디오 캡처) 창을 연다 */
    private fun launchProjection() {
        try {
            val mpm = getSystemService(MediaProjectionManager::class.java)
            if (mpm == null) {
                Toast.makeText(this, "화면 캡처를 지원하지 않는 기기입니다", Toast.LENGTH_LONG).show()
                return
            }
            projectionLauncher.launch(mpm.createScreenCaptureIntent())
        } catch (e: Exception) {
            CrashRecorder.append(this, Thread.currentThread().name, e)
            Toast.makeText(this, "화면·오디오 캡처 창을 열지 못했습니다: ${e.message ?: "알 수 없는 오류"}", Toast.LENGTH_LONG).show()
        }
    }

    private fun startCaptureWithConsent(resultCode: Int, data: Intent) {
        try {
            AudioCaptureService.start(this, resultCode, data)
            Toast.makeText(this, "번역을 시작합니다 — 유튜브를 재생해 보세요", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            CrashRecorder.append(this, Thread.currentThread().name, e)
            Toast.makeText(this, "번역을 시작하지 못했습니다: ${e.message ?: "알 수 없는 오류"}", Toast.LENGTH_LONG).show()
        }
    }

    // ── ROKID 연결 토글 ──────────────────────────────────────────────

    private fun toggleLink() {
        if (TranslateRuntime.isLinkOn()) {
            TranslateRuntime.stopLink(this)
            Toast.makeText(this, "ROKID 연결을 껐습니다", Toast.LENGTH_SHORT).show()
            return
        }
        if (!ensureBluetoothPermission()) return
        TranslateRuntime.startLink(this)
        Toast.makeText(this, "ROKID 연결을 켰습니다 — 안경의 Balni 유튜브영상번역 안경 앱을 켜면 붙습니다", Toast.LENGTH_SHORT).show()
    }

    private fun ensureBluetoothPermission(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val needed = ArrayList<String>()
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
                needed.add(Manifest.permission.BLUETOOTH_CONNECT)
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED)
                needed.add(Manifest.permission.BLUETOOTH_SCAN)
            if (needed.isNotEmpty()) {
                ActivityCompat.requestPermissions(this, needed.toTypedArray(), RC_BT)
                return false
            }
        }
        return true
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == RC_BT) {
            val connectGranted = permissions.indices.any {
                permissions[it] == Manifest.permission.BLUETOOTH_CONNECT &&
                    grantResults.getOrNull(it) == PackageManager.PERMISSION_GRANTED
            }
            if (connectGranted && !TranslateRuntime.isLinkOn()) {
                TranslateRuntime.startLink(this)
            }
            refreshUi()
        }
    }

    // ── 화면 갱신 ────────────────────────────────────────────────────

    private fun refreshUi() {
        val prefs = TranslateRuntime.prefs
        val capturing = TranslateRuntime.capturing || AudioCaptureService.isActive
        val linkOn = TranslateRuntime.isLinkOn()
        val clients = TranslateRuntime.linkClientCount()
        val source = TranslateRuntime.currentSourceForUi()

        val blocked = capturing && TranslateRuntime.captureBlocked
        tvHeaderStatus.text = if (blocked) UiPolicy.headerStatusBlocked(source) else UiPolicy.headerStatus(capturing, linkOn, clients, source)
        tvHeaderStatus.setTextColor(col(if (blocked || TranslateRuntime.lastError.isNotBlank()) R.color.stop else if (capturing) R.color.primary else R.color.dim))

        btnLinkChip.text = UiPolicy.linkChipText(linkOn, clients)
        applyChipStyle(btnLinkChip, active = linkOn)

        btnTranslate.text = UiPolicy.mainButtonText(capturing)
        applyButtonStyle(btnTranslate, primary = !capturing, danger = capturing)

        // v1.1 — 입력 소스 세그먼트 칩 (`내부 소리` / `마이크`)
        btnSourceInternal.text = UiPolicy.sourceChipLabel(AudioInputSource.INTERNAL)
        btnSourceMic.text = UiPolicy.sourceChipLabel(AudioInputSource.MIC)
        applyChipStyle(btnSourceInternal, active = source == AudioInputSource.INTERNAL)
        applyChipStyle(btnSourceMic, active = source == AudioInputSource.MIC)

        tvSummary.text = UiPolicy.summaryLine(prefs.subtitleOptions(), source)
        tvStatusLine.text = UiPolicy.statusLine(
            capturing, TranslateRuntime.captureBlocked, TranslateRuntime.lastError, TranslateRuntime.lastNotice,
            source, linkOn, clients
        )
        btnSwitchMic.visibility = if (UiPolicy.showMicSwitch(capturing, TranslateRuntime.captureBlocked, source)) View.VISIBLE else View.GONE
        tvStatusLine.setTextColor(
            col(
                when {
                    capturing && TranslateRuntime.captureBlocked -> R.color.warn_text
                    TranslateRuntime.lastError.isNotBlank() -> R.color.stop
                    capturing -> R.color.primary_dark
                    else -> R.color.dim
                }
            )
        )

        val item: SubtitleItem? = TranslateRuntime.lastSubtitle ?: prefs.lastSubtitle()
        if (item == null) {
            tvRecentEmpty.text = UiPolicy.recentSubtitleEmptyText()
            tvRecentEmpty.visibility = View.VISIBLE
            recentContent.visibility = View.GONE
        } else {
            tvRecentEmpty.visibility = View.GONE
            recentContent.visibility = View.VISIBLE
            val opts = prefs.subtitleOptions()
            tvRecentLang.text = if (opts.showBadge) {
                UiPolicy.previewLangLine(item.badge, LanguageBadge.koreanName(item.langCode))
            } else {
                UiPolicy.previewLangLine("", "")
            }
            tvRecentKorean.text = item.korean
            if (opts.showOriginal && item.original.isNotBlank()) {
                tvRecentOriginal.text = item.original
                tvRecentOriginal.visibility = View.VISIBLE
            } else {
                tvRecentOriginal.visibility = View.GONE
            }
            val engineLabel = TranslationEngine.fromId(item.engineId).label
            tvRecentMeta.text = UiPolicy.subtitleMeta(engineLabel, UiPolicy.relativeTime(System.currentTimeMillis(), item.createdAtMs))
        }
        updateUpdateBanner(bannerRemote)
    }

    // ── 크래시 안내 ──────────────────────────────────────────────────

    private fun showCrashNoticeIfAny() {
        try {
            val log = CrashRecorder.read(this)
            if (log.isBlank()) return
            val summary = CrashRecorder.summaryOf(log)
            val signature = "${log.length}:${log.takeLast(64)}"
            val sp = getSharedPreferences(Prefs.PREFS_NAME, MODE_PRIVATE)
            if (sp.getString(KEY_LAST_CRASH_NOTICE, "") == signature) return
            sp.edit().putString(KEY_LAST_CRASH_NOTICE, signature).apply()
            AlertDialog.Builder(this)
                .setTitle("지난 실행에서 앱이 비정상 종료되었습니다")
                .setMessage("$summary\n\n⚙ → ⚙️ 자막 · 번역 설정 → 자가 크래시 기록에서 자세히 볼 수 있습니다.")
                .setPositiveButton("확인", null)
                .show()
        } catch (_: Exception) {
        }
    }

    // ── 업데이트 ──────────────────────────────────────────────────────

    private fun checkForUpdate(force: Boolean) {
        TranslateRuntime.updater.checkAsync(force = force) { result ->
            if (isFinishing || isDestroyed) return@checkAsync
            bannerRemote = result.remote
            updateUpdateBanner(result.remote)
        }
    }

    private fun updateUpdateBanner(remote: ReleaseInfo?) {
        if (!::bannerUpdate.isInitialized) return
        bannerRemote = remote
        val text = UpdatePolicy.bannerText(BuildConfig.VERSION_CODE, remote)
        if (text.isBlank()) {
            bannerUpdate.visibility = View.GONE
        } else {
            tvBannerUpdate.text = "⬆ $text"
            bannerUpdate.visibility = View.VISIBLE
        }
    }

    private fun runPhoneUpdate(remote: ReleaseInfo) {
        val asset = remote.phoneApk
        if (asset == null) {
            Toast.makeText(this, "릴리스에 폰 APK 가 없습니다", Toast.LENGTH_LONG).show()
            return
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("폰 앱 업데이트")
            .setMessage("새 버전 내려받는 중… 0%")
            .setCancelable(false)
            .setNegativeButton("취소", null)
            .create()
        dialog.show()
        TranslateRuntime.updater.downloadAsync(asset, remote.versionCode, onProgress = { sent, total ->
            runOnUiThread { dialog.setMessage(UpdatePolicy.downloadProgressText(sent, total)) }
        }) { download ->
            dialog.dismiss()
            if (!download.ok || download.file == null) {
                Toast.makeText(this, download.message, Toast.LENGTH_LONG).show()
                return@downloadAsync
            }
            val error = TranslateRuntime.updater.install(download.file)
            if (error == null) {
                Toast.makeText(this, "설치 화면에서 '설치'를 눌러 주세요", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, error, Toast.LENGTH_LONG).show()
                if (!TranslateRuntime.updater.canInstallPackages()) TranslateRuntime.updater.openInstallPermissionSettings()
            }
        }
    }
}
