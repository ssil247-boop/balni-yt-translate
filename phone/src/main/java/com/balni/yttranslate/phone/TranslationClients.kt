package com.balni.yttranslate.phone

import com.balni.yttranslate.shared.audio.AudioSpec
import com.balni.yttranslate.shared.audio.PcmChunk
import com.balni.yttranslate.shared.caption.SubtitleDisplayPolicy
import com.balni.yttranslate.shared.caption.SubtitleOptions
import com.balni.yttranslate.shared.caption.SubtitleTranslator
import com.balni.yttranslate.shared.engine.EngineEndpoints
import com.balni.yttranslate.shared.engine.EngineErrorKind
import com.balni.yttranslate.shared.engine.EngineErrorPolicy
import com.balni.yttranslate.shared.engine.EngineException
import com.balni.yttranslate.shared.engine.EngineProtocol
import com.balni.yttranslate.shared.engine.SttResult
import com.balni.yttranslate.shared.engine.TranslationEngine
import com.balni.yttranslate.shared.engine.TranslationOutput
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

/**
 * 사용자 본인 API 키로 번역 엔진을 호출하는 클라이언트.
 *
 *  · Gemini: 오디오(WAV) 한 번에 → 언어 자동 감지 + 한국어 자막 JSON.
 *  · OpenAI / Groq: Whisper 받아쓰기(multipart) → 받아쓴 글을 채팅 번역 → 같은 JSON.
 *  · 키는 요청 헤더에만 들어가고 로그·화면·예외 메시지에 남기지 않는다.
 *  · HTTP 오류·네트워크 오류는 [EngineException] 으로 바꿔 사용자 안내 문구를 담는다.
 */
