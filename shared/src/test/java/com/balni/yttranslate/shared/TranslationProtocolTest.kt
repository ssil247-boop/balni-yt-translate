package com.balni.yttranslate.shared

import com.balni.yttranslate.shared.engine.EngineEndpoints
import com.balni.yttranslate.shared.engine.EngineErrorKind
import com.balni.yttranslate.shared.engine.EngineErrorPolicy
import com.balni.yttranslate.shared.engine.EngineProtocol
import com.balni.yttranslate.shared.engine.TranslationEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/** 번역 엔진 요청·응답 해석 — Gemini 오디오 번역 / OpenAI·Groq Whisper+채팅 번역 / 오류 안내 / WAV·멀티파트 */
class TranslationProtocolTest {

    @Test
    fun `Gemini_본문에는_한국어_자막_프롬프트와_오디오_wav_base64가_들어간다`() {
        val pcm = ByteArray(320) { (it % 251).toByte() }
        val b64 = EngineProtocol.wavBase64(pcm, 16000)
        val body = EngineProtocol.geminiBody(b64, maxLines = 2, maxCharsPerLine = 14)
        assertTrue(body.contains("\"inline_data\""))
        assertTrue(body.contains("\"mime_type\":\"audio/wav\""))
        assertTrue(body.contains("한국어 자막"))
        assertTrue(body.contains("최대 2 줄"))
        assertTrue(body.contains("한 줄에 14 자"))
        assertTrue(body.contains("\"responseMimeType\":\"application/json\""))
        assertTrue(body.contains(b64))
        // base64 를 풀면 WAV 헤더로 시작한다
        val wav = Base64.getDecoder().decode(b64)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals(44 + pcm.size, wav.size)
        // 키는 본문에 들어가지 않는다(헤더로만 보낸다)
        val word = "API_KEY"
        assertFalse(body.contains(word))
    }

