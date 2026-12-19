package com.balni.yttranslate.phone

import android.text.InputType
import com.balni.yttranslate.shared.audio.AudioInputSource
import com.balni.yttranslate.shared.caption.SubtitleDisplayPolicy
import com.balni.yttranslate.shared.caption.SubtitleOptions
import com.balni.yttranslate.shared.engine.TranslationEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v1.1 — ① 입력 소스(내부 소리 ↔ 마이크 듣기) 전환 · 마이크 세션 해제 · DRM 안내 개선,
 * ② API 키 `👁️ 보기/숨기기` · `📋 복사` 정책, ③ 펌업 비밀번호 마스킹 유지(보기·복사 불가)를 검증한다.
 */
class V11MicAndApiKeyTest {

    private fun readSource(relative: String): String? {
        val candidates = listOf(File(relative), File("phone/$relative"))
        return candidates.firstOrNull { it.exists() }?.readText()
    }

    private fun source(name: String): String =
        readSource("src/main/java/com/balni/yttranslate/phone/$name") ?: error("소스를 찾지 못했습니다: $name")

    private fun between(text: String, startMarker: String, endMarker: String): String {
        val start = text.indexOf(startMarker)
        assertTrue("시작 표시 없음: $startMarker", start >= 0)
        val end = text.indexOf(endMarker, start + startMarker.length)
        assertTrue("끝 표시 없음: $endMarker", end > start)
        return text.substring(start, end)
    }

    // ── ① 입력 소스: Prefs · UiPolicy ──────────────────────────────

    @Test
    fun `입력_소스_기본값은_내부_소리이고_저장값은_internal_mic_문자열이다`() {
        assertEquals("internal", Prefs.DEFAULT_INPUT_SOURCE_KEY)
        assertEquals(AudioInputSource.INTERNAL, AudioInputSource.fromKey(Prefs.DEFAULT_INPUT_SOURCE_KEY))
        assertEquals("internal", AudioInputSource.INTERNAL.key)
        assertEquals("mic", AudioInputSource.MIC.key)
        // Prefs 는 저장 문자열을 AudioInputSource 로 읽고 쓴다
        val prefs = source("Prefs.kt")
        assertTrue(prefs.contains("var inputSource: AudioInputSource"))
        assertTrue(prefs.contains("AudioInputSource.fromKey(sp.getString(\"input_source\", DEFAULT_INPUT_SOURCE_KEY))"))
        assertTrue(prefs.contains("sp.edit().putString(\"input_source\", value.key).apply()"))
    }

    @Test
    fun `메인_세그먼트_칩과_요약_헤더_상태가_입력_소스를_보여준다`() {
        assertEquals("내부 소리", UiPolicy.SOURCE_INTERNAL_CHIP)
        assertEquals("마이크", UiPolicy.SOURCE_MIC_CHIP)
        assertEquals("내부 소리", UiPolicy.sourceChipLabel(AudioInputSource.INTERNAL))
        assertEquals("마이크", UiPolicy.sourceChipLabel(AudioInputSource.MIC))

        // 요약 1줄 — 내부 소리는 v1.0 문구 그대로, 마이크는 `마이크 듣기` 가 붙는다
        val internal = UiPolicy.summaryLine(SubtitleOptions())
        assertEquals("감지: 자동 · 안경 상단 자막 · 지연 약 1.5~3초", internal)
        assertEquals(internal, UiPolicy.summaryLine(SubtitleOptions(), AudioInputSource.INTERNAL))
        val mic = UiPolicy.summaryLine(SubtitleOptions(), AudioInputSource.MIC)
        assertTrue(mic.contains("마이크 듣기"))
        assertTrue(mic.contains("안경 상단 자막"))
        assertTrue(mic.contains("지연 약 1.5~3초"))

        // 헤더 상태 — 마이크 듣기는 🎤 마이크 듣기 가 붙고, ROKID 상태도 함께 보인다
        assertEquals("● 번역 중 · ROKID 연결됨", UiPolicy.headerStatus(true, true, 1, AudioInputSource.INTERNAL))
        assertEquals("● 번역 중 · 🎤 마이크 듣기 · ROKID 연결됨", UiPolicy.headerStatus(true, true, 1, AudioInputSource.MIC))
        assertEquals("● 번역 중 · 🎤 마이크 듣기 · ROKID 연결 대기", UiPolicy.headerStatus(true, true, 0, AudioInputSource.MIC))
        assertEquals("● 번역 중 · 🎤 마이크 듣기 · ROKID 미연결", UiPolicy.headerStatus(true, false, 0, AudioInputSource.MIC))
        assertEquals("● 대기 중 · ROKID 미연결", UiPolicy.headerStatus(false, false, 0, AudioInputSource.MIC))
    }