class RemoteTranslator(
    private val engine: TranslationEngine,
    private val apiKey: String,
    private val options: SubtitleOptions
) : SubtitleTranslator {

    override fun translate(chunk: PcmChunk): TranslationOutput? {
        if (apiKey.isBlank()) throw EngineErrorPolicy.forMissingKey(engine)
        val pcm = chunk.toLittleEndian()
        val started = System.currentTimeMillis()
        val output = try {
            when (engine) {
                TranslationEngine.GEMINI -> translateGemini(pcm)
                TranslationEngine.OPENAI -> translateSttThenChat(
                    pcm, EngineEndpoints.OPENAI_STT_URL, EngineEndpoints.OPENAI_STT_MODEL,
                    EngineEndpoints.OPENAI_CHAT_URL, EngineEndpoints.OPENAI_CHAT_MODEL
                )
                TranslationEngine.GROQ -> translateSttThenChat(
                    pcm, EngineEndpoints.GROQ_STT_URL, EngineEndpoints.GROQ_STT_MODEL,
                    EngineEndpoints.GROQ_CHAT_URL, EngineEndpoints.GROQ_CHAT_MODEL
                )
            }
        } catch (e: EngineException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw EngineException(EngineErrorKind.NETWORK, message = "번역 응답이 늦어 시간 초과 — 잠시 후 다시 시도합니다")
        } catch (e: IOException) {
            throw EngineErrorPolicy.forNetwork(e.message)
        } catch (e: Exception) {
            throw EngineErrorPolicy.forUnknown(engine, e.message)
        }
        return output?.copy(engine = engine, elapsedMs = System.currentTimeMillis() - started)
    }

    // ── Gemini ────────────────────────────────────────────────────────

    private fun translateGemini(pcm: ByteArray): TranslationOutput? {
        val maxChars = SubtitleDisplayPolicy.maxCharsPerLine(options.fontSize)
        val body = EngineProtocol.geminiBody(EngineProtocol.wavBase64(pcm, AudioSpec.SAMPLE_RATE), options.maxLines, maxChars)
        val response = postJson(
            EngineEndpoints.geminiUrl(),
            body,
            mapOf("x-goog-api-key" to apiKey)
        )
        val text = EngineProtocol.parseGeminiText(response) ?: throw EngineErrorPolicy.forEmptyResponse(engine)
        return EngineProtocol.parseTranslationLoose(text) ?: throw EngineErrorPolicy.forEmptyResponse(engine)
    }

    // ── Whisper STT → 채팅 번역 ───────────────────────────────────────

    private fun translateSttThenChat(pcm: ByteArray, sttUrl: String, sttModel: String, chatUrl: String, chatModel: String): TranslationOutput? {
        val stt = transcribe(pcm, sttUrl, sttModel) ?: return TranslationOutput(langCode = "", korean = "")
        if (stt.isEmpty) return TranslationOutput(langCode = "", korean = "")
        val maxChars = SubtitleDisplayPolicy.maxCharsPerLine(options.fontSize)
        val body = EngineProtocol.chatBody(chatModel, stt.text, options.maxLines, maxChars)
        val response = postJson(chatUrl, body, mapOf("Authorization" to "Bearer $apiKey"))
        val text = EngineProtocol.parseChatText(response) ?: throw EngineErrorPolicy.forEmptyResponse(engine)
        val parsed = EngineProtocol.parseTranslationJson(text, fallbackLang = stt.language)
            ?: EngineProtocol.parseTranslationLoose(text, stt.language)
            ?: throw EngineErrorPolicy.forEmptyResponse(engine)
        return parsed.copy(original = parsed.original.ifBlank { stt.text.take(EngineProtocol.MAX_ORIGINAL_CHARS) })
    }

    private fun transcribe(pcm: ByteArray, url: String, model: String): SttResult? {
        val boundary = "----BalniYtTranslate" + System.nanoTime()
        val wav = EngineProtocol.wrapWav(pcm, AudioSpec.SAMPLE_RATE)
        val body = EngineProtocol.buildMultipart(
            boundary = boundary,
            fields = mapOf("model" to model, "response_format" to "verbose_json", "temperature" to "0"),
            fileField = "file",
            fileName = "chunk.wav",
            contentType = "audio/wav",
            fileBytes = wav
        )
        val response = postRaw(
            url,
            body,
            contentType = "multipart/form-data; boundary=$boundary",
            headers = mapOf("Authorization" to "Bearer $apiKey")
        )
        if (EngineProtocol.parseWhisperEmpty(response)) return null
        return EngineProtocol.parseWhisper(response) ?: throw EngineErrorPolicy.forEmptyResponse(engine)
    }

    // ── HTTP ──────────────────────────────────────────────────────────

    private fun postJson(url: String, body: String, headers: Map<String, String>): String =
        postRaw(url, body.toByteArray(Charsets.UTF_8), "application/json; charset=utf-8", headers)

    private fun postRaw(url: String, body: ByteArray, contentType: String, headers: Map<String, String>): String {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 45_000
                doOutput = true
                instanceFollowRedirects = false
                setRequestProperty("Content-Type", contentType)
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "BalniYtTranslate/${BuildConfig.VERSION_NAME}")
                for ((k, v) in headers) setRequestProperty(k, v)
                setFixedLengthStreamingMode(body.size)
            }
            connection.outputStream.use { out -> out.write(body) }
            val code = connection.responseCode
            if (code !in 200..299) {
                val err = try {
                    connection.errorStream?.use { input ->
                        val buf = ByteArray(2048)
                        val n = input.read(buf)
                        if (n > 0) String(buf, 0, n, Charsets.UTF_8) else ""
                    } ?: ""
                } catch (_: Exception) {
                    ""
                }
                throw EngineErrorPolicy.forHttp(code, engine, err)
            }
            return connection.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            try { connection?.disconnect() } catch (_: Exception) {}
        }
    }
}

/** 지금 설정으로 번역기 만들기 — 서비스가 청크마다 최신 설정을 반영한다. */
fun Prefs.newTranslator(): SubtitleTranslator {
    val eng = engine
    return RemoteTranslator(eng, apiKeyFor(eng), subtitleOptions())
}
