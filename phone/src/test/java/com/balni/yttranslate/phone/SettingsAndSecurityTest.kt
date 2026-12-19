package com.balni.yttranslate.phone

import com.balni.yttranslate.shared.caption.SubtitleItem
import com.balni.yttranslate.shared.engine.TranslationEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 설정 저장 정책 · API 키 마스킹 · 후원 정책 · 최근 자막 코덱 ·
 * **펌업 비밀번호 게이트**(솔트+SHA-256, 평문 비노출) · 공통 안전장치(EdgeInsetPolicy · CrashRecorder) 검증.
 */
class SettingsAndSecurityTest {

    // ── API 키 · 엔진 설정 ────────────────────────────────────────────

    @Test
    fun `API_키는_앞뒤_공백만_다듬고_비우면_지운다`() {
        assertEquals("AIzaABC", SettingsPolicy.normalizeApiKey("  AIzaABC \n"))
        assertEquals(SettingsPolicy.API_SAVED_MESSAGE, SettingsPolicy.apiSaveMessage("AIzaABC"))
        assertEquals(SettingsPolicy.API_CLEARED_MESSAGE, SettingsPolicy.apiSaveMessage("   "))
        assertEquals("✓ 설정이 저장되었습니다", SettingsPolicy.savedText())
        assertEquals("✓ API 키가 저장되었습니다", SettingsPolicy.savedText(SettingsPolicy.API_SAVED_MESSAGE))
    }

    @Test
    fun `키_형식은_경고만_하고_막지_않는다`() {
        assertNull(SettingsPolicy.keyFormatWarning(TranslationEngine.GEMINI, "AIzaSy123"))
        assertNotNull(SettingsPolicy.keyFormatWarning(TranslationEngine.GEMINI, "sk-123"))
        assertNull(SettingsPolicy.keyFormatWarning(TranslationEngine.OPENAI, "sk-123"))
        assertNull(SettingsPolicy.keyFormatWarning(TranslationEngine.GROQ, "gsk_123"))
        assertNotNull(SettingsPolicy.keyFormatWarning(TranslationEngine.GROQ, "abc"))
        assertNull(SettingsPolicy.keyFormatWarning(TranslationEngine.GEMINI, ""))
    }

    @Test
    fun `키_요약은_원문을_드러내지_않는다`() {
        val key = "AIzaSyD-dummy-secret-1234"
        val masked = SettingsPolicy.maskKey(key)
        assertFalse(masked.contains(key))
        assertFalse(masked.contains("dummy-secret"))
        assertTrue(masked.contains("AIza"))
        assertTrue(masked.contains("(저장됨"))
        assertEquals("저장된 키 없음", SettingsPolicy.maskKey("  "))
        assertEquals("•••••••• (저장됨)", SettingsPolicy.maskKey("short"))
    }

    @Test
    fun `엔진_안내는_무료_한도와_과금과_키_보관을_알려준다`() {
        for (e in TranslationEngine.ALL) {
            val notes = SettingsPolicy.engineNotes(e)
            assertEquals(3, notes.size)
            assertTrue(notes[0].contains(if (e.freeTierAvailable) "무료" else "과금"))
            assertTrue(notes[1].contains("과금") || notes[1].contains("무료"))
            assertTrue(notes[2].contains("이 휴대폰에만"))
            assertTrue(notes[2].contains("들어가지 않습니다"))
            assertTrue(SettingsPolicy.issueGuide(e).contains(e.consoleUrl))
            assertTrue(SettingsPolicy.engineChipLine(e).contains(e.label))
        }
        assertTrue(SettingsPolicy.engineChipLine(TranslationEngine.GEMINI).contains("무료 티어"))
        assertTrue(SettingsPolicy.engineChipLine(TranslationEngine.OPENAI).contains("사용량 과금"))
    }

    // ── 후원(카카오페이) ──────────────────────────────────────────────

