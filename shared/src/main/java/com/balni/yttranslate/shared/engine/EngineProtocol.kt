package com.balni.yttranslate.shared.engine

import com.balni.yttranslate.shared.MiniJson
import com.balni.yttranslate.shared.asMap
import com.balni.yttranslate.shared.asList
import com.balni.yttranslate.shared.num
import com.balni.yttranslate.shared.str
import java.util.Base64

/**
 * 번역 엔진 요청 본문·응답 해석 — 순수 Kotlin(JVM)·안드로이드 밖에서 단위 테스트한다.
 *
 * · Gemini: 오디오(WAV base64) + 프롬프트 → JSON `{"lang":"EN","orig":"...","ko":"..."}`.
 * · OpenAI / Groq: Whisper 받아쓰기(multipart) → 받아쓴 글을 채팅 번역 → 같은 JSON.
 */
object EngineProtocol {

    const val MAX_ORIGINAL_CHARS = 120
    const val MAX_KOREAN_CHARS = 160

    /** Gemini·채팅 번역 공통 프롬프트 — 자동 언어 감지 → 한국어 자막 1~2줄 */
    fun translationPrompt(maxLines: Int, maxCharsPerLine: Int): String = buildString {
        append("너는 유튜브 영상의 말소리를 실시간으로 한국어 자막으로 번역하는 도우미다.\n")
        append("- 언어를 자동으로 감지하고, 말한 내용을 자연스러운 한국어로 번역해라.\n")
        append("- 응답은 JSON 객체 하나만 출력해라: {\"lang\":\"EN\",\"orig\":\"원문\",\"ko\":\"한국어 번역\"}\n")
        append("- lang: 감지한 언어의 ISO 639-1 두 글자 대문자 (예: EN, JA, ZH, ES, KO).\n")
        append("- ko: 한국어 자막. 최대 $maxLines 줄, 한 줄에 $maxCharsPerLine 자 이내. 줄바꿈은 \\n.\n")
        append("- orig: 들린 원문 그대로, 최대 $MAX_ORIGINAL_CHARS 자.\n")
        append("- 한국어 말소리면 ko 에 들린 말을 그대로 적어라.\n")
        append("- 말소리가 없거나 알아들을 수 없으면 {\"lang\":\"\",\"orig\":\"\",\"ko\":\"\"} 만 출력해라.\n")
        append("- 설명·따옴표·코드블록 없이 JSON 만 출력해라.")
    }

    fun chatSystemPrompt(maxLines: Int, maxCharsPerLine: Int): String = buildString {
        append("너는 유튜브 영상 말소리의 자막 번역기다. 받아쓴 글을 자연스러운 한국어 자막으로 번역한다.\n")
        append("응답은 JSON 객체 하나만: {\"lang\":\"EN\",\"ko\":\"한국어 번역\"}\n")
        append("- lang: 원문 언어의 ISO 639-1 두 글자 대문자.\n")
        append("- ko: 한국어 자막. 최대 $maxLines 줄, 한 줄에 $maxCharsPerLine 자 이내. 줄바꿈은 \\n.\n")
        append("- 이미 한국어면 그대로 적어라. 설명·코드블록 없이 JSON 만 출력해라.")
    }

    // ── Gemini ────────────────────────────────────────────────────────

    fun geminiBody(wavBase64: String, maxLines: Int, maxCharsPerLine: Int, mimeType: String = "audio/wav"): String {
        val sb = StringBuilder(wavBase64.length + 1024)
        sb.append('{')
        sb.append("\"contents\":[{\"role\":\"user\",\"parts\":[")
        sb.append("{\"text\":").append(MiniJson.quote(translationPrompt(maxLines, maxCharsPerLine))).append("},")
        sb.append("{\"inline_data\":{\"mime_type\":").append(MiniJson.quote(mimeType))
            .append(",\"data\":").append(MiniJson.quote(wavBase64)).append("}}")
        sb.append("]}],")
        sb.append("\"generationConfig\":{")
        sb.append("\"temperature\":0.2,")
        sb.append("\"responseMimeType\":\"application/json\"")
        sb.append("}}")
        return sb.toString()
    }

