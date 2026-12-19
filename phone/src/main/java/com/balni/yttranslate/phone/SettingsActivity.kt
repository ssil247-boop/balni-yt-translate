package com.balni.yttranslate.phone

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.balni.yttranslate.shared.audio.AudioInputSource
import com.balni.yttranslate.shared.audio.AudioSpec
import com.balni.yttranslate.shared.caption.SubtitleDisplayPolicy
import com.balni.yttranslate.shared.caption.SubtitleFontSize
import com.balni.yttranslate.shared.engine.TranslationEngine
import com.balni.yttranslate.shared.update.ReleaseInfo
import com.balni.yttranslate.shared.update.UpdatePolicy
import java.util.Locale

/**
 * Balni 유튜브영상번역 v1.1 — 메인 우측 상단 ⚙ 드롭다운 팝업에서 고른 설정 화면 하나만 여는 창.
 * AndroidManifest.xml 에 `.SettingsActivity` 로 반드시 등록되어 있다(계약 테스트로 확인).
 *
 *   · PANEL_CAPTION : ⚙️ 자막 · 번역 설정 — 글자 크기 · 줄 수 · 유지 시간 · 원문 보기 · 언어 뱃지 · 입력 소스(내부 소리 ↔ 마이크) · 청크 간격 · 자동 펌업 토글 · 자가 크래시 기록
 *   · PANEL_API     : 🔑 API 입력 — 엔진 선택(Gemini/OpenAI/Groq) · API 키 입력 + 👁️ 보기/숨기기 · 📋 복사 · 무료 한도/과금 안내
 *   · PANEL_UPDATE  : 🔄 펌업 (업데이트) — 현재 버전 v1.1 · 최신 확인 · 폰 업데이트 · 안경 펌업 (비밀번호 게이트 — 보기/복사 없음)
 *   · PANEL_SUPPORT : ☕ 후원하기 — 카카오페이 커피 한 잔 후원(1,000원 / 2,000원) · 후원 링크 변경
 */
class SettingsActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PANEL = "panel"
        const val PANEL_CAPTION = UiPolicy.PANEL_CAPTION
        const val PANEL_API = UiPolicy.PANEL_API
        const val PANEL_UPDATE = UiPolicy.PANEL_UPDATE
        const val PANEL_SUPPORT = UiPolicy.PANEL_SUPPORT

        fun intent(context: Context, panel: String): Intent =
            Intent(context, SettingsActivity::class.java).putExtra(EXTRA_PANEL, panel)
    }

    private lateinit var scroll: ScrollView
    private lateinit var tvTitle: TextView
    private lateinit var panelCaption: LinearLayout
    private lateinit var panelApi: LinearLayout
    private lateinit var panelUpdate: LinearLayout
    private lateinit var panelSupport: LinearLayout

    private var panel: String = PANEL_CAPTION

    // ── ⚙️ 자막 · 번역 설정 ──────────────────────────────────────────
    private val fontSizeButtons = LinkedHashMap<SubtitleFontSize, Button>()
    private val lineButtons = LinkedHashMap<Int, Button>()
    private val durationButtons = LinkedHashMap<Long, Button>()
    private val chunkButtons = LinkedHashMap<Int, Button>()
    private val sourceButtons = LinkedHashMap<AudioInputSource, Button>()
    private lateinit var tvSourceNote: TextView
    private lateinit var swShowOriginal: Switch
    private lateinit var swShowBadge: Switch
    private lateinit var swAutoPush: Switch
    private lateinit var tvCrashSummary: TextView

    // ── 🔑 API 입력 ──────────────────────────────────────────────────
    private val engineButtons = ArrayList<Button>()
    private lateinit var tvEngineSummary: TextView
    private lateinit var tvEngineDetail: TextView
    private lateinit var tvApiCardTitle: TextView
    private lateinit var tvKeyMask: TextView
    private lateinit var etApiKey: EditText
    private lateinit var btnToggleApiKey: Button
    private lateinit var btnCopyApiKey: Button
    private var apiKeyVisible: Boolean = ApiKeyFieldPolicy.DEFAULT_VISIBLE
    private lateinit var btnSaveApi: Button
    private lateinit var tvApiSaved: TextView
    private lateinit var tvIssueGuide: TextView
    private lateinit var tvApiNotes: TextView
    private var suppressKeyDirty = false

    // ── 🔄 펌업 (업데이트) ───────────────────────────────────────────
    private lateinit var tvUpdateStatus: TextView
    private lateinit var btnCheckUpdate: Button
    private lateinit var btnPhoneUpdate: Button
    private lateinit var btnPushGlasses: Button
    private lateinit var swUpdateAutoPush: Switch
    private lateinit var tvVersion: TextView
    private lateinit var tvAutoPushState: TextView
    private var lastRemote: ReleaseInfo? = null

    // ── ☕ 후원하기 ──────────────────────────────────────────────────
    private lateinit var btnDonate: Button
    private lateinit var btnDonateLink: Button
    private lateinit var tvDonateLink: TextView

    private val runtimeListener: () -> Unit = {
        if (!isFinishing && !isDestroyed) refreshUi()
    }

    // ── 생명주기 ──────────────────────────────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TranslateRuntime.init(this)
        panel = intent.getStringExtra(EXTRA_PANEL) ?: PANEL_CAPTION
        if (UiPolicy.menuRow(panel) == null) panel = PANEL_CAPTION
        setContentView(buildRoot())
        applyEdgeToEdge()
        populateInitialValues()
        wireEvents()
        showPanel(panel)
    }

    override fun onResume() {
        super.onResume()
        TranslateRuntime.addListener(runtimeListener)
        refreshUi()
        updateCrashSummary()
        if (panel == PANEL_UPDATE) checkForUpdate(showDialog = false, force = false)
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
        textView(text, 17f, R.color.text, bold = true).apply {
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = dp(6)
            layoutParams = lp
        }

    private fun label(text: String): TextView =
        textView(text, 13f, R.color.dim).apply {
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = dp(10)
            lp.bottomMargin = dp(2)
            layoutParams = lp
        }

    private fun note(text: String): TextView =
        textView(text, 12f, R.color.dim).apply {
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = dp(6)
            layoutParams = lp
        }

    private fun saveStatusTextView(): TextView =
        textView("", 12.5f, R.color.primary, bold = true).apply { addTopMargin(this, 8, 0) }

    private fun newEditText(hint: String, multiLine: Boolean = true): EditText =
        EditText(this).apply {
            this.hint = hint
            textSize = 14f
            setTextColor(col(R.color.text))
            setHintTextColor(col(R.color.dim))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(col(R.color.input_bg))
                setStroke(dp(1), col(R.color.divider))
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
            if (multiLine) {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                minLines = 2
                gravity = Gravity.TOP or Gravity.START
            } else {
                inputType = InputType.TYPE_CLASS_TEXT
                maxLines = 1
            }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = dp(4)
            layoutParams = lp
        }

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

    private fun row(vararg views: View): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        for (v in views) {
            if (v.layoutParams == null) {
                addView(v, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            } else {
                addView(v)
            }
        }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(8)
        layoutParams = lp
    }

    /** 같은 폭의 칩 버튼 줄 */
    private fun chipRow(buttons: List<Button>): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        buttons.forEachIndexed { i, b ->
            addView(
                b,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = if (i == 0) 0 else dp(6)
                }
            )
        }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(2)
        layoutParams = lp
    }

    private fun makeChip(text: String): Button = newButton(text, primary = false, small = true).apply {
        textSize = 13f
        setPadding(dp(6), dp(10), dp(6), dp(10))
    }

    private fun addTopMargin(v: View, topDp: Int, bottomDp: Int = 0) {
        val lp = v.layoutParams as? LinearLayout.LayoutParams
            ?: LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(topDp)
        lp.bottomMargin = dp(bottomDp)
        v.layoutParams = lp
    }

    private fun switchRow(labelView: TextView, switch: Switch): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(labelView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(switch, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(6) }
    }

    // ── 화면 뼈대 ────────────────────────────────────────────────────

    private fun buildRoot(): View {
        scroll = ScrollView(this).apply {
            setBackgroundColor(col(R.color.bg))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(28))
        }
        scroll.addView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // 헤더: 뒤로가기 + 화면 제목
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(12))
        }
        val btnBack = ImageButton(this).apply {
            background = ContextCompat.getDrawable(this@SettingsActivity, R.drawable.bg_icon_button)
            contentDescription = getString(R.string.desc_back)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageResource(R.drawable.ic_arrow_back)
            setOnClickListener { finish() }
        }
        header.addView(btnBack, LinearLayout.LayoutParams(dp(42), dp(42)))
        tvTitle = textView("", 20f, R.color.text, bold = true).apply { setPadding(dp(10), 0, 0, 0) }
        header.addView(tvTitle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(header)

        panelCaption = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        panelApi = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        panelUpdate = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        panelSupport = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(panelCaption)
        root.addView(panelApi)
        root.addView(panelUpdate)
        root.addView(panelSupport)

        buildCaptionPanel()
        buildApiPanel()
        buildUpdatePanel()
        buildSupportPanel()
        return scroll
    }

    private fun showPanel(which: String) {
        panel = which
        val row = UiPolicy.menuRow(which)
        tvTitle.text = if (row != null) "${row.emoji} ${row.label}" else "설정"
        panelCaption.visibility = if (which == PANEL_CAPTION) View.VISIBLE else View.GONE
        panelApi.visibility = if (which == PANEL_API) View.VISIBLE else View.GONE
        panelUpdate.visibility = if (which == PANEL_UPDATE) View.VISIBLE else View.GONE
        panelSupport.visibility = if (which == PANEL_SUPPORT) View.VISIBLE else View.GONE
        try { scroll.scrollTo(0, 0) } catch (_: Exception) {}
    }

    // ── ⚙️ 자막 · 번역 설정 ──────────────────────────────────────────

    private fun buildCaptionPanel() {
        // ① 안경 상단 자막
        val subCard = newCard()
        subCard.addView(sectionTitle("안경 상단 자막"))

        subCard.addView(label("글자 크기 (480px 안경 화면 기준)"))
        val fontRow = SubtitleFontSize.values().map { size ->
            val b = makeChip(size.label)
            fontSizeButtons[size] = b
            b
        }
        subCard.addView(chipRow(fontRow))

        subCard.addView(label("자막 줄 수"))
        val lineRow = SubtitleDisplayPolicy.LINE_OPTIONS.map { n ->
            val b = makeChip(SubtitleDisplayPolicy.linesLabel(n))
            lineButtons[n] = b
            b
        }
        subCard.addView(chipRow(lineRow))

        subCard.addView(label("자막 유지 시간"))
        val durRow = SubtitleDisplayPolicy.DURATION_OPTIONS_MS.map { ms ->
            val b = makeChip(SubtitleDisplayPolicy.durationLabel(ms))
            durationButtons[ms] = b
            b
        }
        subCard.addView(chipRow(durRow))

        val swOrigLabel = textView("원문 작게 함께 보기", 15f, R.color.text, bold = true)
        swShowOriginal = Switch(this)
        subCard.addView(switchRow(swOrigLabel, swShowOriginal))

        val swBadgeLabel = textView("감지 언어 뱃지 표시 ([EN])", 15f, R.color.text, bold = true)
        swShowBadge = Switch(this)
        subCard.addView(switchRow(swBadgeLabel, swShowBadge))

        subCard.addView(note(UiPolicy.hudNote() + " 설정은 바로 저장됩니다."))
        panelCaption.addView(subCard)

        // ② 소리 캡처 · 번역
        val capCard = newCard()
        capCard.addView(sectionTitle("소리 캡처 · 번역"))
        capCard.addView(label("입력 소스 (소리를 어디서 읽을까요)"))
        val sourceRow = AudioInputSource.values().map { source ->
            val b = makeChip(UiPolicy.sourceChipLabel(source))
            sourceButtons[source] = b
            b
        }
        capCard.addView(chipRow(sourceRow))
        tvSourceNote = textView("", 12f, R.color.dim).apply { addTopMargin(this, 6, 0) }
        capCard.addView(tvSourceNote)
        capCard.addView(label("청크 간격 (짧을수록 빠르지만 API 호출이 늘어요)"))
        val chunkRow = AudioSpec.CHUNK_INTERVAL_OPTIONS_MS.map { ms ->
            val b = makeChip(AudioSpec.chunkIntervalLabel(ms))
            chunkButtons[ms] = b
            b
        }
        capCard.addView(chipRow(chunkRow))
        capCard.addView(note("소리를 16kHz 모노로 잘라 무음(VAD)은 건너뛰고 번역합니다. 마이크 듣기는 주변 소음이 섞이므로 말소리 임계값을 높게 잡습니다. 번역은 안경 상단 한글 자막으로만 표시하며 한국어 더빙(TTS)은 하지 않습니다."))
        capCard.addView(note("내부 소리에서 연속 0 샘플(무음)이 10초 이어지면 DRM·캡처 차단으로 안내하고 Chrome 브라우저 또는 1탭 마이크 전환을 보여 줍니다. 마이크 듣기의 0 샘플은 DRM 이 아니라 마이크 무음(음량·마이크 확인) 안내입니다."))
        panelCaption.addView(capCard)

        // ③ 업데이트 · 진단
        val diagCard = newCard()
        diagCard.addView(sectionTitle("업데이트 · 진단"))
        val swAutoLabel = textView("연결 시 안경 자동 펌업 (기본 켜짐)", 15f, R.color.text, bold = true)
        swAutoPush = Switch(this)
        diagCard.addView(switchRow(swAutoLabel, swAutoPush))
        tvCrashSummary = textView(CrashRecorder.summary(this), 13f, R.color.dim).apply { addTopMargin(this, 10, 0) }
        diagCard.addView(tvCrashSummary)
        val btnCrashView = newButton("기록 보기", primary = false, small = true)
        val btnCrashClear = newButton("기록 지우기", primary = false, small = true)
        diagCard.addView(row(btnCrashView, btnCrashClear))
        diagCard.addView(note("앱이 예외로 비정상 종료되면 원인을 이 휴대폰(앱 내부 저장소)에만 기록합니다. 서버로 보내지 않습니다."))
        panelCaption.addView(diagCard)
        btnCrashView.setOnClickListener { showCrashLogDialog() }
        btnCrashClear.setOnClickListener {
            CrashRecorder.clear(this)
            updateCrashSummary()
            Toast.makeText(this, "크래시 기록을 지웠습니다", Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshCaptionUi() {
        val prefs = TranslateRuntime.prefs
        val opts = prefs.subtitleOptions()
        fontSizeButtons.forEach { (size, b) -> applyButtonStyle(b, primary = size == opts.fontSize) }
        lineButtons.forEach { (n, b) -> applyButtonStyle(b, primary = n == opts.maxLines) }
        durationButtons.forEach { (ms, b) -> applyButtonStyle(b, primary = ms == opts.durationMs) }
        chunkButtons.forEach { (ms, b) -> applyButtonStyle(b, primary = ms == opts.chunkIntervalMs) }
        sourceButtons.forEach { (source, b) -> applyButtonStyle(b, primary = source == prefs.inputSource) }
        if (::tvSourceNote.isInitialized) tvSourceNote.text = UiPolicy.sourceNote(prefs.inputSource)
        if (::swShowOriginal.isInitialized) {
            if (swShowOriginal.isChecked != opts.showOriginal) swShowOriginal.isChecked = opts.showOriginal
            if (swShowBadge.isChecked != opts.showBadge) swShowBadge.isChecked = opts.showBadge
        }
        if (::swAutoPush.isInitialized) {
            if (swAutoPush.isChecked != prefs.autoPushGlasses) swAutoPush.isChecked = prefs.autoPushGlasses
        }
    }

    // ── 🔑 API 입력 ──────────────────────────────────────────────────

    private fun buildApiPanel() {
        val engineCard = newCard()
        engineCard.addView(sectionTitle("번역 엔진"))
        engineCard.addView(label("엔진 선택 — 모두 본인 API 키로만 동작합니다"))
        for ((index, engine) in TranslationEngine.ALL.withIndex()) {
            val b = Button(this).apply {
                isAllCaps = false
                stateListAnimator = null
                minHeight = 0
                minimumHeight = 0
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                textSize = 13.5f
                text = "${SettingsPolicy.engineChipLine(engine)}\n${engine.summary}"
                setPadding(dp(12), dp(10), dp(12), dp(10))
                setOnClickListener { selectEngine(index) }
            }
            engineButtons.add(b)
            engineCard.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(6) })
        }
        tvEngineSummary = textView("", 13.5f, R.color.primary_dark, bold = true).apply { addTopMargin(this, 10, 0) }
        engineCard.addView(tvEngineSummary)
        tvEngineDetail = note("")
        engineCard.addView(tvEngineDetail)
        panelApi.addView(engineCard)

        val keyCard = newCard()
        tvApiCardTitle = sectionTitle("API 키")
        keyCard.addView(tvApiCardTitle)
        tvKeyMask = textView("", 12.5f, R.color.dim).apply { addTopMargin(this, 2, 0) }
        keyCard.addView(tvKeyMask)
        etApiKey = newEditText("API 키", multiLine = false).apply {
            inputType = ApiKeyFieldPolicy.inputType(ApiKeyFieldPolicy.DEFAULT_VISIBLE)
        }
        keyCard.addView(etApiKey)
        // v1.1 — API 키 👁️ 보기/숨기기 · 📋 복사 (사용자 본인 휴대폰에서 자기 키 확인·복사)
        btnToggleApiKey = newButton(ApiKeyFieldPolicy.toggleLabel(ApiKeyFieldPolicy.DEFAULT_VISIBLE), primary = false, small = true)
        btnCopyApiKey = newButton(ApiKeyFieldPolicy.BUTTON_COPY, primary = false, small = true)
        keyCard.addView(row(btnToggleApiKey, btnCopyApiKey))
        btnSaveApi = newButton("설정 저장", primary = true)
        keyCard.addView(row(btnSaveApi))
        tvApiSaved = saveStatusTextView()
        keyCard.addView(tvApiSaved)
        tvIssueGuide = note("")
        keyCard.addView(tvIssueGuide)
        keyCard.addView(note("키는 이 휴대폰에만 저장됩니다 — 소스·APK·GitHub 저장소에 들어가지 않습니다. 화면·로그에도 원문을 남기지 않습니다."))
        keyCard.addView(note(ApiKeyFieldPolicy.note()))
        panelApi.addView(keyCard)

        val noteCard = newCard()
        noteCard.addView(sectionTitle("무료 한도 · 과금 안내"))
        tvApiNotes = textView("", 12.5f, R.color.dim).apply { setLineSpacing(0f, 1.25f) }
        noteCard.addView(tvApiNotes)
        noteCard.addView(note("비공식 크롤링·키 하드코딩 없음 · 사용자가 넣은 키로만 번역 요청을 보냅니다."))
        panelApi.addView(noteCard)
    }

    private fun selectedEngineIndex(): Int =
        TranslationEngine.ALL.indexOfFirst { it.id == TranslateRuntime.prefs.engineId }.let { if (it < 0) 0 else it }

    private fun currentEngine(): TranslationEngine = TranslationEngine.ALL.getOrElse(selectedEngineIndex()) { TranslationEngine.DEFAULT }

    private fun selectEngine(index: Int) {
        val engine = TranslationEngine.ALL.getOrElse(index) { TranslationEngine.DEFAULT }
        val prefs = TranslateRuntime.prefs
        prefs.engineId = engine.id
        suppressKeyDirty = true
        etApiKey.setText(prefs.apiKeyFor(engine))
        suppressKeyDirty = false
        // v1.1 — 다른 엔진 키가 바로 드러나지 않게 항상 숨김으로 돌아간다
        apiKeyVisible = ApiKeyFieldPolicy.visibleAfterEngineSwitch()
        applyApiKeyVisibility()
        tvApiSaved.text = ""
        refreshApiUi()
    }

    /** v1.1 — API 키 입력 칸의 `👁️ 보기/숨기기` 상태를 화면에 반영한다. (펌업 비밀번호에는 쓰지 않는다) */
    private fun applyApiKeyVisibility() {
        if (!::etApiKey.isInitialized) return
        etApiKey.inputType = ApiKeyFieldPolicy.inputType(apiKeyVisible)
        try {
            etApiKey.setSelection(etApiKey.text?.length ?: 0)
        } catch (_: Exception) {
        }
        if (::btnToggleApiKey.isInitialized) btnToggleApiKey.text = ApiKeyFieldPolicy.toggleLabel(apiKeyVisible)
    }

    /** v1.1 — API 키를 이 휴대폰 클립보드로 복사하고 `복사됐어요` 토스트를 띄운다. */
    private fun copyApiKeyToClipboard() {
        val value = ApiKeyFieldPolicy.copyValue(etApiKey.text?.toString())
        if (value == null) {
            Toast.makeText(this, ApiKeyFieldPolicy.NOTHING_TO_COPY_MESSAGE, Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText(ApiKeyFieldPolicy.CLIP_LABEL, value))
            Toast.makeText(this, ApiKeyFieldPolicy.COPIED_MESSAGE, Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "복사하지 못했습니다: ${e.message ?: "알 수 없는 오류"}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshApiUi() {
        val prefs = TranslateRuntime.prefs
        val engine = currentEngine()
        val idx = TranslationEngine.ALL.indexOf(engine)
        engineButtons.forEachIndexed { i, b -> applyButtonStyle(b, primary = i == idx) }
        tvEngineSummary.text = engine.summary
        tvEngineDetail.text = engine.detail
        tvApiCardTitle.text = "API 키 — ${engine.keyLabel}"
        tvKeyMask.text = "저장 상태: ${SettingsPolicy.maskKey(prefs.apiKeyFor(engine))}"
        etApiKey.hint = engine.keyHint
        tvIssueGuide.text = SettingsPolicy.issueGuide(engine)
        tvApiNotes.text = SettingsPolicy.engineNotes(engine).joinToString("\n\n")
        applyApiKeyVisibility()
    }

    // ── 🔄 펌업 (업데이트) ───────────────────────────────────────────

    private fun buildUpdatePanel() {
        val updateCard = newCard()
        updateCard.addView(sectionTitle("앱 정보 · 업데이트"))
        tvUpdateStatus = textView("최신 버전 사용 중 (v${BuildConfig.VERSION_NAME})", 14f, R.color.text)
        updateCard.addView(tvUpdateStatus)
        btnCheckUpdate = newButton("업데이트 확인", primary = true)
        updateCard.addView(row(btnCheckUpdate))
        btnPhoneUpdate = newButton("폰 업데이트", primary = false)
        btnPushGlasses = newButton("안경 펌업", primary = false)
        updateCard.addView(row(btnPhoneUpdate, btnPushGlasses))
        val swAutoLabel = textView("자동 펌업", 15f, R.color.text, bold = true)
        swUpdateAutoPush = Switch(this)
        updateCard.addView(switchRow(swAutoLabel, swUpdateAutoPush))
        tvVersion = textView("v${BuildConfig.VERSION_NAME} (versionCode ${BuildConfig.VERSION_CODE}) · targetSdk 36 · 개인 개발·테스트용 빌드", 12f, R.color.dim).apply {
            addTopMargin(this, 12, 0)
        }
        updateCard.addView(tvVersion)
        tvAutoPushState = textView("", 12.5f, R.color.primary_dark, bold = true).apply { addTopMargin(this, 8, 0) }
        updateCard.addView(tvAutoPushState)
        updateCard.addView(note("새 APK 내려받기(폰·안경)는 펌업 비밀번호를 입력해야 시작됩니다. 자동 펌업(기본 켜짐)은 이미 받아 둔 APK 만 안경으로 보냅니다."))
        updateCard.addView(note("릴리스의 sha256.txt 와 내려받은 APK 해시가 같을 때만 설치합니다. 새 버전이 있으면 메인 화면 맨 위 배너로도 알려 줍니다."))
        panelUpdate.addView(updateCard)
    }

    // ── ☕ 후원하기 ──────────────────────────────────────────────────

    private fun buildSupportPanel() {
        val donateCard = newCard()
        donateCard.addView(sectionTitle(DonationPolicy.TITLE))
        donateCard.addView(note("무료로 만든 Balni 유튜브영상번역이 도움이 되었다면 커피 한 잔으로 응원해 주세요. 버튼을 누르면 1,000원 / 2,000원 중 고를 수 있고, 고른 금액은 카카오페이 화면에서 확인합니다. 버튼을 길게 누르면 후원 링크를 바꿀 수 있습니다."))
        tvDonateLink = textView("", 12f, R.color.dim).apply { addTopMargin(this, 6, 0) }
        donateCard.addView(tvDonateLink)
        btnDonate = newButton(DonationPolicy.BUTTON_TEXT, primary = true)
        btnDonate.setOnLongClickListener {
            showDonateLinkDialog()
            true
        }
        donateCard.addView(row(btnDonate))
        btnDonateLink = newButton("후원 링크 변경", primary = false, small = true)
        donateCard.addView(row(btnDonateLink))
        donateCard.addView(note("폰 내부 소리는 번역을 위해 고른 엔진(사용자 본인 키)으로만 오디오 조각을 보냅니다. 비공식 크롤링·스크래핑 없음 · 개인 개발·테스트용 빌드."))
        panelSupport.addView(donateCard)
    }

    // ── 초기값 · 이벤트 ──────────────────────────────────────────────

    private fun populateInitialValues() {
        val prefs = TranslateRuntime.prefs
        suppressKeyDirty = true
        etApiKey.setText(prefs.apiKeyFor(currentEngine()))
        suppressKeyDirty = false
        apiKeyVisible = ApiKeyFieldPolicy.DEFAULT_VISIBLE
        applyApiKeyVisibility()
        swShowOriginal.isChecked = prefs.showOriginal
        swShowBadge.isChecked = prefs.showBadge
        swAutoPush.isChecked = prefs.autoPushGlasses
        swUpdateAutoPush.isChecked = prefs.autoPushGlasses
        refreshCaptionUi()
        refreshApiUi()
        refreshDonateLinkText()
    }

    private fun wireEvents() {
        val prefs = TranslateRuntime.prefs

        fontSizeButtons.forEach { (size, b) ->
            b.setOnClickListener {
                prefs.fontSizeKey = size.key
                refreshCaptionUi()
                TranslateRuntime.notifyChanged()
            }
        }
        lineButtons.forEach { (n, b) ->
            b.setOnClickListener {
                prefs.maxLines = n
                refreshCaptionUi()
                TranslateRuntime.notifyChanged()
            }
        }
        durationButtons.forEach { (ms, b) ->
            b.setOnClickListener {
                prefs.durationMs = ms
                refreshCaptionUi()
                TranslateRuntime.notifyChanged()
            }
        }
        chunkButtons.forEach { (ms, b) ->
            b.setOnClickListener {
                prefs.chunkIntervalMs = ms
                refreshCaptionUi()
                TranslateRuntime.notifyChanged()
            }
        }
        sourceButtons.forEach { (source, b) ->
            b.setOnClickListener {
                if (prefs.inputSource != source) {
                    prefs.inputSource = source
                    if (TranslateRuntime.capturing || AudioCaptureService.isActive) {
                        AudioCaptureService.stop(this)
                        Toast.makeText(this, "입력 소스를 바꿨습니다 — 메인에서 ▶ 번역 시작을 눌러 다시 시작하세요", Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(this, "입력 소스: ${source.label}", Toast.LENGTH_SHORT).show()
                    }
                    refreshCaptionUi()
                    TranslateRuntime.notifyChanged()
                }
            }
        }
        btnToggleApiKey.setOnClickListener {
            apiKeyVisible = ApiKeyFieldPolicy.nextVisible(apiKeyVisible)
            applyApiKeyVisibility()
        }
        btnCopyApiKey.setOnClickListener { copyApiKeyToClipboard() }
        swShowOriginal.setOnCheckedChangeListener { _, checked ->
            prefs.showOriginal = checked
            TranslateRuntime.notifyChanged()
        }
        swShowBadge.setOnCheckedChangeListener { _, checked ->
            prefs.showBadge = checked
            TranslateRuntime.notifyChanged()
        }
        swAutoPush.setOnCheckedChangeListener { _, checked ->
            prefs.autoPushGlasses = checked
            refreshUi()
        }
        swUpdateAutoPush.setOnCheckedChangeListener { _, checked ->
            prefs.autoPushGlasses = checked
            refreshUi()
        }

        etApiKey.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (!suppressKeyDirty) {
                    tvApiSaved.text = SettingsPolicy.DIRTY_MESSAGE
                    tvApiSaved.setTextColor(col(R.color.dim))
                }
            }
        })
        btnSaveApi.setOnClickListener { saveApiKeyCard() }

        btnCheckUpdate.setOnClickListener { checkForUpdate(showDialog = true, force = true) }
        btnPhoneUpdate.setOnClickListener {
            val remote = lastRemote ?: run {
                checkForUpdate(showDialog = true, force = true)
                return@setOnClickListener
            }
            // 펌업 다운로드 비밀번호 게이트
            UpdatePasswordGate.prompt(this) { runPhoneUpdate(remote) }
        }
        btnPushGlasses.setOnClickListener {
            UpdatePasswordGate.prompt(this) { pushGlassesWithCheck() }
        }

        btnDonate.setOnClickListener { showDonateDialog() }
        btnDonateLink.setOnClickListener { showDonateLinkDialog() }
    }

    private fun saveApiKeyCard() {
        val prefs = TranslateRuntime.prefs
        val engine = currentEngine()
        val key = SettingsPolicy.normalizeApiKey(etApiKey.text?.toString().orEmpty())
        prefs.setApiKeyFor(engine, key)
        val warning = SettingsPolicy.keyFormatWarning(engine, key)
        tvApiSaved.text = SettingsPolicy.savedText(SettingsPolicy.apiSaveMessage(key)) +
            (if (warning != null) "\n$warning" else "")
        tvApiSaved.setTextColor(col(R.color.primary))
        Toast.makeText(this, SettingsPolicy.apiSaveMessage(key), Toast.LENGTH_SHORT).show()
        refreshApiUi()
        TranslateRuntime.notifyChanged()
    }

    private fun updateCrashSummary() {
        if (!::tvCrashSummary.isInitialized) return
        tvCrashSummary.text = CrashRecorder.summary(this)
    }

    private fun showCrashLogDialog() {
        val log = CrashRecorder.read(this)
        val message = if (log.isBlank()) "기록된 오류가 없습니다." else log.takeLast(4000)
        AlertDialog.Builder(this)
            .setTitle("자가 크래시 기록")
            .setMessage(message)
            .setPositiveButton("확인", null)
            .show()
    }

    // ── 화면 갱신 ────────────────────────────────────────────────────

    private fun refreshUi() {
        val prefs = TranslateRuntime.prefs
        refreshCaptionUi()
        refreshApiUi()
        tvAutoPushState.text = UiPolicy.autoPushNote(prefs.autoPushGlasses)
        if (::swUpdateAutoPush.isInitialized && swUpdateAutoPush.isChecked != prefs.autoPushGlasses) {
            swUpdateAutoPush.isChecked = prefs.autoPushGlasses
        }
        tvUpdateStatus.text = if (lastRemote == null) {
            "최신 버전 사용 중 (v${BuildConfig.VERSION_NAME})"
        } else {
            UpdatePolicy.phoneStatusText(BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME, lastRemote)
        }
        refreshDonateLinkText()
    }

    // ── 후원 (카카오페이) ────────────────────────────────────────────

    private fun showDonateDialog() {
        val prefs = TranslateRuntime.prefs
        val labels = DonationPolicy.choiceLabels().toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(DonationPolicy.TITLE)
            .setItems(labels) { _, which ->
                val amount = DonationPolicy.AMOUNTS.getOrNull(which) ?: return@setItems
                if (!DonationPolicy.isAllowedAmount(amount)) return@setItems
                prefs.lastDonateAmount = amount
                Toast.makeText(this, DonationPolicy.confirmMessage(amount), Toast.LENGTH_SHORT).show()
                openDonateLink(DonationPolicy.resolveLink(prefs.donateLink))
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun openDonateLink(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            Toast.makeText(this, "후원 링크를 열 수 없습니다: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun showDonateLinkDialog() {
        val prefs = TranslateRuntime.prefs
        val input = newEditText("https://... (카카오페이·토스 송금 링크)", multiLine = false).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setText(prefs.donateLink)
            setSelection(text.length)
        }
        AlertDialog.Builder(this)
            .setTitle("후원 링크 변경")
            .setMessage("기본값은 Balni 내비·부동산·오토플랜과 같은 카카오페이 송금 링크입니다. 다른 카카오페이·토스 송금 링크로 바꿀 수 있으며, 입력한 링크는 이 휴대폰에만 저장됩니다.")
            .setView(input)
            .setPositiveButton("저장") { _, _ ->
                val normalized = DonationPolicy.normalizeLink(input.text.toString())
                if (normalized == null) {
                    Toast.makeText(this, "http:// 또는 https://로 시작하는 주소를 입력해 주세요", Toast.LENGTH_SHORT).show()
                } else {
                    prefs.donateLink = normalized
                    refreshDonateLinkText()
                    Toast.makeText(this, "후원 링크를 저장했습니다", Toast.LENGTH_SHORT).show()
                }
            }
            .setNeutralButton("기본값으로") { _, _ ->
                prefs.donateLink = DonationPolicy.DEFAULT_LINK
                refreshDonateLinkText()
                Toast.makeText(this, "기본 카카오페이 링크로 되돌렸습니다", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun refreshDonateLinkText() {
        if (!::tvDonateLink.isInitialized) return
        tvDonateLink.text = DonationPolicy.linkSummary(TranslateRuntime.prefs.donateLink)
    }

    // ── 업데이트 (모든 새 내려받기는 비밀번호 게이트) ────────────────

    private fun checkForUpdate(showDialog: Boolean, force: Boolean = true) {
        if (showDialog) tvUpdateStatus.text = "업데이트 확인 중…"
        TranslateRuntime.updater.checkAsync(force = force) { result ->
            if (isFinishing || isDestroyed) return@checkAsync
            val remote = result.remote
            lastRemote = remote
            tvUpdateStatus.text = UpdatePolicy.phoneStatusText(BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME, remote)
            if (showDialog) showUpdateDialog(result)
        }
    }

    private fun showUpdateDialog(result: UpdateManager.Check) {
        val remote = result.remote
        if (remote == null) {
            AlertDialog.Builder(this)
                .setTitle("업데이트 확인")
                .setMessage(result.message)
                .setPositiveButton("확인", null)
                .show()
            return
        }
        val phoneNewer = UpdatePolicy.isNewer(remote.versionCode, BuildConfig.VERSION_CODE)
        val glassesVersion = TranslateRuntime.prefs.glassesVersionCode
        val glassesBehind = remote.versionCode > 0 && glassesVersion < remote.versionCode
        val message = buildString {
            append("현재 폰 v${BuildConfig.VERSION_NAME} (versionCode ${BuildConfig.VERSION_CODE})\n")
            append("릴리스 ${remote.displayVersion()} (versionCode ${remote.versionCode})\n")
            append(UpdatePolicy.glassesVersionText(glassesVersion, TranslateRuntime.prefs.glassesVersionName))
            if (glassesBehind) append(" → 새 안경 앱 있음")
            append("\n\n")
            append(if (phoneNewer) "새 폰 앱이 있습니다 — '폰 업데이트'를 누르고 펌업 비밀번호를 입력하면 내려받아 설치합니다." else "폰 앱은 최신입니다.")
            remote.phoneApk?.let { append("\n폰 APK ${mbText(it.size)}") }
            remote.glassesApk?.let { append(" · 안경 APK ${mbText(it.size)}") }
            remote.publishedAt.take(10).takeIf { it.isNotBlank() }?.let { append("\n게시 $it") }
        }
        AlertDialog.Builder(this)
            .setTitle("업데이트 확인")
            .setMessage(message)
            .setPositiveButton(if (phoneNewer) "폰 업데이트" else "폰 최신") { _, _ ->
                if (phoneNewer) UpdatePasswordGate.prompt(this) { runPhoneUpdate(remote) }
            }
            .setNeutralButton("안경 펌업") { _, _ ->
                UpdatePasswordGate.prompt(this) { pushGlassesWithCheck() }
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun pushGlassesWithCheck() {
        if (!TranslateRuntime.isLinkOn()) {
            Toast.makeText(this, "먼저 메인의 `ROKID 연결`을 켜세요", Toast.LENGTH_SHORT).show()
            return
        }
        TranslateRuntime.pushGlassesNow()
    }

    private fun mbText(bytes: Long): String =
        if (bytes <= 0L) "" else String.format(Locale.KOREA, "%.1fMB", bytes / 1024.0 / 1024.0)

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

    // ── edge-to-edge ─────────────────────────────────────────────────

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
}
