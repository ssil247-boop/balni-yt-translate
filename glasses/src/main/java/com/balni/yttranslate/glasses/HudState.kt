package com.balni.yttranslate.glasses

import com.balni.yttranslate.shared.protocol.SubtitleMessage

/**
 * 안경 HUD 상태 — 폰이 보낸 마지막 `subtitle` 메시지(한국어 자막 + 원문 + 언어 뱃지 + 표시 설정)와
 * 연결 상태.
 *
 * · 자막은 [HudState.subtitle] 의 `durationMs`(3/5/8초) 동안 보이다가 [cleared] 로 사라진다.
 * · 자막은 **화면 위쪽 30% 안에만** 그린다(가운데·아래는 비움).
 * · 한국어 더빙(TTS)은 없다 — 소리를 내지 않고 화면에만 띄운다.
 */
data class HudState(
    val subtitle: SubtitleMessage? = null,
    val statusText: String = "",
    val btConnected: Boolean = false,
    val notice: String = "",
    val closingMessage: String = ""
) {
    val hasSubtitle: Boolean get() = subtitle != null

    fun withSubtitle(message: SubtitleMessage): HudState =
        copy(subtitle = message, statusText = "", notice = "")

    fun withStatus(text: String): HudState = copy(statusText = text)

    fun withNotice(text: String): HudState = copy(notice = text)

    /** 폰의 `clear` 또는 유지 시간 만료 — 자막과 안내를 지운다 */
    fun cleared(): HudState = copy(subtitle = null, statusText = "", notice = "")

    /** 자막 유지 시간(ms) — 자막이 없으면 0 */
    val subtitleDurationMs: Long get() = subtitle?.durationMs?.takeIf { it > 0 } ?: 0L

    /** 화면에 넘겨줄 안내 문구 — 자막이 없을 때만 상태/안내를 대신 보여 준다 */
    fun noticeForHud(): String = when {
        subtitle != null -> ""
        notice.isNotBlank() -> notice
        statusText.isNotBlank() -> statusText
        else -> ""
    }
}