    /** Gemini 응답 본문에서 `candidates[0].content.parts[*].text` 를 이어 붙여 돌려준다. */
    fun parseGeminiText(body: String): String? {
        val map = runCatching { MiniJson.parseObject(body) }.getOrNull() ?: return null
        val candidates = map["candidates"].asList()
        val first = candidates.firstOrNull()?.asMap() ?: return null
        val content = first["content"].asMap() ?: return null
        val parts = content["parts"].asList()
        val text = parts.mapNotNull { it.asMap()?.str("text")?.takeIf { s -> s.isNotEmpty() } }.joinToString("")
        return text.ifBlank { null }
    }

    // ── 채팅 번역 (OpenAI / Groq 공통 형식) ──────────────────────────

    fun chatBody(model: String, sourceText: String, maxLines: Int, maxCharsPerLine: Int): String {
        val sb = StringBuilder(sourceText.length + 512)
        sb.append('{')
        sb.append("\"model\":").append(MiniJson.quote(model)).append(',')
        sb.append("\"temperature\":0.2,")
        sb.append("\"response_format\":{\"type\":\"json_object\"},")
        sb.append("\"messages\":[")
        sb.append("{\"role\":\"system\",\"content\":").append(MiniJson.quote(chatSystemPrompt(maxLines, maxCharsPerLine))).append(',')
        sb.append("{\"role\":\"user\",\"content\":").append(MiniJson.quote("받아쓴 글: $sourceText")).append("}")
        sb.append("]}")
        return sb.toString()
    }

    fun parseChatText(body: String): String? {
        val map = runCatching { MiniJson.parseObject(body) }.getOrNull() ?: return null
        val choice = map["choices"].asList().firstOrNull()?.asMap() ?: return null
        val message = choice["message"].asMap() ?: return null
        val content = message.str("content")
        return content.ifBlank { null }
    }

    // ── Whisper 받아쓰기 (OpenAI / Groq 공통 형식) ───────────────────

    /** `verbose_json` 응답: `{"text":"...","language":"english","duration":2.0}` */
    fun parseWhisper(body: String): SttResult? {
        val map = runCatching { MiniJson.parseObject(body) }.getOrNull() ?: return null
        val text = map.str("text")
        if (text.isBlank()) return null
        return SttResult(
            text = text.trim(),
            language = map.str("language").trim(),
            durationSec = map.num("duration")
        )
    }

    /** 받아쓰기 응답에서 받아쓴 글이 비었을 때(무음·잡음)를 구분한다 */
    fun parseWhisperEmpty(body: String): Boolean {
        val map = runCatching { MiniJson.parseObject(body) }.getOrNull() ?: return false
        return map.str("text").isBlank()
    }

    // ── 번역 JSON 해석 ────────────────────────────────────────────────