    @Test
    fun `캡처_차단_헤더와_상태_줄은_내부소리는_DRM_Chrome_안내_마이크는_무음_안내다`() {
        // 내부 소리 — DRM·캡처 차단 + Chrome/마이크 전환 안내
        assertTrue(UiPolicy.headerStatusBlocked().contains("DRM"))
        assertTrue(UiPolicy.headerStatusBlocked(AudioInputSource.INTERNAL).contains("캡처 차단"))
        val internalBlocked = UiPolicy.statusLine(
            capturing = true, blocked = true, error = "", notice = "",
            source = AudioInputSource.INTERNAL, linkOn = true, connected = 1
        )
        assertEquals(SubtitleDisplayPolicy.CAPTURE_BLOCKED_MESSAGE, internalBlocked)
        assertTrue(internalBlocked.contains("Chrome 브라우저"))
        assertTrue(internalBlocked.contains("'마이크' 모드로 전환"))
        assertTrue(internalBlocked.contains("0 샘플"))

        // 마이크 듣기 — DRM 이 아니라 마이크 무음(음량·마이크 확인) 안내
        val micHeader = UiPolicy.headerStatusBlocked(AudioInputSource.MIC)
        assertFalse(micHeader.contains("DRM"))
        assertTrue(micHeader.contains("마이크"))
        val micBlocked = UiPolicy.statusLine(
            capturing = true, blocked = true, error = "", notice = "",
            source = AudioInputSource.MIC, linkOn = true, connected = 1
        )
        assertEquals(SubtitleDisplayPolicy.MIC_NO_SIGNAL_MESSAGE, micBlocked)
        assertFalse(micBlocked.contains("DRM"))
        assertTrue(micBlocked.contains("마이크"))
        assertTrue(micBlocked.contains("볼륨"))

        // 정상 청취 안내 — 마이크는 정상 음량 안내, 내부 소리는 유튜브 재생 안내
        val micListening = UiPolicy.statusLine(true, false, "", "", AudioInputSource.MIC, true, 1)
        assertTrue(micListening.contains("마이크로 듣고 있어요"))
        assertTrue(micListening.contains("정상 음량"))
        val internalListening = UiPolicy.statusLine(true, false, "", "", AudioInputSource.INTERNAL, true, 1)
        assertTrue(internalListening.contains("소리를 듣고 있어요"))

        // ROKID 연결 상태 안내 — 연결 전·대기 중일 때 상태 줄에 함께 알려 준다
        val internalNotLinked = UiPolicy.statusLine(true, false, "", "", AudioInputSource.INTERNAL, linkOn = false, connected = 0)
        assertTrue(internalNotLinked.contains("소리를 듣고 있어요"))
        assertTrue(internalNotLinked.contains("ROKID 연결을 켜야"))
        val waiting = UiPolicy.statusLine(true, false, "", "", AudioInputSource.MIC, linkOn = true, connected = 0)
        assertTrue(waiting.contains("ROKID 연결 대기"))
        val connected = UiPolicy.statusLine(true, false, "", "", AudioInputSource.MIC, linkOn = true, connected = 1)
        assertFalse(connected.contains("ROKID"))
    }

