package com.balni.yttranslate.shared

import com.balni.yttranslate.shared.caption.SubtitleDisplayPolicy
import com.balni.yttranslate.shared.caption.SubtitleFontSize
import com.balni.yttranslate.shared.hud.HudFrame
import com.balni.yttranslate.shared.hud.HudLayoutEngine
import com.balni.yttranslate.shared.hud.HudOverlapChecker
import com.balni.yttranslate.shared.hud.HudShade
import com.balni.yttranslate.shared.protocol.SubtitleMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 로키드 안경 480×640 HUD — **화면 위쪽 30% 안에만** #00FF66 단색 녹색 자막.
 * 모든 조합(글자 크기 소/중/대 × 1/2줄 × 원문 on/off × 뱃지 on/off)에서
 * 겹침 0건 · 상단 영역 침범 0건 · 중앙·하단 비움을 검사한다.
 */
class HudLayoutEngineTest {

    private fun subtitle(
        fontSize: String = "medium",
        maxLines: Int = 2,
        showOriginal: Boolean = true,
        showBadge: Boolean = true,
        korean: String = "오늘은 정말 날씨가 좋네요\n여러분 안녕하세요",
        original: String = "Today is really nice weather, hello everyone",
        badge: String = "[EN]"
    ) = SubtitleMessage(
        id = "sub-1", korean = korean, original = original, langCode = "EN", badge = badge,
        fontSize = fontSize, maxLines = maxLines, durationMs = 5000L,
        showOriginal = showOriginal, showBadge = showBadge, sentAtMillis = 1000L
    )

    @Test
    fun `상단_자막은_위쪽_30퍼센트_안에만_있고_중앙과_하단은_비어_있다`() {
        val frame = HudLayoutEngine.build(subtitle(), width = 480, height = 640)
        assertEquals(192f, frame.topRegionBottom, 0.01f)
        assertTrue(frame.topOnly)
        assertEquals(0xFF000000.toInt(), frame.background)
        assertTrue("텍스트가 있어야 한다", frame.texts.isNotEmpty())

        for (t in frame.texts) {
            assertTrue("'${t.text}' 아래끝 ${t.bottom} 는 상단 영역 192 안이어야 한다", t.bottom <= 192f)
            assertTrue("'${t.text}' 위끝 ${t.top} 은 0 이상", t.top >= 0f)
        }
        // 중앙·하단(192 ~ 640)에는 글자·박스·구분선이 없다
        assertTrue(frame.boxes.isEmpty())
        for (r in frame.rules) assertTrue(r.y1 <= 192f && r.y2 <= 192f)
        // 상단 영역 아래가 완전히 비어 있다 = y > 192 인 텍스트 0건
        assertTrue(frame.texts.none { it.top > 192f })
    }

    @Test
    fun `모든_표시_조합에서_겹침_0건이고_상단_영역을_벗어나지_않는다`() {
        var count = 0
        for (size in SubtitleFontSize.values()) {
            for (lines in listOf(1, 2)) {
                for (orig in listOf(true, false)) {
                    for (badgeOn in listOf(true, false)) {
                        val msg = subtitle(
                            fontSize = size.key, maxLines = lines, showOriginal = orig, showBadge = badgeOn,
                            korean = if (lines == 1) "오늘은 정말 날씨가 좋네요 여러분" else "오늘은 정말 날씨가 좋네요\n여러분 안녕하세요"
                        )
                        val frame = HudLayoutEngine.build(msg, 480, 640)
                        val findings = HudOverlapChecker.check(frame)
                        assertTrue("조합(${size.key}, $lines 줄, 원문 $orig, 뱃지 $badgeOn) 문제: $findings", findings.isEmpty())
                        count++
                    }
                }
            }
        }
        assertEquals(24, count)
    }

    @Test
    fun `한국어는_밝은_00FF66_뱃지와_원문은_다른_녹색_단계다`() {
        val frame = HudLayoutEngine.build(subtitle(), 480, 640)
        val korean = frame.texts.filter { it.shade == HudShade.BRIGHT }
        assertEquals(2, korean.size)
        assertEquals(0xFF00FF66.toInt(), HudShade.BRIGHT.argb)
        assertEquals(0xFF00CC52.toInt(), HudShade.NORMAL.argb)
        assertEquals(0xFF007A33.toInt(), HudShade.DIM.argb)
        // 뱃지 [EN] 은 NORMAL, 원문은 NORMAL
        assertTrue(frame.texts.any { it.text == "[EN]" && it.shade == HudShade.NORMAL })
        assertTrue(frame.texts.any { it.text.startsWith("Today") && it.shade == HudShade.NORMAL })
        // 사용하는 색은 #00FF66 계열 3단계뿐
        assertTrue(frame.texts.all { it.shade in HudShade.values() })
        assertTrue(korean.all { it.bold && it.text.isNotBlank() })
    }

    @Test
    fun `뱃지와_원문은_옵션으로_끄고_켤_수_있다`() {
        val off = HudLayoutEngine.build(subtitle(showBadge = false, showOriginal = false), 480, 640)
        assertFalse(off.texts.any { it.text == "[EN]" })
        assertFalse(off.texts.any { it.text.startsWith("Today") })
        assertEquals(2, off.texts.size) // 한국어 2줄만
        // 뱃지가 없으면 한국어 자막이 더 위에서 시작한다
        val on = HudLayoutEngine.build(subtitle(), 480, 640)
        val koreanOn = on.texts.first { it.shade == HudShade.BRIGHT }
        val koreanOff = off.texts.first { it.shade == HudShade.BRIGHT }
        assertTrue(koreanOff.baseline < koreanOn.baseline)
    }