    @Test
    fun `후원은_카카오페이_기본_링크와_1000_2000원_구조를_그대로_쓴다`() {
        assertEquals("https://qr.kakaopay.com/281006011000037244641399", DonationPolicy.DEFAULT_LINK)
        assertEquals(listOf(1000, 2000), DonationPolicy.AMOUNTS)
        assertEquals(listOf("1,000원", "2,000원"), DonationPolicy.choiceLabels())
        assertTrue(DonationPolicy.isAllowedAmount(1000))
        assertFalse(DonationPolicy.isAllowedAmount(3000))
        assertEquals("1,000원", DonationPolicy.amountLabel(1000))
        assertEquals(DonationPolicy.DEFAULT_LINK, DonationPolicy.resolveLink(null))
        assertEquals(DonationPolicy.DEFAULT_LINK, DonationPolicy.resolveLink("  "))
        assertEquals(DonationPolicy.DEFAULT_LINK, DonationPolicy.resolveLink("javascript:alert(1)"))
        assertEquals("https://qr.kakaopay.com/abc", DonationPolicy.normalizeLink("  qr.kakaopay.com/abc  "))
        assertNull(DonationPolicy.normalizeLink("not a url"))
        assertTrue(DonationPolicy.confirmMessage(1000).contains("1,000원"))
        assertTrue(DonationPolicy.linkSummary(null).contains("기본 카카오페이"))
        assertEquals(DonationPolicy.TITLE, "☕ 커피 한 잔 후원하기")
        assertEquals(DonationPolicy.BUTTON_TEXT, "☕ 커피 한 잔 후원하기")
    }

    // ── 최근 자막 코덱 ────────────────────────────────────────────────

    @Test
    fun `최근_자막은_Prefs_문자열로_왕복하고_깨진_값은_null이다`() {
        val item = SubtitleItem(
            id = "sub-3-100", korean = "안녕하세요\n반갑습니다", lines = listOf("안녕하세요", "반갑습니다"),
            original = "Hello \"everyone\"", langCode = "EN", badge = "[EN]", createdAtMs = 123L, durationMs = 8000L, engineId = "groq"
        )
        val json = PrefsCodec.encodeSubtitle(item)
        assertFalse(json.contains('\n'))
        val back = PrefsCodec.decodeSubtitle(json)
        assertNotNull(back)
        assertEquals(item.korean, back!!.korean)
        assertEquals(listOf("안녕하세요", "반갑습니다"), back.lines)
        assertEquals(item.original, back.original)
        assertEquals("EN", back.langCode)
        assertEquals("[EN]", back.badge)
        assertEquals(123L, back.createdAtMs)
        assertEquals(8000L, back.durationMs)
        assertEquals("groq", back.engineId)
        assertNull(PrefsCodec.decodeSubtitle(""))
        assertNull(PrefsCodec.decodeSubtitle("not json"))
        assertNull(PrefsCodec.decodeSubtitle("""{"korean":""}"""))
    }

    // ── 펌업 비밀번호 게이트 ──────────────────────────────────────────

    @Test
    fun `펌업_비밀번호_정책은_솔트와_SHA_256_해시로만_검증하고_평문_비밀번호를_담지_않는다`() {
        // 해시 규격 (NIST 테스트 벡터)
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", UpdatePasswordPolicy.sha256Hex("abc"))
        // 솔트 + 입력값 해시가 그대로 계산된다
        assertEquals(UpdatePasswordPolicy.sha256Hex(UpdatePasswordPolicy.SALT + "test"), UpdatePasswordPolicy.hashOf("test"))
        assertEquals(64, UpdatePasswordPolicy.EXPECTED_HASH.length)
        assertTrue(UpdatePasswordPolicy.EXPECTED_HASH.all { it in "0123456789abcdef" })
        assertEquals(4, UpdatePasswordPolicy.LENGTH)
        // 잘못된 입력은 모두 거부한다
        for (bad in listOf("", " ", "1", "12", "12345", "abcd", "00a0", " 123", "－１２３", null)) {
            assertFalse("'$bad' 는 거부되어야 한다", UpdatePasswordPolicy.verify(bad))
        }
        assertEquals(UpdatePasswordPolicy.WRONG_MESSAGE, UpdatePasswordPolicy.resultMessage("0000"))
        assertEquals(UpdatePasswordPolicy.WRONG_MESSAGE, UpdatePasswordPolicy.resultMessage(""))
        assertFalse(UpdatePasswordPolicy.verify(" 0000 "))
    }