    @Test
    fun `1탭_마이크_전환_버튼은_내부소리에서_0샘플_차단일_때만_보인다`() {
        assertTrue(UiPolicy.MIC_SWITCH_BUTTON.contains("마이크"))
        assertTrue(UiPolicy.MIC_SWITCH_BUTTON.contains("1탭"))
        assertTrue(UiPolicy.blockedSwitchHint().contains("Chrome 브라우저"))
        assertTrue(UiPolicy.blockedSwitchHint().contains("마이크"))
        assertTrue(UiPolicy.showMicSwitch(true, true, AudioInputSource.INTERNAL))
        assertFalse("마이크 모드에서는 1탭 전환 버튼이 필요 없다", UiPolicy.showMicSwitch(true, true, AudioInputSource.MIC))
        assertFalse(UiPolicy.showMicSwitch(true, false, AudioInputSource.INTERNAL))
        assertFalse(UiPolicy.showMicSwitch(false, true, AudioInputSource.INTERNAL))
        // 입력 소스 설명 문구
        assertTrue(UiPolicy.sourceNote(AudioInputSource.INTERNAL).contains("Chrome 브라우저"))
        assertTrue(UiPolicy.sourceNote(AudioInputSource.MIC).contains("MediaProjection 동의 창 없음"))
        assertTrue(UiPolicy.idleStatusLine(AudioInputSource.MIC).contains("마이크"))
        assertTrue(UiPolicy.idleStatusLine(AudioInputSource.INTERNAL).contains("내부 소리"))
    }

    // ── ① 마이크 듣기 서비스: AudioRecord(MIC) · mic FGS · 즉시 해제 ──

    @Test
    fun `마이크_듣기는_AudioRecord_MIC로_시작하고_MediaProjection_동의_없이_마이크_FGS_타입을_쓴다`() {
        val service = source("AudioCaptureService.kt")
        // 동의 없이 바로 시작하는 입구 · 소스 extra
        assertTrue(service.contains("const val EXTRA_SOURCE = \"source\""))
        assertTrue(service.contains("fun startMic(context: Context)"))
        assertTrue(service.contains("putExtra(EXTRA_SOURCE, AudioInputSource.KEY_MIC)"))
        // 매니페스트와 같은 마이크 FGS 타입
        assertTrue(service.contains("ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE"))
        assertTrue(service.contains("AudioInputSource.fromKey(intent?.getStringExtra(EXTRA_SOURCE))"))
        // AudioRecord(MediaRecorder.AudioSource.MIC, 16000, CHANNEL_IN_MONO, ENCODING_PCM_16BIT, …)
        val mic = between(service, "private fun startMicCapture()", "private fun beginSession(")
        assertTrue(mic.contains("MediaRecorder.AudioSource.MIC"))
        assertTrue(mic.contains("AudioSpec.SAMPLE_RATE"))
        assertTrue(mic.contains("AudioFormat.CHANNEL_IN_MONO"))
        assertTrue(mic.contains("AudioFormat.ENCODING_PCM_16BIT"))
        assertTrue(mic.contains("AudioRecord("))
        assertFalse("마이크 시작 경로는 MediaProjection 동의 토큰을 쓰지 않는다", mic.contains("MediaProjection"))
        assertFalse(mic.contains("resultCode"))
        // 파이프라인은 입력 소스를 그대로 받아 VAD 임계값·안내를 바꾼다
        assertTrue(service.contains("inputSource = activeSource"))
        assertTrue(service.contains("TranslateRuntime.onCaptureStarted(activeSource)"))
    }

    @Test
    fun `마이크_세션은_중지_오류_타임아웃에서_AudioRecord와_프로젝션을_즉시_반납한다`() {
        val service = source("AudioCaptureService.kt")
        val stop = between(service, "private fun stopCapture(", "override fun onDestroy()")
        assertTrue(stop.contains("rec.stop()"))
        assertTrue(stop.contains("rec.release()"))
        assertTrue(stop.contains("projection?.stop()"))
        assertTrue(stop.contains("audioRecord = null"))
        assertTrue(stop.contains("running = false"))
        assertTrue(stop.contains("isActive = false"))
        // 오류(읽기 오류·루프 예외)도 stopCapture 로 간다
        val loop = between(service, "private fun captureLoop(", "private fun workerLoop(")
        assertTrue(loop.contains("stopCapture("))
        // onTimeout (Android 15/16) 도 stopCapture — 마이크도 즉시 반납
        val timeout = between(service, "override fun onTimeout(", "private fun stopForegroundCompat(")
        assertTrue(timeout.contains("stopCapture("))
        // onDestroy 도 정리
        val destroy = between(service, "override fun onDestroy()", "override fun onTimeout(")
        assertTrue(destroy.contains("stopCapture("))
        // 알림 문구: 마이크 모드에서 DRM 대신 마이크 무음 안내
        assertTrue(service.contains("마이크에 소리가 안 들어와요"))
        assertTrue(service.contains("Chrome 브라우저 또는 마이크 모드로 전환"))
    }