    @Test
    fun `글자_크기는_소_중_대로_커지고_1줄_설정은_한_줄만_그린다`() {
        val small = HudLayoutEngine.build(subtitle(fontSize = "small", maxLines = 2), 480, 640)
        val medium = HudLayoutEngine.build(subtitle(fontSize = "medium", maxLines = 2), 480, 640)
        val large = HudLayoutEngine.build(subtitle(fontSize = "large", maxLines = 2), 480, 640)
        fun koreanSize(f: HudFrame) = f.texts.first { it.shade == HudShade.BRIGHT }.sizePx
        assertEquals(24f, koreanSize(small), 0.01f)
        assertEquals(30f, koreanSize(medium), 0.01f)
        assertEquals(36f, koreanSize(large), 0.01f)
        assertTrue(koreanSize(small) < koreanSize(medium) && koreanSize(medium) < koreanSize(large))

        for (f in listOf(small, medium, large)) {
            assertEquals(2, f.texts.count { it.shade == HudShade.BRIGHT })
            assertTrue(HudOverlapChecker.check(f).isEmpty())
            assertTrue(f.texts.all { it.bottom <= 192f })
        }

        val oneLine = HudLayoutEngine.build(subtitle(maxLines = 1), 480, 640)
        assertEquals(1, oneLine.texts.count { it.shade == HudShade.BRIGHT })
        assertTrue(HudOverlapChecker.check(oneLine).isEmpty())
    }

    @Test
    fun `폭을_넘는_긴_줄은_말줄임으로_줄이고_겹치지_않는다`() {
        val long = "가나다라마바사아자차카타파하가나다라마바사아자차카타파하가나다라마바사아자차카타파하"
        val frame = HudLayoutEngine.build(
            subtitle(fontSize = "large", maxLines = 2, korean = "$long\n$long", original = long, showOriginal = true),
            480, 640
        )
        assertTrue(HudOverlapChecker.check(frame).isEmpty())
        val koreanLines = frame.texts.filter { it.shade == HudShade.BRIGHT }
        assertEquals(2, koreanLines.size)
        for (t in frame.texts) {
            assertTrue("'${t.text.take(20)}…' 폭 ${t.estimatedWidth} <= ${t.maxWidth}", t.estimatedWidth <= t.maxWidth + 2f)
            assertTrue(t.bottom <= 192f)
        }
        assertTrue(koreanLines.all { it.text.endsWith("…") })
        assertTrue(frame.texts.first { it.shade == HudShade.NORMAL && it.text.length > 5 }.text.endsWith("…"))
    }

    @Test
    fun `최대_크기_2줄_원문까지_켜도_상단_영역_192px_안에_들어간다`() {
        val frame = HudLayoutEngine.build(subtitle(fontSize = "large", maxLines = 2, showOriginal = true), 480, 640)
        val lowest = frame.texts.maxOf { it.bottom }
        assertTrue("가장 아래 글자 끝 $lowest < 192", lowest < 192f)
        assertTrue(lowest < 160f) // 여유 있게
    }

    @Test
    fun `자막이_없으면_대기_화면을_위쪽_영역에_만_보여준다`() {
        val connected = HudLayoutEngine.build(null, 480, 640, connected = true)
        assertTrue(connected.lines().contains("자막 대기 중"))
        assertTrue(HudOverlapChecker.check(connected).isEmpty())
        assertTrue(connected.texts.all { it.bottom <= 192f })

        val disconnected = HudLayoutEngine.build(null, 480, 640, connected = false)
        assertTrue(disconnected.lines().contains("폰 연결 대기 중"))
        assertTrue(disconnected.lines().any { it.contains("폰에서") })
        assertTrue(HudOverlapChecker.check(disconnected).isEmpty())

        val notice = HudLayoutEngine.build(null, 480, 640, notice = "⚠ 캡처 차단 — DRM 영상은 자막을 읽을 수 없어요", connected = true)
        assertTrue(notice.lines().isNotEmpty())
        assertTrue(notice.lines()[0].contains("캡처 차단"))
        assertTrue(HudOverlapChecker.check(notice).isEmpty())
    }

    @Test
    fun `자막이_있을_때는_안내_문구가_덮지_않는다`() {
        val frame = HudLayoutEngine.build(subtitle(), 480, 640, notice = "안경 앱 업데이트 중 50%")
        assertFalse(frame.lines().any { it.contains("업데이트 중") })
    }

    @Test
    fun `480이_아닌_폭에서도_상단_30퍼센트_비율이_유지된다`() {
        val frame = HudLayoutEngine.build(subtitle(), width = 600, height = 800)
        assertEquals(240f, frame.topRegionBottom, 0.01f) // 800 * 0.30
        assertTrue(HudOverlapChecker.check(frame).isEmpty())
        assertTrue(frame.texts.all { it.bottom <= 240f })
    }

    @Test
    fun `글자_폭_근사는_한글_1em_영문_0점6em_공백_0점33em이다`() {
        assertEquals(60f, HudLayoutEngine.estimateWidth("한글", 30f), 0.01f)
        assertEquals(19.8f, HudLayoutEngine.estimateWidth("A", 30f), 0.01f) // 대문자 0.66
        assertEquals(0.33f * 30f, HudLayoutEngine.estimateWidth(" ", 30f), 0.001f)
        val fitted = HudLayoutEngine.fitTextToWidth("가나다라마바사아자차카타파하", 100f, 30f)
        assertTrue(fitted.endsWith("…"))
        assertTrue(HudLayoutEngine.estimateWidth(fitted, 30f) <= 100f)
        // 상단 영역 비율 상수는 정책과 같다
        assertEquals(SubtitleDisplayPolicy.TOP_REGION_RATIO, 0.30f)
    }
}
