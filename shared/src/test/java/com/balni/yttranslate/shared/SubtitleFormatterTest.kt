package com.balni.yttranslate.shared

import com.balni.yttranslate.shared.caption.SubtitleDisplayPolicy
import com.balni.yttranslate.shared.caption.SubtitleFontSize
import com.balni.yttranslate.shared.caption.SubtitleItem
import com.balni.yttranslate.shared.caption.SubtitleOptions
import com.balni.yttranslate.shared.text.LanguageBadge
import com.balni.yttranslate.shared.text.SubtitleFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 자막 줄바꿈·길이 제한·언어 뱃지·표시 정책(3/5/8초, 1/2줄, 소/중/대) 검증 */
class SubtitleFormatterTest {

    @Test
    fun `공백과_줄바꿈을_펴고_따옴표를_뗀다`() {
        assertEquals("안녕하세요 반갑습니다", SubtitleFormatter.normalize("  \"안녕하세요\n\n  반갑습니다\"  "))
        assertEquals("", SubtitleFormatter.normalize("   \n\t "))
    }

    @Test
    fun `한_줄_글자수를_넘으면_공백에서_나누고_모든_줄이_제한_이하다`() {
        val text = "오늘 이 영상에서 정말 중요한 이야기를 해 볼게요"
        val wrapped = SubtitleFormatter.wrap(text, maxCharsPerLine = 12, maxLines = 2)
        assertEquals(2, wrapped.lines.size)
        assertTrue(wrapped.truncated)
        wrapped.lines.forEach { assertTrue("줄 길이 ${it.length} <= 12 : '$it'", it.length <= 12) }
        assertTrue(wrapped.lines.last().endsWith("…"))
        // 공백이 뒤쪽 절반에 있으면 단어 중간을 자르지 않는다
        assertFalse(wrapped.lines[0].endsWith("이"))
    }

    @Test
    fun `짧은_글은_한_줄로_그대로_들어간다`() {
        val w = SubtitleFormatter.wrap("안녕하세요", 12, 2)
        assertEquals(listOf("안녕하세요"), w.lines)
        assertFalse(w.truncated)
    }

    @Test
    fun `여러_줄로_들어가는_긴_글은_2줄까지_나머지는_말줄임`() {
        val long = "가나다라마바사아자차카타파하가나다라마바사아자차카타파하가나다라마바사아자차"
        val w = SubtitleFormatter.wrap(long, 14, 2)
        assertEquals(2, w.lines.size)
        assertTrue(w.truncated)
        w.lines.forEach { assertTrue(it.length <= 14) }
        assertTrue(w.lines[1].endsWith("…"))
    }

    @Test
    fun `1줄_설정이면_한_줄만_남기고_자른다`() {
        val w = SubtitleFormatter.wrap("오늘 이 영상에서 정말 중요한 이야기를 해 볼게요", 14, 1)
        assertEquals(1, w.lines.size)
        assertTrue(w.lines[0].length <= 14)
        assertTrue(w.lines[0].endsWith("…"))
    }

    @Test
    fun `줄바꿈이_있는_모델_응답도_공백으로_펴고_다시_나눈다`() {
        val w = SubtitleFormatter.wrap("첫째 줄\n둘째 줄", 14, 2)
        assertEquals("첫째 줄 둘째 줄", w.text)
    }

    @Test
    fun `감지_언어_뱃지는_EN_JA_ZH_KO_등_두_글자로_맞춘다`() {
        assertEquals("[EN]", LanguageBadge.badge("english"))
        assertEquals("[EN]", LanguageBadge.badge("en-US"))
        assertEquals("[JA]", LanguageBadge.badge("jpn"))
        assertEquals("[ZH]", LanguageBadge.badge("chinese"))
        assertEquals("[KO]", LanguageBadge.badge("ko"))
        assertEquals("[ES]", LanguageBadge.badge("es"))
        assertEquals("", LanguageBadge.badge(""))
        assertEquals("", LanguageBadge.badge("알수없음"))
        assertEquals("영어", LanguageBadge.koreanName("en"))
        assertEquals("일본어", LanguageBadge.koreanName("ja"))
        assertEquals("[EN] 영어", LanguageBadge.label("en"))
    }