    @Test
    fun `펌업_비밀번호_게이트는_자동채우기와_저장을_막고_4자리_숫자_마스킹_입력만_받는다`() {
        // 화면 문구에 숫자 비밀번호를 노출하지 않는다 ("4자리" 같은 자릿수 안내만)
        assertFalse(UpdatePasswordPolicy.HINT.any { it in '0'..'9' })
        assertFalse(Regex("\\d{4}").containsMatchIn(UpdatePasswordPolicy.MESSAGE))
        assertTrue(UpdatePasswordPolicy.MESSAGE.contains("4자리"))
        assertTrue(UpdatePasswordPolicy.WRONG_MESSAGE.contains("맞지 않습니다"))
        // gate 소스: 완전 공란 시작·numberPassword·자동채우기 차단·저장 금지
        val src = readSource("src/main/java/com/balni/yttranslate/phone/UpdatePasswordGate.kt")
        assertNotNull(src)
        val s = src!!
        assertTrue(s.contains("TYPE_NUMBER_VARIATION_PASSWORD"))
        assertTrue(s.contains("IMPORTANT_FOR_AUTOFILL_NO"))
        assertTrue(s.contains("isSaveEnabled = false"))
        assertTrue(s.contains("setText(\"\")"))
        assertTrue(s.contains("LengthFilter(UpdatePasswordPolicy.LENGTH)"))
        assertTrue(s.contains("UpdatePasswordPolicy.verify(entered)"))
    }

    @Test
    fun `펌업_다운로드_경로는_비밀번호_게이트를_거치고_자동_펌업은_이미_받은_APK만_쓴다`() {
        assertEquals(
            "https://api.github.com/repos/ssil247-boop/balni-yt-translate/releases/tags/apk-latest",
            UpdateManager.RELEASE_API
        )
        assertTrue(UpdateManager.PASSWORD_REQUIRED_MESSAGE.contains("펌업 비밀번호"))
        assertFalse(UpdateManager.PASSWORD_REQUIRED_MESSAGE.any { it in '0'..'9' })

        // 매니페스트의 다운로드 확인 → 게이트 → downloadAsync 순서 (수동 경로)
        val settings = readSource("src/main/java/com/balni/yttranslate/phone/SettingsActivity.kt")!!
        assertTrue(settings.contains("UpdatePasswordGate.prompt(this) { runPhoneUpdate(remote) }"))
        assertTrue(settings.contains("UpdatePasswordGate.prompt(this) { pushGlassesWithCheck() }"))
        val main = readSource("src/main/java/com/balni/yttranslate/phone/MainActivity.kt")!!
        assertTrue(main.contains("UpdatePasswordGate.prompt(this@MainActivity) { runPhoneUpdate(remote) }"))
        // 자동 펌업 경로는 allowNetworkDownload = manual (자동이면 false → 이미 받아 둔 APK 만)
        val runtime = readSource("src/main/java/com/balni/yttranslate/phone/TranslateRuntime.kt")!!
        assertTrue(runtime.contains("allowNetworkDownload = manual"))
        // 자동 펌업 기본값은 항상 ON
        assertTrue(Prefs.DEFAULT_AUTO_PUSH_GLASSES)
        assertEquals(true, Prefs.DEFAULT_AUTO_PUSH_GLASSES)
    }

