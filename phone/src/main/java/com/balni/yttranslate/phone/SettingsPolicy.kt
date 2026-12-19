package com.balni.yttranslate.phone

import com.balni.yttranslate.shared.engine.TranslationEngine

/**
 * 설정 화면 정책 — 순수 함수(단위 테스트 대상).
 *
 * · API 키는 앞뒤 공백만 다듬어 저장한다. 비워 저장하면 키를 지운다.
 * · 키 형식은 **경고만** 한다(막지 않는다) — 발급처가 형식을 바꿀 수 있어서.
 * · 저장 상태 요약([maskKey])과 로그에는 키 원문을 절대 보여 주지 않는다.
 * · v1.1 — 원문은 API 키 입력 칸에서만 사용자가 `👁️ 보기` 를 눌렀을 때 펼쳐 보이고([ApiKeyFieldPolicy]),
 *   `📋 복사` 로 클립보드에 넣을 수 있다. 펌업 비밀번호는 계속 보기·복사 불가다.
 */
object SettingsPolicy {

    const val SAVED_MESSAGE = "설정이 저장되었습니다"
    const val DIRTY_MESSAGE = "변경 사항이 있습니다 — [설정 저장]을 누르세요"
    const val API_SAVED_MESSAGE = "API 키가 저장되었습니다"
    const val API_CLEARED_MESSAGE = "API 키를 지웠습니다"
    const val AUTO_SAVED_MESSAGE = "바로 저장됩니다"

    fun normalizeApiKey(raw: String): String = raw.trim()

    fun savedText(message: String = SAVED_MESSAGE): String = "✓ $message"

    /** 저장 결과 문구 — 비웠으면 "지웠습니다", 아니면 "저장되었습니다" */
    fun apiSaveMessage(key: String): String =
        if (key.isBlank()) API_CLEARED_MESSAGE else API_SAVED_MESSAGE

    /** 키 형식 힌트(경고) — 통과면 null. 막지는 않는다. */
    fun keyFormatWarning(engine: TranslationEngine, key: String): String? {
        val k = normalizeApiKey(key)
        if (k.isBlank()) return null
        val expected = when (engine) {
            TranslationEngine.GEMINI -> "AIza"
            TranslationEngine.OPENAI -> "sk-"
            TranslationEngine.GROQ -> "gsk_"
        }
        if (k.startsWith(expected)) return null
        return "보통 ${engine.keyLabel} 는 `${engine.keyHint}` 로 시작합니다 — 다른 엔진의 키가 아닌지 확인해 보세요."
    }

    /** 화면에 보여 줄 키 요약 — 원문은 절대 드러나지 않는다 */
    fun maskKey(key: String): String {
        val k = normalizeApiKey(key)
        if (k.isBlank()) return "저장된 키 없음"
        if (k.length <= 8) return "•••••••• (저장됨)"
        return "${k.take(4)}…${k.takeLast(4)} (저장됨, ${k.length}자)"
    }

    /** 엔진 선택 줄에 보여 줄 안내 — 무료 티어 여부 포함 */
    fun engineChipLine(engine: TranslationEngine): String =
        if (engine.freeTierAvailable) "${engine.label} · 무료 티어" else "${engine.label} · 사용량 과금"

    /** API 화면의 무료 한도·과금 안내 3줄 */
    fun engineNotes(engine: TranslationEngine): List<String> = listOf(
        engine.freeTierNote,
        engine.pricingNote,
        "키는 이 휴대폰에만 저장되며 소스·APK·GitHub 저장소에 들어가지 않습니다. 비공식 크롤링·키 하드코딩 없음."
    )

    /** 발급 안내 한 줄 */
    fun issueGuide(engine: TranslationEngine): String =
        "발급처: ${engine.consoleName} (${engine.consoleUrl})"
}