    @Test
    fun `메인_화면은_마이크_모드에서_동의_창_없이_바로_시작하고_1탭_전환으로_다시_시작한다`() {
        val main = source("MainActivity.kt")
        val start = between(main, "private fun startForCurrentSource()", "private fun startMicCapture()")
        assertTrue(start.contains("if (prefs.inputSource == AudioInputSource.MIC)"))
        assertTrue(start.contains("startMicCapture()"))
        assertTrue(start.contains("launchProjection()"))
        val mic = between(main, "private fun startMicCapture()", "private fun onSourceChipTapped(")
        assertTrue(mic.contains("AudioCaptureService.startMic(this)"))
        assertFalse("마이크 시작은 MediaProjection 동의 창을 열지 않는다", mic.contains("launchProjection"))
        assertFalse(mic.contains("projectionLauncher"))
        // 세그먼트 칩 + 1탭 전환 버튼 배선
        assertTrue(main.contains("btnSourceInternal.setOnClickListener { onSourceChipTapped(AudioInputSource.INTERNAL) }"))
        assertTrue(main.contains("btnSourceMic.setOnClickListener { onSourceChipTapped(AudioInputSource.MIC) }"))
        assertTrue(main.contains("btnSwitchMic.setOnClickListener { onSourceChipTapped(AudioInputSource.MIC) }"))
        assertTrue(main.contains("UiPolicy.MIC_SWITCH_BUTTON"))
        assertTrue(main.contains("UiPolicy.showMicSwitch(capturing, TranslateRuntime.captureBlocked, source)"))
        val tap = between(main, "private fun onSourceChipTapped(", "private fun waitStoppedThenStart(")
        assertTrue(tap.contains("prefs.inputSource = target"))
        assertTrue(tap.contains("AudioCaptureService.stop(this)"))
        assertTrue(tap.contains("waitStoppedThenStart"))
        // 설정 화면에도 입력 소스 선택이 있다
        val settings = source("SettingsActivity.kt")
        assertTrue(settings.contains("AudioInputSource.values().map { source ->"))
        assertTrue(settings.contains("UiPolicy.sourceNote(prefs.inputSource)"))
        assertTrue(settings.contains("prefs.inputSource = source"))
    }

    // ── ② API 키 👁️ 보기/숨기기 · 📋 복사 ─────────────────────────────

