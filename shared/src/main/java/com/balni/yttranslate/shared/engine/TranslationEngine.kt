package com.balni.yttranslate.shared.engine

/**
 * 번역 엔진 선택 — 모두 **사용자 본인 API 키**로만 동작한다(키 하드코딩·비공식 크롤링 없음).
 *
 *  · [GEMINI] 기본 — 오디오 조각을 Gemini 에 그대로 보내 자동 언어 감지 + 한국어 자막을 한 번에 받는다.
 *  · [OPENAI] 선택 — Whisper STT(받아쓰기) → GPT 한국어 번역 (두 단계).
 *  · [GROQ]   선택 — Groq Whisper large-v3-turbo STT → Llama 한국어 번역 (두 단계, 무료 티어).
 */
enum class TranslationEngine(
    val id: String,
    /** 칩·목록에 보이는 짧은 이름 */
    val label: String,
    /** 한 줄 설명 */
    val summary: String,
    /** 두 단계 엔진의 상세 설명 */
    val detail: String,
    val keyLabel: String,
    val keyHint: String,
    val consoleName: String,
    val consoleUrl: String,
    /** 무료 티어 안내 (사실만) */
    val freeTierNote: String,
    /** 과금 안내 */
    val pricingNote: String,
    val freeTierAvailable: Boolean
) {
    GEMINI(
        id = "gemini",
        label = "Gemini Audio (기본)",
        summary = "오디오 → 언어 자동 감지 → 한국어 자막 (한 번에)",
        detail = "오디오 조각을 Gemini 에 그대로 보내 받아쓰기와 번역을 한 번에 받습니다. 기본 엔진이고 무료 티어 안에서 쓸 수 있습니다.",
        keyLabel = "Gemini API 키",
        keyHint = "AIza…",
        consoleName = "Google AI Studio",
        consoleUrl = "https://aistudio.google.com/apikey",
        freeTierNote = "무료: Google AI Studio 에서 발급한 개인 키로 무료 한도(분당 요청 수) 안에서 쓸 수 있습니다. 한도를 넘으면 요청이 거절되고 앱에 안내가 뜹니다.",
        pricingNote = "무료 티어 한도 안에서는 요금이 들지 않습니다. 유료 결제를 켜지 않는 한 한도 초과 요청은 거절됩니다.",
        freeTierAvailable = true
    ),
    OPENAI(
        id = "openai",
        label = "OpenAI Whisper + GPT",
        summary = "Whisper STT 받아쓰기 → GPT 한국어 번역 (두 단계)",
        detail = "Whisper(whisper-1)로 먼저 받아쓰고, 받아쓴 글을 GPT(gpt-4o-mini)로 한국어 번역합니다. 두 번 호출합니다.",
        keyLabel = "OpenAI API 키",
        keyHint = "sk-…",
        consoleName = "OpenAI Platform",
        consoleUrl = "https://platform.openai.com/api-keys",
        freeTierNote = "무료 한도 없음: OpenAI 는 API 사용량만큼 과금됩니다(계정에 결제 수단이 있어야 동작). 받아쓰기(Whisper) + 번역(GPT) 두 번 호출됩니다.",
        pricingNote = "과금: OpenAI 계정에 등록한 결제 수단으로 사용량이 청구됩니다. 이 앱은 요금을 대신 내지 않으며, 키는 이 휴대폰에만 저장됩니다.",
        freeTierAvailable = false
    ),
    GROQ(
        id = "groq",
        label = "Groq Whisper + Llama",
        summary = "Whisper large-v3-turbo 받아쓰기 → Llama 한국어 번역 (두 단계)",
        detail = "Groq Whisper(whisper-large-v3-turbo)로 받아쓰고, 받아쓴 글을 Groq Llama(llama-3.3-70b-versatile)로 한국어 번역합니다. 두 번 호출합니다.",
        keyLabel = "Groq API 키",
        keyHint = "gsk_…",
        consoleName = "Groq Cloud",
        consoleUrl = "https://console.groq.com/keys",
        freeTierNote = "무료: Groq Cloud 무료 티어(하루 요청 한도) 안에서 쓸 수 있습니다. 한도를 넘으면 요청이 거절되고 앱에 안내가 뜹니다.",
        pricingNote = "무료 티어 한도를 넘으면 요청이 거절됩니다(유료 결제를 켜지 않는 한 요금이 나가지 않습니다).",
        freeTierAvailable = true
    );

    companion object {
        val DEFAULT: TranslationEngine = GEMINI

        fun fromId(id: String?): TranslationEngine =
            values().firstOrNull { it.id == id?.trim()?.lowercase() } ?: DEFAULT

        val ALL: List<TranslationEngine> = values().toList()
    }
}

/** 엔진별 API 주소·모델 이름 (공개 문서에 있는 값만 — 키·비밀 없음) */
object EngineEndpoints {
    const val GEMINI_MODEL = "gemini-2.5-flash"
    const val GEMINI_URL_TEMPLATE = "https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent"

    const val OPENAI_STT_URL = "https://api.openai.com/v1/audio/transcriptions"
    const val OPENAI_CHAT_URL = "https://api.openai.com/v1/chat/completions"
    const val OPENAI_STT_MODEL = "whisper-1"
    const val OPENAI_CHAT_MODEL = "gpt-4o-mini"

    const val GROQ_STT_URL = "https://api.groq.com/openai/v1/audio/transcriptions"
    const val GROQ_CHAT_URL = "https://api.groq.com/openai/v1/chat/completions"
    const val GROQ_STT_MODEL = "whisper-large-v3-turbo"
    const val GROQ_CHAT_MODEL = "llama-3.3-70b-versatile"

    fun geminiUrl(model: String = GEMINI_MODEL): String =
        String.format(GEMINI_URL_TEMPLATE, model)
}
