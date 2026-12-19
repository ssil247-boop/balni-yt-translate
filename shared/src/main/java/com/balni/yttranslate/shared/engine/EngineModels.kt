package com.balni.yttranslate.shared.engine

/** 번역 한 건의 결과 — 감지 언어·원문·한국어 자막 */
data class TranslationOutput(
    /** ISO 639-1 두 글자 대문자 (예: EN, JA, ZH, KO). 모르면 "" */
    val langCode: String = "",
    val original: String = "",
    val korean: String = "",
    val engine: TranslationEngine = TranslationEngine.GEMINI,
    val elapsedMs: Long = 0L
) {
    val isEmpty: Boolean get() = korean.isBlank()
}

/** Whisper 받아쓰기 결과 */
data class SttResult(
    val text: String,
    val language: String,
    val durationSec: Double = 0.0
) {
    val isEmpty: Boolean get() = text.isBlank()
}

enum class EngineErrorKind {
    NO_KEY, AUTH, RATE_LIMIT, BAD_REQUEST, PAYLOAD_TOO_LARGE, SERVER, NETWORK, EMPTY_RESPONSE, UNKNOWN
}

/** 사용자에게 그대로 보여 줄 실패 정보 — 절대 키가 섞이지 않는다 */
class EngineException(
    val kind: EngineErrorKind,
    val httpCode: Int = 0,
    override val message: String
) : Exception(message)

/** HTTP 상태·네트워크 예외를 사용자 안내 문구로 바꾼다. */
object EngineErrorPolicy {

    fun forMissingKey(engine: TranslationEngine): EngineException = EngineException(
        EngineErrorKind.NO_KEY,
        message = "API 키가 없습니다 — ⚙ → 🔑 API 입력에서 ${engine.label} 키를 넣어 주세요"
    )

    fun forHttp(code: Int, engine: TranslationEngine, body: String = ""): EngineException {
        val lower = body.lowercase()
        return when {
            code == 401 || code == 403 -> EngineException(
                EngineErrorKind.AUTH, code,
                "API 키가 올바르지 않거나 권한이 없습니다 (HTTP $code) — ⚙ → 🔑 API 입력에서 ${engine.label} 키를 확인해 주세요"
            )
            code == 429 && lower.contains("quota") -> EngineException(
                EngineErrorKind.RATE_LIMIT, code,
                "${engine.label} 무료 한도를 넘었습니다 (HTTP 429) — 잠시 후 다시 시도하거나 ⚙ → 🔑 API 입력에서 다른 엔진을 골라 보세요"
            )
            code == 429 -> EngineException(
                EngineErrorKind.RATE_LIMIT, code,
                "${engine.label} 요청 한도를 넘었습니다 (HTTP 429) — 잠시 후 다시 시도하거나 ⚙ → 🔑 API 입력에서 다른 엔진을 골라 보세요"
            )
            code == 413 -> EngineException(
                EngineErrorKind.PAYLOAD_TOO_LARGE, code,
                "오디오 조각이 너무 큽니다 (HTTP 413) — ⚙ → ⚙️ 자막 · 번역 설정에서 청크 간격을 줄여 보세요"
            )
            code in 400..499 -> EngineException(
                EngineErrorKind.BAD_REQUEST, code,
                "요청이 거부되었습니다 (HTTP $code) — 엔진 설정·키를 확인해 주세요"
            )
            code in 500..599 -> EngineException(
                EngineErrorKind.SERVER, code,
                "번역 서버 오류 (HTTP $code) — 잠시 후 다시 시도합니다"
            )
            else -> EngineException(EngineErrorKind.UNKNOWN, code, "번역 요청 실패 (HTTP $code)")
        }
    }

    fun forNetwork(detail: String? = null): EngineException = EngineException(
        EngineErrorKind.NETWORK,
        message = "네트워크 오류 — 인터넷 연결을 확인해 주세요" + if (detail.isNullOrBlank()) "" else " (${detail.take(60)})"
    )

    fun forEmptyResponse(engine: TranslationEngine): EngineException = EngineException(
        EngineErrorKind.EMPTY_RESPONSE,
        message = "${engine.label} 응답을 해석하지 못했습니다 — 잠시 후 다시 시도합니다"
    )

    fun forUnknown(engine: TranslationEngine, detail: String?): EngineException = EngineException(
        EngineErrorKind.UNKNOWN,
        message = "번역 오류: " + (detail?.take(80)?.ifBlank { null } ?: "${engine.label} 요청을 처리하지 못했습니다")
    )
}