    /** 모델이 ```json 코드블록·설명을 섞어 보내도 첫 JSON 객체만 꺼낸다. */
    fun extractJsonObject(text: String): String? {
        var t = text.trim()
        if (t.startsWith("```")) {
            t = t.removePrefix("```json").removePrefix("```JSON").removePrefix("```")
            val end = t.lastIndexOf("```")
            if (end >= 0) t = t.substring(0, end)
            t = t.trim()
        }
        val start = t.indexOf('{')
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until t.length) {
            val c = t[i]
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
                continue
            }
            when (c) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return t.substring(start, i + 1)
                }
            }
        }
        return null
    }

    /**
     * `{"lang":"EN","orig":"...","ko":"..."}` 해석.
     * · `lang` 이 없으면 [fallbackLang] (Whisper 가 알려 준 언어)을 쓴다.
     * · JSON 이 아니면 글 전체를 한국어 번역으로 보는 관대한 해석([parseTranslationLoose]).
     */
    fun parseTranslationJson(text: String, fallbackLang: String = ""): TranslationOutput? {
        val json = extractJsonObject(text) ?: return null
        val map = runCatching { MiniJson.parseObject(json) }.getOrNull() ?: return null
        val ko = (map.str("ko").ifBlank { map.str("translation") }).trim()
        val orig = map.str("orig").ifBlank { map.str("original") }.trim()
        val lang = normalizeLangCode(map.str("lang")).ifBlank { normalizeLangCode(fallbackLang) }
        if (ko.isBlank()) return TranslationOutput(langCode = lang, original = orig.take(MAX_ORIGINAL_CHARS), korean = "")
        return TranslationOutput(
            langCode = lang,
            original = orig.take(MAX_ORIGINAL_CHARS),
            korean = ko.take(MAX_KOREAN_CHARS)
        )
    }

    /** JSON 이 아닌 응답은 글 전체를 한국어 자막으로 본다. */
    fun parseTranslationLoose(text: String, fallbackLang: String = ""): TranslationOutput? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        parseTranslationJson(trimmed, fallbackLang)?.let { return it }
        return TranslationOutput(
            langCode = normalizeLangCode(fallbackLang),
            original = "",
            korean = trimmed.removeSurrounding("\"").take(MAX_KOREAN_CHARS)
        )
    }

    /** "english" / "en-US" / "EN" → "EN". 모르면 "" (LanguageBadge 가 처리) */
    fun normalizeLangCode(raw: String): String = com.balni.yttranslate.shared.text.LanguageBadge.normalize(raw)

    // ── WAV · 멀티파트 ───────────────────────────────────────────────

    /** PCM 16-bit 모노를 WAV 파일 바이트로 감싼다 (Gemini inline_data·Whisper 업로드용). */
    fun wrapWav(pcm: ByteArray, sampleRate: Int = 16000, channels: Int = 1, bitsPerSample: Int = 16): ByteArray {
        val dataSize = pcm.size
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        val out = ByteArray(44 + dataSize)
        fun putAscii(offset: Int, s: String) {
            for (i in s.indices) out[offset + i] = s[i].code.toByte()
        }
        fun putIntLe(offset: Int, v: Int) {
            out[offset] = (v and 0xFF).toByte()
            out[offset + 1] = ((v shr 8) and 0xFF).toByte()
            out[offset + 2] = ((v shr 16) and 0xFF).toByte()
            out[offset + 3] = ((v shr 24) and 0xFF).toByte()
        }
        fun putShortLe(offset: Int, v: Int) {
            out[offset] = (v and 0xFF).toByte()
            out[offset + 1] = ((v shr 8) and 0xFF).toByte()
        }
        putAscii(0, "RIFF")
        putIntLe(4, 36 + dataSize)
        putAscii(8, "WAVE")
        putAscii(12, "fmt ")
        putIntLe(16, 16)
        putShortLe(20, 1) // PCM
        putShortLe(22, channels)
        putIntLe(24, sampleRate)
        putIntLe(28, byteRate)
        putShortLe(32, blockAlign)
        putShortLe(34, bitsPerSample)
        putAscii(36, "data")
        putIntLe(40, dataSize)
        System.arraycopy(pcm, 0, out, 44, dataSize)
        return out
    }

    fun wavBase64(pcm: ByteArray, sampleRate: Int = 16000): String =
        Base64.getEncoder().encodeToString(wrapWav(pcm, sampleRate))

    /** Whisper `multipart/form-data` 본문 — 필드 + `file`(오디오) 하나. */
    fun buildMultipart(
        boundary: String,
        fields: Map<String, String>,
        fileField: String,
        fileName: String,
        contentType: String,
        fileBytes: ByteArray
    ): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        for ((k, v) in fields) {
            out.write("--$boundary\r\n".toByteArray(Charsets.UTF_8))
            out.write("Content-Disposition: form-data; name=\"$k\"\r\n\r\n".toByteArray(Charsets.UTF_8))
            out.write(v.toByteArray(Charsets.UTF_8))
            out.write("\r\n".toByteArray(Charsets.UTF_8))
        }
        out.write("--$boundary\r\n".toByteArray(Charsets.UTF_8))
        out.write("Content-Disposition: form-data; name=\"$fileField\"; filename=\"$fileName\"\r\n".toByteArray(Charsets.UTF_8))
        out.write("Content-Type: $contentType\r\n\r\n".toByteArray(Charsets.UTF_8))
        out.write(fileBytes)
        out.write("\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8))
        return out.toByteArray()
    }
}