    @Test
    fun `글자_크기별_한_줄_글자수는_소_18_중_14_대_12자다`() {
        // (480 - 32) / 24 = 18, / 30 = 14, / 36 = 12
        assertEquals(18, SubtitleDisplayPolicy.maxCharsPerLine(SubtitleFontSize.SMALL))
        assertEquals(14, SubtitleDisplayPolicy.maxCharsPerLine(SubtitleFontSize.MEDIUM))
        assertEquals(12, SubtitleDisplayPolicy.maxCharsPerLine(SubtitleFontSize.LARGE))
    }

    @Test
    fun `자막_유지_시간은_3_5_8초만_허용하고_다른_값은_5초로_다듬는다`() {
        assertEquals(listOf(3000L, 5000L, 8000L), SubtitleDisplayPolicy.DURATION_OPTIONS_MS)
        assertEquals(5000L, SubtitleDisplayPolicy.DEFAULT_DURATION_MS)
        assertEquals(8000L, SubtitleDisplayPolicy.normalizeDuration(8000L))
        assertEquals(5000L, SubtitleDisplayPolicy.normalizeDuration(4000L))
        assertEquals("3초", SubtitleDisplayPolicy.durationLabel(3000L))
        assertEquals("8초", SubtitleDisplayPolicy.durationLabel(8000L))
        assertTrue(SubtitleDisplayPolicy.isValidDuration(3000))
        assertFalse(SubtitleDisplayPolicy.isValidDuration(7000))
    }

    @Test
    fun `줄_수는_1_2만_허용하고_기본_옵션은_중간_2줄_5초_원문_뱃지_표시_2초_청크다`() {
        assertEquals(listOf(1, 2), SubtitleDisplayPolicy.LINE_OPTIONS)
        assertEquals(2, SubtitleDisplayPolicy.normalizeLines(5))
        assertEquals(1, SubtitleDisplayPolicy.normalizeLines(1))
        val o = SubtitleOptions().normalized()
        assertEquals(SubtitleFontSize.MEDIUM, o.fontSize)
        assertEquals(2, o.maxLines)
        assertEquals(5000L, o.durationMs)
        assertTrue(o.showOriginal)
        assertTrue(o.showBadge)
        assertEquals(2000, o.chunkIntervalMs)
        // 허용 밖 값은 다듬는다
        val odd = SubtitleOptions(maxLines = 7, durationMs = 1234L, chunkIntervalMs = 777).normalized()
        assertEquals(2, odd.maxLines)
        assertEquals(5000L, odd.durationMs)
        assertEquals(2000, odd.chunkIntervalMs)
    }

    @Test
    fun `메인_요약_1줄과_지연_안내는_청크_간격에_따라_바뀐다`() {
        assertEquals("감지: 자동 · 안경 상단 자막 · 지연 약 1.5~3초", SubtitleDisplayPolicy.summaryLine(SubtitleOptions()))
        assertTrue(SubtitleDisplayPolicy.summaryLine(SubtitleOptions(chunkIntervalMs = 1500)).contains("약 1~2초"))
        assertTrue(SubtitleDisplayPolicy.summaryLine(SubtitleOptions(chunkIntervalMs = 3000)).contains("약 2.5~4초"))
    }

    @Test
    fun `자막_항목은_유지_시간이_지나면_만료된다`() {
        val item = SubtitleItem(
            id = "s1", korean = "안녕하세요\n반갑습니다", lines = listOf("안녕하세요", "반갑습니다"),
            original = "Hello", langCode = "EN", badge = "[EN]", createdAtMs = 1000L, durationMs = 5000L
        )
        assertFalse(item.isExpired(1000L))
        assertFalse(item.isExpired(5999L))
        assertTrue(item.isExpired(6000L))
        assertEquals(6000L, item.expiresAtMs)
        assertEquals("안녕하세요 반갑습니다", item.oneLine)
        assertEquals("EN", item.normalizedLang)
    }

    @Test
    fun `HUD_상단_영역은_화면_높이의_30퍼센트다`() {
        assertEquals(192f, SubtitleDisplayPolicy.topRegionBottom(640), 0.01f)
        assertEquals(480, SubtitleDisplayPolicy.HUD_WIDTH)
        assertEquals(640, SubtitleDisplayPolicy.HUD_HEIGHT)
    }
}
