package com.balni.yttranslate.shared

import com.balni.yttranslate.shared.caption.SubtitleItem
import com.balni.yttranslate.shared.protocol.ApkResult
import com.balni.yttranslate.shared.protocol.ApkStartInfo
import com.balni.yttranslate.shared.protocol.GlassesVersion
import com.balni.yttranslate.shared.protocol.Protocol
import com.balni.yttranslate.shared.protocol.SubtitleMessage
import com.balni.yttranslate.shared.protocol.TranslateStatus
import com.balni.yttranslate.shared.protocol.YtTranslateCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 폰 ↔ 안경 블루투스 SPP JSON 한 줄 프로토콜 — 자막·상태·지우기·버전·펌업 조각 */
class YtTranslateProtocolTest {

    private fun sampleMessage() = SubtitleMessage(
        id = "sub-7-1000",
        korean = "안녕하세요 여러분\n오늘 영상 시작합니다",
        original = "Hello everyone, welcome back",
        langCode = "EN",
        badge = "[EN]",
        fontSize = "large",
        maxLines = 2,
        durationMs = 8000L,
        showOriginal = true,
        showBadge = true,
        sentAtMillis = 1700000000000L
    )

    @Test
    fun `자막_메시지는_한_줄_JSON으로_왕복한다`() {
        val msg = sampleMessage()
        val json = YtTranslateCodec.encodeSubtitle(msg)
        assertFalse("한 줄이어야 한다", json.contains('\n'))
        assertEquals(Protocol.MessageType.SUBTITLE, YtTranslateCodec.typeOf(json))

        val decoded = YtTranslateCodec.decodeSubtitle(json)
        assertNotNull(decoded)
        assertEquals(msg.id, decoded!!.id)
        assertEquals(msg.korean, decoded.korean)
        assertEquals(msg.original, decoded.original)
        assertEquals("EN", decoded.langCode)
        assertEquals("[EN]", decoded.badge)
        assertEquals("large", decoded.fontSize)
        assertEquals(2, decoded.maxLines)
        assertEquals(8000L, decoded.durationMs)
        assertTrue(decoded.showOriginal)
        assertTrue(decoded.showBadge)
        assertEquals(msg.sentAtMillis, decoded.sentAtMillis)
    }

    @Test
    fun `따옴표와_줄바꿈이_든_자막도_깨지지_않는다`() {
        val msg = sampleMessage().copy(korean = "\"정말 대단해요\"\n그렇죠?", original = "It's \"great\"\nright?")
        val json = YtTranslateCodec.encodeSubtitle(msg)
        assertFalse(json.contains('\n'))
        val decoded = YtTranslateCodec.decodeSubtitle(json)!!
        assertEquals(msg.korean, decoded.korean)
        assertEquals(msg.original, decoded.original)
    }

    @Test
    fun `자막_항목에서_안경_메시지를_만든다`() {
        val item = SubtitleItem(
            id = "sub-1-500", korean = "안녕하세요", lines = listOf("안녕하세요"), original = "Hello",
            langCode = "EN", badge = "[EN]", createdAtMs = 500L, durationMs = 3000L, engineId = "gemini"
        )
        val msg = SubtitleMessage.from(item, "small", 1, 3000L, showOriginal = false, showBadge = true, sentAt = 999L)
        assertEquals("안녕하세요", msg.korean)
        assertEquals("small", msg.fontSize)
        assertEquals(1, msg.maxLines)
        assertEquals(3000L, msg.durationMs)
        assertFalse(msg.showOriginal)
        assertTrue(msg.showBadge)
        assertEquals(999L, msg.sentAtMillis)
    }

    @Test
    fun `잘못된_자막_메시지는_무시한다`() {
        assertNull(YtTranslateCodec.decodeSubtitle("{}"))
        assertNull(YtTranslateCodec.decodeSubtitle("not json"))
        assertNull(YtTranslateCodec.decodeSubtitle("""{"t":"subtitle","ko":""}"""))
        assertNull(YtTranslateCodec.decodeSubtitle(YtTranslateCodec.encodeStatus(TranslateStatus("x"))))
        assertEquals("", YtTranslateCodec.typeOf("garbage"))
    }

    @Test
    fun `기본값_보정_글자크기와_줄수와_유지시간이_이상하면_기본으로`() {
        val json = """{"t":"subtitle","id":"x","ko":"안녕","fs":"","lines":9,"dur":-5,"origOn":true,"badgeOn":false}"""
        val d = YtTranslateCodec.decodeSubtitle(json)!!
        assertEquals("medium", d.fontSize)
        assertEquals(2, d.maxLines)
        assertEquals(5000L, d.durationMs)
        assertTrue(d.showOriginal)
        assertFalse(d.showBadge)
    }

    @Test
    fun `상태_지우기_인사_다음_버전_메시지`() {
        val statusJson = YtTranslateCodec.encodeStatus(TranslateStatus("⚠ 캡처 차단 — DRM 영상은 자막을 읽을 수 없어요", 0, "capture_blocked"))
        assertEquals(Protocol.MessageType.STATUS, YtTranslateCodec.typeOf(statusJson))
        val st = YtTranslateCodec.decodeStatus(statusJson)!!
        assertTrue(st.text.contains("캡처 차단"))
        assertEquals("capture_blocked", st.message)

        assertEquals(Protocol.MessageType.CLEAR, YtTranslateCodec.typeOf(YtTranslateCodec.encodeClear()))
        assertEquals(Protocol.MessageType.HELLO, YtTranslateCodec.typeOf(YtTranslateCodec.encodeHello()))
        assertEquals(Protocol.MessageType.NEXT, YtTranslateCodec.typeOf(YtTranslateCodec.encodeNext()))
        assertEquals(Protocol.MessageType.ACK, YtTranslateCodec.typeOf(YtTranslateCodec.encodeAck("a1")))
    }

    @Test
    fun `안경_버전_보고와_펌업_조각_메시지가_왕복한다`() {
        val ver = YtTranslateCodec.decodeVersionInfo(YtTranslateCodec.encodeVersionInfo(GlassesVersion(1, "1.0")))!!
        assertEquals(1, ver.versionCode)
        assertEquals("1.0", ver.versionName)

        val start = ApkStartInfo(totalSize = 9_000_000L, totalChunks = 2930, sha256 = "a".repeat(64), versionCode = 1, versionName = "1.0")
        val startJson = YtTranslateCodec.encodeApkStart(start)
        assertEquals(Protocol.MessageType.APK_START, YtTranslateCodec.typeOf(startJson))
        val dStart = YtTranslateCodec.decodeApkStart(startJson)!!
        assertEquals(9_000_000L, dStart.totalSize)
        assertEquals(2930, dStart.totalChunks)
        assertEquals("a".repeat(64), dStart.sha256)
        assertEquals(ApkStartInfo.TARGET_GLASSES, dStart.target)

        val chunkJson = YtTranslateCodec.encodeApkChunk(17, "QUJD")
        assertEquals(Protocol.MessageType.APK_CHUNK, YtTranslateCodec.typeOf(chunkJson))
        val chunk = YtTranslateCodec.decodeApkChunk(chunkJson)!!
        assertEquals(17, chunk.index)
        assertEquals("QUJD", chunk.data)
        assertEquals(Protocol.MessageType.APK_END, YtTranslateCodec.typeOf(YtTranslateCodec.encodeApkEnd()))

        val res = YtTranslateCodec.decodeApkResult(YtTranslateCodec.encodeApkResult(ApkResult(true, "안경 앱 준비 완료")))!!
        assertTrue(res.ok)
        assertEquals("안경 앱 준비 완료", res.message)
    }
}