    @Test
    fun `WAV_헤더는_16kHz_모노_16bit_PCM_규격이다`() {
        val pcm = ByteArray(1000) { 1 }
        val wav = EngineProtocol.wrapWav(pcm, 16000)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(wav, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))
        fun le32(o: Int) = (wav[o].toInt() and 0xFF) or ((wav[o + 1].toInt() and 0xFF) shl 8) or
            ((wav[o + 2].toInt() and 0xFF) shl 16) or ((wav[o + 3].toInt() and 0xFF) shl 24)
        fun le16(o: Int) = (wav[o].toInt() and 0xFF) or ((wav[o + 1].toInt() and 0xFF) shl 8)
        assertEquals(1, le16(20)) // PCM
        assertEquals(1, le16(22)) // 모노
        assertEquals(16000, le32(24)) // 샘플레이트
        assertEquals(32000, le32(28)) // byteRate = 16000 * 1 * 2
        assertEquals(2, le16(32)) // blockAlign
        assertEquals(16, le16(34)) // bits
        assertEquals(1000, le32(40)) // data 크기
        assertEquals(36 + pcm.size, le32(4)) // RIFF 크기
    }

    @Test
    fun `Gemini_응답에서_JSON_자막을_꺼내_언어_원문_한국어로_나눈다`() {
        val body = """{"candidates":[{"content":{"parts":[{"text":"{\"lang\":\"EN\",\"orig\":\"Hello everyone\",\"ko\":\"안녕하세요 여러분\"}"}]},"finishReason":"STOP"}],"usageMetadata":{"promptTokenCount":120}}"""
        val text = EngineProtocol.parseGeminiText(body)
        assertEquals("""{"lang":"EN","orig":"Hello everyone","ko":"안녕하세요 여러분"}""", text)
        val out = EngineProtocol.parseTranslationJson(text!!)
        assertNotNull(out)
        assertEquals("EN", out!!.langCode)
        assertEquals("Hello everyone", out.original)
        assertEquals("안녕하세요 여러분", out.korean)
    }

    @Test
    fun `코드블록에_싸인_JSON도_꺼내고_앞뒤_설명은_버린다`() {
        val text = "여기 번역입니다.\n```json\n{\"lang\":\"JA\",\"orig\":\"こんにちは\",\"ko\":\"안녕하세요\"}\n```\n감사합니다."
        val json = EngineProtocol.extractJsonObject(text)
        assertEquals("""{"lang":"JA","orig":"こんにちは","ko":"안녕하세요"}""", json)
        val out = EngineProtocol.parseTranslationJson(text)!!
        assertEquals("JA", out.langCode)
        assertEquals("안녕하세요", out.korean)
    }

    @Test
    fun `JSON이_아닌_응답은_글_전체를_한국어_자막으로_본다`() {
        val out = EngineProtocol.parseTranslationLoose("\"안녕하세요, 오늘 영상 시작합니다\"")
        assertNotNull(out)
        assertEquals("안녕하세요, 오늘 영상 시작합니다", out!!.korean)
        assertEquals("", out.original)
    }

    @Test
    fun `Whisper_verbose_json에서_받아쓴_글과_언어를_읽고_빈_응답을_구분한다`() {
        val body = """{"task":"transcribe","language":"english","duration":2.0,"text":" Hello everyone and welcome back. "}"""
        val stt = EngineProtocol.parseWhisper(body)
        assertNotNull(stt)
        assertEquals("Hello everyone and welcome back.", stt!!.text)
        assertEquals("english", stt.language)
        assertEquals(2.0, stt.durationSec, 0.001)
        assertEquals("EN", EngineProtocol.normalizeLangCode(stt.language))

        val empty = """{"task":"transcribe","language":"english","duration":2.0,"text":"   "}"""
        assertTrue(EngineProtocol.parseWhisperEmpty(empty))
        assertNull(EngineProtocol.parseWhisper(empty))
        assertFalse(EngineProtocol.parseWhisperEmpty(body))
    }

    @Test
    fun `채팅_번역_본문과_응답_해석`() {
        val body = EngineProtocol.chatBody("gpt-4o-mini", "Hello everyone", maxLines = 2, maxCharsPerLine = 14)
        assertTrue(body.contains("\"model\":\"gpt-4o-mini\""))
        assertTrue(body.contains("Hello everyone"))
        assertTrue(body.contains("response_format"))
        assertTrue(body.contains("한국어 자막"))

        val resp = """{"choices":[{"index":0,"message":{"role":"assistant","content":"{\"lang\":\"JA\",\"ko\":\"오늘은 좋은 날씨네요\"}"}}]}"""
        val text = EngineProtocol.parseChatText(resp)
        assertEquals("""{"lang":"JA","ko":"오늘은 좋은 날씨네요"}""", text)
        val out = EngineProtocol.parseTranslationJson(text!!, fallbackLang = "japanese")!!
        assertEquals("JA", out.langCode)
        assertEquals("오늘은 좋은 날씨네요", out.korean)
        // lang 이 비었으면 Whisper 언어를 쓴다
        val noLang = EngineProtocol.parseTranslationJson("""{"lang":"","ko":"안녕"}""", fallbackLang = "english")!!
        assertEquals("EN", noLang.langCode)
    }

    @Test
    fun `항목이_비었으면_빈_번역으로_돌려준다`() {
        val out = EngineProtocol.parseTranslationJson("""{"lang":"EN","orig":"","ko":""}""")!!
        assertTrue(out.isEmpty)
    }

    @Test
    fun `Whisper_멀티파트_본문에는_모델_필드와_파일명_오디오가_들어간다`() {
        val wav = EngineProtocol.wrapWav(ByteArray(64) { 7 }, 16000)
        val body = EngineProtocol.buildMultipart(
            boundary = "BOUNDARY123",
            fields = mapOf("model" to "whisper-1", "response_format" to "verbose_json"),
            fileField = "file",
            fileName = "chunk.wav",
            contentType = "audio/wav",
            fileBytes = wav
        )
        val text = String(body, Charsets.ISO_8859_1)
        assertTrue(text.contains("--BOUNDARY123"))
        assertTrue(text.contains("name=\"model\"\r\n\r\nwhisper-1"))
        assertTrue(text.contains("name=\"file\"; filename=\"chunk.wav\""))
        assertTrue(text.contains("Content-Type: audio/wav"))
        assertTrue(text.endsWith("--BOUNDARY123--\r\n"))
        assertEquals(64, countOccurrences(text, "\u0007"))
    }

    private fun countOccurrences(s: String, sub: String): Int {
        var count = 0
        var idx = s.indexOf(sub)
        while (idx >= 0) {
            count++
            idx = s.indexOf(sub, idx + sub.length)
        }
        return count
    }

    @Test
    fun `엔진_주소와_모델은_공개_문서의_값이고_키는_없다`() {
        assertEquals("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent", EngineEndpoints.geminiUrl())
        assertEquals("https://api.openai.com/v1/audio/transcriptions", EngineEndpoints.OPENAI_STT_URL)
        assertEquals("https://api.openai.com/v1/chat/completions", EngineEndpoints.OPENAI_CHAT_URL)
        assertEquals("https://api.groq.com/openai/v1/audio/transcriptions", EngineEndpoints.GROQ_STT_URL)
        assertEquals("https://api.groq.com/openai/v1/chat/completions", EngineEndpoints.GROQ_CHAT_URL)
        assertEquals(TranslationEngine.GEMINI, TranslationEngine.DEFAULT)
        assertEquals(TranslationEngine.GEMINI, TranslationEngine.fromId("nope"))
        assertEquals(TranslationEngine.GROQ, TranslationEngine.fromId("GROQ"))
        assertEquals(3, TranslationEngine.ALL.size)
        // 무료 티어 안내: Gemini·Groq 는 무료 티어 있음, OpenAI 는 사용량 과금
        assertTrue(TranslationEngine.GEMINI.freeTierAvailable)
        assertTrue(TranslationEngine.GROQ.freeTierAvailable)
        assertFalse(TranslationEngine.OPENAI.freeTierAvailable)
        assertTrue(TranslationEngine.GEMINI.freeTierNote.contains("무료"))
        assertTrue(TranslationEngine.OPENAI.freeTierNote.contains("과금"))
    }

    @Test
    fun `HTTP_오류는_사용자_안내_문구로_바뀐다`() {
        val auth = EngineErrorPolicy.forHttp(401, TranslationEngine.GEMINI)
        assertEquals(EngineErrorKind.AUTH, auth.kind)
        assertTrue(auth.message.contains("API 키"))
        assertTrue(auth.message.contains("HTTP 401"))

        val quota = EngineErrorPolicy.forHttp(429, TranslationEngine.GROQ, "Quota exceeded")
        assertEquals(EngineErrorKind.RATE_LIMIT, quota.kind)
        assertTrue(quota.message.contains("무료 한도"))
        assertTrue(quota.message.contains("다른 엔진"))

        val limit = EngineErrorPolicy.forHttp(429, TranslationEngine.OPENAI)
        assertEquals(EngineErrorKind.RATE_LIMIT, limit.kind)
        assertTrue(limit.message.contains("요청 한도"))

        assertEquals(EngineErrorKind.PAYLOAD_TOO_LARGE, EngineErrorPolicy.forHttp(413, TranslationEngine.GEMINI).kind)
        assertTrue(EngineErrorPolicy.forHttp(413, TranslationEngine.GEMINI).message.contains("청크 간격"))

        assertEquals(EngineErrorKind.SERVER, EngineErrorPolicy.forHttp(503, TranslationEngine.OPENAI).kind)
        assertEquals(EngineErrorKind.BAD_REQUEST, EngineErrorPolicy.forHttp(400, TranslationEngine.GEMINI).kind)

        val noKey = EngineErrorPolicy.forMissingKey(TranslationEngine.GEMINI)
        assertEquals(EngineErrorKind.NO_KEY, noKey.kind)
        assertTrue(noKey.message.contains("API 입력"))

        val net = EngineErrorPolicy.forNetwork("timeout")
        assertEquals(EngineErrorKind.NETWORK, net.kind)
        assertTrue(net.message.contains("네트워크"))

        val empty = EngineErrorPolicy.forEmptyResponse(TranslationEngine.GEMINI)
        assertEquals(EngineErrorKind.EMPTY_RESPONSE, empty.kind)
    }
}
