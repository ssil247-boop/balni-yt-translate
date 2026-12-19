package com.balni.yttranslate.shared.text

/**
 * 감지 언어 뱃지 — 안경 자막 첫 줄 왼쪽에 `[EN]` 처럼 두 글자 대문자로 붙는다.
 * 모델·Whisper 가 "english", "en-US", "eng" 처럼 제각각 돌려줘도 두 글자 코드로 맞춘다.
 */
object LanguageBadge {

    private val BY_NAME: Map<String, String> = mapOf(
        "english" to "EN", "korean" to "KO", "japanese" to "JA", "chinese" to "ZH", "mandarin" to "ZH",
        "spanish" to "ES", "french" to "FR", "german" to "DE", "russian" to "RU", "vietnamese" to "VI",
        "thai" to "TH", "indonesian" to "ID", "portuguese" to "PT", "italian" to "IT", "arabic" to "AR",
        "hindi" to "HI", "turkish" to "TR", "filipino" to "TL", "tagalog" to "TL", "dutch" to "NL",
        "polish" to "PL", "ukrainian" to "UK", "malay" to "MS", "cantonese" to "ZH"
    )

    private val BY_NAME_KO: Map<String, String> = mapOf(
        "EN" to "영어", "KO" to "한국어", "JA" to "일본어", "ZH" to "중국어", "ES" to "스페인어",
        "FR" to "프랑스어", "DE" to "독일어", "RU" to "러시아어", "VI" to "베트남어", "TH" to "태국어",
        "ID" to "인도네시아어", "PT" to "포르투갈어", "IT" to "이탈리아어", "AR" to "아랍어",
        "HI" to "힌디어", "TR" to "튀르키예어", "TL" to "필리핀어", "NL" to "네덜란드어",
        "PL" to "폴란드어", "UK" to "우크라이나어", "MS" to "말레이어"
    )

    /** "english" / "en-US" / "EN" / "eng" → "EN". 모르면 "" */
    fun normalize(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return ""
        val lower = t.lowercase()
        BY_NAME[lower]?.let { return it }
        val head = lower.substringBefore('-').substringBefore('_')
        if (head.length == 2 && head.all { it.isLetter() }) return head.uppercase()
        return when (head) {
            "eng" -> "EN"; "kor" -> "KO"; "jpn" -> "JA"; "zho", "chi" -> "ZH"
            "spa" -> "ES"; "fra", "fre" -> "FR"; "deu", "ger" -> "DE"; "rus" -> "RU"
            "vie" -> "VI"; "tha" -> "TH"; "ind" -> "ID"; "por" -> "PT"; "ita" -> "IT"
            "ara" -> "AR"; "hin" -> "HI"; "tur" -> "TR"; "nld", "dut" -> "NL"; "pol" -> "PL"
            else -> ""
        }
    }

    /** 안경 자막에 붙는 뱃지 — `[EN]`, 모르면 빈 문자열 */
    fun badge(raw: String): String {
        val code = normalize(raw)
        return if (code.isBlank()) "" else "[$code]"
    }

    fun koreanName(raw: String): String {
        val code = normalize(raw)
        if (code.isBlank()) return "자동"
        return BY_NAME_KO[code] ?: code
    }

    /** 번역 결과를 화면용 뱃지+이름으로 — `[EN] 영어` */
    fun label(raw: String): String {
        val b = badge(raw)
        return if (b.isBlank()) "" else "$b ${koreanName(raw)}"
    }
}