    @Test
    fun `평문_비밀번호나_API_키가_소스와_문서에_하드코딩되어_있지_않다`() {
        val roots = listOf("src/main", "src/test", "../docs", "../shared/src/main", "../glasses/src/main")
        val suspicious = ArrayList<String>()
        for (root in roots) {
            val dir = java.io.File(root)
            if (!dir.exists()) continue
            dir.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "xml", "md", "txt", "properties", "json") }.forEach { f ->
                val text = runCatching { f.readText() }.getOrDefault("")
                // 실제 키처럼 보이는 40자 이상 토큰 (테스트의 더미 'a'.repeat(64) 같은 반복 문자열은 제외)
                Regex("(AIza[0-9A-Za-z_\\-]{30,})|(sk-[0-9A-Za-z]{30,})|(gsk_[0-9A-Za-z]{30,})").findAll(text).forEach { m ->
                    suspicious.add("${f.path}: ${m.value.take(10)}…")
                }
            }
        }
        assertTrue("하드코딩된 키로 보이는 문자열: $suspicious", suspicious.isEmpty())
    }

    @Test
    fun `펌업_화면에_자동_펌업_ON_OFF_스위치가_기본_ON으로_있고_안내_문구는_기능만_설명한다`() {
        assertTrue(Prefs.DEFAULT_AUTO_PUSH_GLASSES)
        assertTrue(UiPolicy.autoPushNote(true).contains("켜짐"))
        assertTrue(UiPolicy.autoPushNote(true).contains("기본값 ON"))
        assertTrue(UiPolicy.autoPushNote(false).contains("꺼짐"))
        val settings = readSource("src/main/java/com/balni/yttranslate/phone/SettingsActivity.kt")!!
        assertTrue(settings.contains("textView(\"자동 펌업\""))
        assertTrue(settings.contains("swUpdateAutoPush = Switch(this)"))
        assertTrue(settings.contains("swUpdateAutoPush.setOnCheckedChangeListener"))
        assertTrue(settings.contains("swUpdateAutoPush.isChecked = prefs.autoPushGlasses"))
        assertTrue(settings.contains("UiPolicy.autoPushNote(prefs.autoPushGlasses)"))
        // UI 문구·소스에 "공통사항" 류 표현이 없다
        val forbidden = listOf("공통사항", "Balni 앱 공통", "모든 Balni 앱", "모든앱 공통")
        for (root in listOf("src/main", "../shared/src/main", "../glasses/src/main")) {
            val dir = java.io.File(root)
            if (!dir.exists()) continue
            dir.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "xml") }.forEach { f ->
                val text = f.readText()
                for (bad in forbidden) {
                    assertFalse("${f.path} 에 금지 문구 '$bad'", text.contains(bad))
                }
            }
        }
    }

    // ── 공통 안전장치: EdgeInsetPolicy · CrashRecorder ────────────────

    @Test
    fun `edge_to_edge_인셋은_상태바와_내비게이션_바_키보드_중_큰_쪽을_패딩으로_준다`() {
        val p = EdgeInsetPolicy.padding(
            statusBarsTop = 84, navigationBarsBottom = 60, left = 0, right = 0, imeBottom = 0
        )
        assertEquals(EdgeInsetPolicy.Padding(0, 84, 0, 60), p)
        val withIme = EdgeInsetPolicy.padding(84, 60, 12, 12, imeBottom = 720)
        assertEquals(EdgeInsetPolicy.Padding(12, 84, 12, 720), withIme)
        assertEquals(EdgeInsetPolicy.Padding(0, 0, 0, 0), EdgeInsetPolicy.padding(-5, -1, -2, -3))
        assertEquals(66, EdgeInsetPolicy.topWithFallback(0, 66))
        assertEquals(84, EdgeInsetPolicy.topWithFallback(84, 66))
        assertEquals(0, EdgeInsetPolicy.topWithFallback(0, -1))
    }

    @Test
    fun `crash_recorder_는_시각_스레드_예외_스택을_한_건으로_남기고_오래된_기록부터_버린다`() {
        val entry = CrashRecorder.formatEntry(
            nowMs = 0L,
            threadName = "main",
            throwable = IllegalStateException("테스트 오류")
        )
        assertTrue(entry.startsWith("═══ "))
        assertTrue(entry.contains("thread=main"))
        assertTrue(entry.contains("java.lang.IllegalStateException: 테스트 오류"))
        assertTrue(entry.contains("at "))
        assertEquals("최근 오류 기록 없음", CrashRecorder.summaryOf(""))
        val summary = CrashRecorder.summaryOf(entry + entry)
        assertTrue(summary.startsWith("최근 오류 2건 · "))
        assertTrue(summary.contains("IllegalStateException"))

        val e1 = CrashRecorder.formatEntry(1L, "t1", RuntimeException("first"))
        val e2 = CrashRecorder.formatEntry(2L, "t2", RuntimeException("second"))
        val e3 = CrashRecorder.formatEntry(3L, "t3", RuntimeException("third"))
        val all = e1 + e2 + e3
        val limit = (e2 + e3).toByteArray(Charsets.UTF_8).size + 16
        val trimmed = CrashRecorder.trimToMax(all, limit)
        assertTrue(trimmed.toByteArray(Charsets.UTF_8).size <= limit)
        assertFalse(trimmed.contains("first"))
        assertTrue(trimmed.contains("second"))
        assertTrue(trimmed.contains("third"))
        assertEquals(all, CrashRecorder.trimToMax(all, CrashRecorder.MAX_BYTES))
        assertEquals("crash_log.txt", CrashRecorder.FILE_NAME)
    }

    private fun readSource(relative: String): String? {
        val candidates = listOf(java.io.File(relative), java.io.File("phone/$relative"))
        return candidates.firstOrNull { it.exists() }?.readText()
    }
}
