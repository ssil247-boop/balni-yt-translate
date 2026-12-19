package com.balni.yttranslate.glasses

import com.balni.yttranslate.shared.hud.HudLayoutEngine
import com.balni.yttranslate.shared.hud.HudOverlapChecker
import com.balni.yttranslate.shared.hud.HudShade
import com.balni.yttranslate.shared.protocol.Protocol
import com.balni.yttranslate.shared.protocol.SubtitleMessage
import com.balni.yttranslate.shared.protocol.YtTranslateCodec
import com.balni.yttranslate.shared.update.ReleaseInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 안경 모듈 상태 전이와 480×640 상단 자막 렌더 — 폰이 보낸 패킷을 안경 화면까지 그대로 따라간다. */
class GlassesHudTest {

    private fun phonePacket(fontSize: String = "medium", maxLines: Int = 2, durationMs: Long = 5000L) = SubtitleMessage(
        id = "sub-9-2000",
        korean = "오늘 영상에서 정말 중요한 걸\n알려드릴게요",
        original = "I've got something really important to show you today",
        langCode = "EN", badge = "[EN]", fontSize = fontSize, maxLines = maxLines,
        durationMs = durationMs, showOriginal = true, showBadge = true, sentAtMillis = 2000L
    )

    @Test
    fun `폰이_보낸_subtitle_패킷을_안경_상태로_옮기고_위쪽_영역에만_그린다`() {
        val json = YtTranslateCodec.encodeSubtitle(phonePacket())
        assertEquals(Protocol.MessageType.SUBTITLE, YtTranslateCodec.typeOf(json))
        assertFalse(json.contains('\n'))

        val decoded = YtTranslateCodec.decodeSubtitle(json)!!
        val state = HudState(btConnected = true).withSubtitle(decoded)
        assertEquals("오늘 영상에서 정말 중요한 걸\n알려드릴게요", state.subtitle?.korean)
        assertTrue(state.hasSubtitle)
        assertEquals(5000L, state.subtitleDurationMs)
        assertEquals("", state.noticeForHud())

        val frame = HudLayoutEngine.build(
            subtitle = state.subtitle, width = 480, height = 640,
            notice = state.noticeForHud(), connected = state.btConnected
        )
        assertEquals(emptyList<Any>(), HudOverlapChecker.check(frame).toList())
        assertTrue(frame.texts.all { it.bottom <= 192f })
        val lines = frame.lines().joinToString(" | ")
        assertTrue(lines.contains("[EN]"))
        assertTrue(lines.contains("오늘 영상에서 정말 중요한 걸"))
        assertTrue(lines.contains("I've got something"))
        // 한국어 자막은 #00FF66 밝은 녹색
        assertTrue(frame.texts.any { it.shade == HudShade.BRIGHT && it.text.startsWith("오늘") })
    }

    @Test
    fun `유지_시간이_지나_clear되면_대기_화면으로_돌아간다`() {
        val state = HudState(btConnected = true).withSubtitle(YtTranslateCodec.decodeSubtitle(YtTranslateCodec.encodeSubtitle(phonePacket()))!!)
        val cleared = state.cleared()
        assertNull(cleared.subtitle)
        assertFalse(cleared.hasSubtitle)
        assertEquals(0L, cleared.subtitleDurationMs)
        val frame = HudLayoutEngine.build(cleared.subtitle, 480, 640, cleared.noticeForHud(), cleared.btConnected)
        assertTrue(frame.lines().contains("자막 대기 중"))
        assertTrue(HudOverlapChecker.check(frame).isEmpty())
        // 안경 연결 정보는 clear 로 지워지지 않는다
        assertTrue(cleared.btConnected)
    }

    @Test
    fun `캡처_차단_상태_메시지는_자막이_없을_때만_상단에_보인다`() {
        val status = YtTranslateCodec.decodeStatus(
            YtTranslateCodec.encodeStatus(com.balni.yttranslate.shared.protocol.TranslateStatus("⚠ 캡처 차단 — DRM 영상은 자막을 읽을 수 없어요"))
        )!!
        val state = HudState(btConnected = true).withStatus(status.text)
        assertEquals(status.text, state.noticeForHud())
        val frame = HudLayoutEngine.build(state.subtitle, 480, 640, state.noticeForHud(), state.btConnected)
        assertTrue(frame.lines()[0].contains("캡처 차단"))
        assertTrue(HudOverlapChecker.check(frame).isEmpty())

        // 자막이 오면 상태 문구는 숨고 자막을 보여 준다
        val withSub = state.withSubtitle(phonePacket())
        assertEquals("", withSub.noticeForHud())
        assertEquals("", withSub.statusText)
    }

    @Test
    fun `연결이_끊기면_폰_연결_대기_화면이고_펌업_진행률은_안내로_보인다`() {
        val state = HudState(btConnected = false)
        val frame = HudLayoutEngine.build(state.subtitle, 480, 640, state.noticeForHud(), state.btConnected)
        assertTrue(frame.lines().contains("폰 연결 대기 중"))
        assertTrue(HudOverlapChecker.check(frame).isEmpty())

        val notice = state.withNotice("안경 앱 업데이트 중 50%")
        assertEquals("안경 앱 업데이트 중 50%", notice.noticeForHud())
        val noticeFrame = HudLayoutEngine.build(notice.subtitle, 480, 640, notice.noticeForHud(), notice.btConnected)
        assertTrue(noticeFrame.lines()[0].contains("업데이트 중 50%"))
        assertTrue(HudOverlapChecker.check(noticeFrame).isEmpty())
    }

    @Test
    fun `글자_크기_대와_1줄_설정이_안경_화면에_그대로_반영된다`() {
        val small = YtTranslateCodec.decodeSubtitle(YtTranslateCodec.encodeSubtitle(phonePacket(fontSize = "small", maxLines = 2, durationMs = 8000L)))!!
        val large = YtTranslateCodec.decodeSubtitle(YtTranslateCodec.encodeSubtitle(phonePacket(fontSize = "large", maxLines = 1, durationMs = 3000L)))!!
        assertEquals(8000L, HudState().withSubtitle(small).subtitleDurationMs)
        assertEquals(3000L, HudState().withSubtitle(large).subtitleDurationMs)

        val fSmall = HudLayoutEngine.build(small, 480, 640)
        val fLarge = HudLayoutEngine.build(large, 480, 640)
        assertEquals(24f, fSmall.texts.first { it.shade == HudShade.BRIGHT }.sizePx, 0.01f)
        assertEquals(36f, fLarge.texts.first { it.shade == HudShade.BRIGHT }.sizePx, 0.01f)
        assertEquals(1, fLarge.texts.count { it.shade == HudShade.BRIGHT })
        assertTrue(HudOverlapChecker.check(fLarge).isEmpty())
        for (f in listOf(fSmall, fLarge)) assertTrue(f.texts.all { it.bottom <= 192f })
    }

    @Test
    fun `안경_앱_버전과_펌업_자산_이름은_v1_1`() {
        assertEquals("1.1", BuildConfig.VERSION_NAME)
        assertEquals(2, BuildConfig.VERSION_CODE)
        assertEquals("BalniYtTranslate-Glasses-v1.1.apk", ReleaseInfo.GLASSES_ASSET_V1_1)
        assertEquals("BalniYtTranslate-Glasses-v1.0.apk", ReleaseInfo.GLASSES_ASSET_V1_0)
        assertNotNull(YtTranslateCodec.decodeVersionInfo(YtTranslateCodec.encodeVersionInfo(com.balni.yttranslate.shared.protocol.GlassesVersion(2, "1.1"))))
    }
}