    @Test
    fun `API_키_보기_숨기기_정책은_기본_숨김이고_토글로_평문과_마스킹을_오간다`() {
        assertFalse(ApiKeyFieldPolicy.DEFAULT_VISIBLE)
        assertEquals("👁️ 보기", ApiKeyFieldPolicy.toggleLabel(false))
        assertEquals("🙈 숨기기", ApiKeyFieldPolicy.toggleLabel(true))
        assertEquals("📋 복사", ApiKeyFieldPolicy.BUTTON_COPY)
        assertTrue(ApiKeyFieldPolicy.nextVisible(false))
        assertFalse(ApiKeyFieldPolicy.nextVisible(true))
        assertFalse("엔진을 바꾸면 항상 숨김", ApiKeyFieldPolicy.visibleAfterEngineSwitch())

        val hidden = ApiKeyFieldPolicy.inputType(false)
        val visible = ApiKeyFieldPolicy.inputType(true)
        assertNotEquals(hidden, visible)
        assertEquals(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, hidden)
        assertEquals(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, visible)
        assertNotEquals(InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
    }

    @Test
    fun `API_키_복사는_앞뒤_공백만_다듬고_빈_값은_복사하지_않고_안내한다`() {
        assertEquals("AIzaSyTEST", ApiKeyFieldPolicy.copyValue("  AIzaSyTEST \n"))
        assertNull(ApiKeyFieldPolicy.copyValue(""))
        assertNull(ApiKeyFieldPolicy.copyValue("   "))
        assertNull(ApiKeyFieldPolicy.copyValue(null))
        assertEquals("복사됐어요", ApiKeyFieldPolicy.COPIED_MESSAGE)
        assertEquals("복사됐어요", ApiKeyFieldPolicy.copyMessage("AIzaSyTEST"))
        assertEquals(ApiKeyFieldPolicy.NOTHING_TO_COPY_MESSAGE, ApiKeyFieldPolicy.copyMessage("  "))
        assertTrue(ApiKeyFieldPolicy.copyMessage("").contains("없어요"))
        assertTrue(ApiKeyFieldPolicy.note().contains("보기"))
        assertTrue(ApiKeyFieldPolicy.note().contains("복사"))
        assertTrue(ApiKeyFieldPolicy.note().contains("펌업 비밀번호"))
        assertTrue(ApiKeyFieldPolicy.note().contains("•"))
    }

    @Test
    fun `Gemini_OpenAI_Groq_모든_엔진의_API_키_필드에_같은_보기_복사_정책을_쓴다`() {
        // 엔진별 키 저장 이름이 따로 있고, 셋 다 같은 필드 정책(복사·보기)을 쓴다
        for (engine in TranslationEngine.ALL) {
            val prefName = Prefs.apiKeyPrefName(engine)
            assertTrue(prefName.startsWith("api_key_"))
            assertTrue(ApiKeyFieldPolicy.copyValue("test-key-${engine.id}") != null)
            assertEquals("복사됐어요", ApiKeyFieldPolicy.copyMessage("test-key-${engine.id}"))
            assertEquals("👁️ 보기", ApiKeyFieldPolicy.toggleLabel(false))
            assertEquals("🙈 숨기기", ApiKeyFieldPolicy.toggleLabel(true))
        }
        assertEquals(3, TranslationEngine.ALL.size)

        val settings = source("SettingsActivity.kt")
        // 입력 칸 옆(바로 아래 줄)에 👁️ 보기/숨기기 + 📋 복사 버튼 두 개
        assertTrue(settings.contains("btnToggleApiKey = newButton(ApiKeyFieldPolicy.toggleLabel(ApiKeyFieldPolicy.DEFAULT_VISIBLE)"))
        assertTrue(settings.contains("btnCopyApiKey = newButton(ApiKeyFieldPolicy.BUTTON_COPY"))
        assertTrue(settings.contains("keyCard.addView(row(btnToggleApiKey, btnCopyApiKey))"))
        assertTrue(settings.contains("btnToggleApiKey.setOnClickListener"))
        assertTrue(settings.contains("apiKeyVisible = ApiKeyFieldPolicy.nextVisible(apiKeyVisible)"))
        assertTrue(settings.contains("applyApiKeyVisibility()"))
        assertTrue(settings.contains("btnCopyApiKey.setOnClickListener { copyApiKeyToClipboard() }"))
        // 복사 → 클립보드 + "복사됐어요" 토스트
        val copy = between(settings, "private fun copyApiKeyToClipboard()", "// ── 🔄 펌업")
        assertTrue(copy.contains("ApiKeyFieldPolicy.copyValue(etApiKey.text?.toString())"))
        assertTrue(copy.contains("ClipData.newPlainText(ApiKeyFieldPolicy.CLIP_LABEL, value)"))
        assertTrue(copy.contains("setPrimaryClip"))
        assertTrue(copy.contains("ApiKeyFieldPolicy.COPIED_MESSAGE"))
        assertTrue(copy.contains("Toast.makeText"))
        // 엔진을 바꾸면 숨김으로 돌아간다
        val select = between(settings, "private fun selectEngine(", "private fun applyApiKeyVisibility()")
        assertTrue(select.contains("apiKeyVisible = ApiKeyFieldPolicy.visibleAfterEngineSwitch()"))
        // 처음엔 숨김 입력 타입
        assertTrue(settings.contains("inputType = ApiKeyFieldPolicy.inputType(ApiKeyFieldPolicy.DEFAULT_VISIBLE)"))
        assertTrue(settings.contains("etApiKey.inputType = ApiKeyFieldPolicy.inputType(apiKeyVisible)"))
        assertTrue(settings.contains("btnToggleApiKey.text = ApiKeyFieldPolicy.toggleLabel(apiKeyVisible)"))
        // API 키 패널에 정책 안내가 있다
        assertTrue(settings.contains("keyCard.addView(note(ApiKeyFieldPolicy.note()))"))
    }

    // ── ③ 펌업 비밀번호는 계속 마스킹 · 복사 불가 ────────────────────

    @Test
    fun `펌업_비밀번호는_계속_numberPassword_마스킹이며_보기_복사_기능을_절대_쓰지_않는다`() {
        val gate = source("UpdatePasswordGate.kt")
        // 기존 보호 그대로
        assertTrue(gate.contains("InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD"))
        assertTrue(gate.contains("IMPORTANT_FOR_AUTOFILL_NO"))
        assertTrue(gate.contains("isSaveEnabled = false"))
        assertTrue(gate.contains("setText(\"\")"))
        assertTrue(gate.contains("LengthFilter(UpdatePasswordPolicy.LENGTH)"))
        assertTrue(gate.contains("UpdatePasswordPolicy.verify(entered)"))
        // 보기/복사 기능이 없다 — 정책 객체·클립보드·평문 타입·문구 무엇도 쓰지 않는다
        for (bad in listOf(
            "ApiKeyFieldPolicy", "Clipboard", "ClipData", "setPrimaryClip",
            "TYPE_TEXT_VARIATION_VISIBLE_PASSWORD", "VISIBLE_PASSWORD", "복사", "보기", "숨기기"
        )) {
            assertFalse("펌업 비밀번호 다이얼로그에 '$bad' 가 있으면 안 된다", gate.contains(bad))
        }
        // 다이얼로그에 버튼 추가(보기/복사) 없이 확인·취소 두 버튼만 쓴다
        assertTrue(gate.contains(".setPositiveButton(\"확인\", null)"))
        assertTrue(gate.contains(".setNegativeButton(\"취소\", null)"))
        assertFalse(gate.contains("btnToggle"))
        assertFalse(gate.contains("btnCopy"))
        // 비밀번호 원문은 여전히 어디에도 없다 (해시만)
        val policy = source("UpdatePasswordPolicy.kt")
        assertTrue(policy.contains("SALT"))
        assertTrue(policy.contains("sha256Hex"))
    }

    @Test
    fun `기존_v1_0_기능과_문구는_그대로_유지된다`() {
        val settings = source("SettingsActivity.kt")
        // 자동 펌업 스위치 · 펌업 비밀번호 게이트 · ROKID 연결 · 4줄 팝업
        assertTrue(settings.contains("swUpdateAutoPush = Switch(this)"))
        assertTrue(settings.contains("UpdatePasswordGate.prompt(this) { runPhoneUpdate(remote) }"))
        assertTrue(settings.contains("UiPolicy.autoPushNote(prefs.autoPushGlasses)"))
        val main = source("MainActivity.kt")
        assertTrue(main.contains("UiPolicy.APP_TITLE"))
        assertTrue(main.contains("UiPolicy.linkChipText(linkOn, clients)"))
        assertTrue(main.contains("UiPolicy.summaryLine(prefs.subtitleOptions(), source)"))
        assertEquals(4, UiPolicy.MENU.size)
        assertEquals("Balni 유튜브영상번역", UiPolicy.APP_TITLE)
        assertEquals("Balni 유튜브영상번역 안경", UiPolicy.GLASSES_APP_NAME)
        assertNotNull(UiPolicy.menuRow(UiPolicy.PANEL_API))
    }
}
