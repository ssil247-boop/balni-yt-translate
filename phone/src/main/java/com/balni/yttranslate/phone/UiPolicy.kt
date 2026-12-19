package com.balni.yttranslate.phone

import com.balni.yttranslate.shared.caption.SubtitleDisplayPolicy
import com.balni.yttranslate.shared.caption.SubtitleOptions

/**
 * 유튜브영상번역 — 심플 메인 + ⚙ 드롭다운 공식(Balni 부동산 급매 · 내비 · 오토플랜과 동일)의 화면 문구·팝업 정책.
 *
 *  · 메인 우측 상단 ⚙ → 둥근 흰색 드롭다운 팝업 4줄:
 *      ⚙️ 자막 · 번역 설정 · 🔑 API 입력 · 🔄 펌업 (업데이트) · ☕ 후원하기
 *  · 메인에는 `▶ 번역 시작/■ 번역 중지` + 요약 1줄 + 최근 번역 자막 미리보기만 둔다.
 */
object UiPolicy {

    const val PANEL_CAPTION = "caption"
    const val PANEL_API = "api"
    const val PANEL_UPDATE = "update"
    const val PANEL_SUPPORT = "support"

    const val APP_TITLE = "Balni 유튜브영상번역"
    const val GLASSES_APP_NAME = "Balni 유튜브영상번역 안경"

    data class MenuRow(val panel: String, val emoji: String, val label: String) {
        /** 팝업 한 줄에 보이는 글자 — `⚙️ 자막 · 번역 설정` */
        val text: String get() = "$emoji $label"
    }

    /** ⚙ 드롭다운 팝업 4줄 (위에서 아래 순서) */
    val MENU: List<MenuRow> = listOf(
        MenuRow(PANEL_CAPTION, "⚙️", "자막 · 번역 설정"),
        MenuRow(PANEL_API, "🔑", "API 입력"),
        MenuRow(PANEL_UPDATE, "🔄", "펌업 (업데이트)"),
        MenuRow(PANEL_SUPPORT, "☕", "후원하기")
    )

    /** 팝업 줄 id → 패널 key (popup_settings_menu.xml 의 id 순서와 같다) */
    val MENU_ORDER: List<String> = listOf(PANEL_CAPTION, PANEL_API, PANEL_UPDATE, PANEL_SUPPORT)

    /** popup_settings_menu.xml 의 줄 id (순서대로) */
    val POPUP_ROW_IDS: List<String> = listOf("menuCaption", "menuApi", "menuUpdate", "menuSupport")

    // ── ⚙ 드롭다운 PopupWindow 정책 ─────────────────────────────────

    const val POPUP_WIDTH_DP = 240
    const val POPUP_ROW_HEIGHT_DP = 50
    const val POPUP_CORNER_RADIUS_DP = 16
    const val POPUP_Y_OFFSET_DP = 6
    val POPUP_ROW_COUNT: Int get() = MENU.size

    /** ⚙ 버튼 오른쪽 끝에 팝업 오른쪽 끝을 맞춘다 */
    fun popupXOffset(buttonWidthPx: Int, popupWidthPx: Int): Int = buttonWidthPx - popupWidthPx

    fun menuRow(panel: String): MenuRow? = MENU.firstOrNull { it.panel == panel }

    fun panelTitle(panel: String): String = menuRow(panel)?.label ?: "설정"

    fun panelEmoji(panel: String): String = menuRow(panel)?.emoji ?: ""

    // ── 헤더 · 메인 문구 ─────────────────────────────────────────────

    /** 헤더 아래 한 줄 상태 — `● 대기 중 · ROKID 미연결`, `● 번역 중 · ROKID 연결됨` */
    fun headerStatus(capturing: Boolean, linkOn: Boolean, connected: Int): String {
        val state = if (capturing) "● 번역 중" else "● 대기 중"
        val link = when {
            linkOn && connected > 0 -> "ROKID 연결됨"
            linkOn -> "ROKID 연결 대기"
            else -> "ROKID 미연결"
        }
        return "$state · $link"
    }

    /** 캡처 차단(DRM 의심) 상태일 때 헤더 상태 */
    fun headerStatusBlocked(): String = "● 번역 중 · ⚠ 캡처 차단 (DRM 의심)"

    /** `ROKID 연결` 토글 칩 글자 */
    fun linkChipText(linkOn: Boolean, connected: Int): String = when {
        linkOn && connected > 0 -> "ROKID 연결됨"
        linkOn -> "ROKID 연결 중"
        else -> "ROKID 연결"
    }

    fun mainButtonText(capturing: Boolean): String = if (capturing) "■ 번역 중지" else "▶ 번역 시작"

    /** 메인 요약 1줄 — `감지: 자동 · 안경 상단 자막 · 지연 약 1.5~3초` */
    fun summaryLine(options: SubtitleOptions): String = SubtitleDisplayPolicy.summaryLine(options)

    /** 본문 상태 줄 — 번역 중/대기·오류·차단·안내를 한 줄로 */
    fun statusLine(capturing: Boolean, blocked: Boolean, error: String, notice: String): String = when {
        capturing && error.isNotBlank() -> error
        capturing && blocked -> notice.ifBlank { SubtitleDisplayPolicy.CAPTURE_BLOCKED_MESSAGE }
        capturing -> notice.ifBlank { "● 소리를 듣고 있어요 — 유튜브를 재생하면 안경 상단에 한글 자막이 뜹니다" }
        error.isNotBlank() -> error
        notice.isNotBlank() -> notice
        else -> "번역 시작을 누르면 폰 내부 소리를 읽어 안경 상단에 한글 자막만 띄웁니다 (더빙 없음)"
    }

    fun recentSubtitleEmptyText(): String = "아직 번역한 자막이 없습니다 — 번역 시작 후 유튜브를 재생해 보세요"

    /** 미리보기 카드의 언어 줄 — `[EN] 영어` 또는 `자동 감지` */
    fun previewLangLine(badge: String, langName: String): String =
        if (badge.isBlank()) "자동 감지" else "$badge $langName".trim()

    /** 미리보기 카드 아래 메타 — `Gemini Audio (기본) · 방금` */
    fun subtitleMeta(engineLabel: String, elapsedText: String): String =
        listOf(engineLabel, elapsedText).filter { it.isNotBlank() }.joinToString(" · ")

    /** 🔄 펌업 화면의 `자동 펌업` 스위치 아래 안내 (기본값 ON · 언제든 끌 수 있음) */
    fun autoPushNote(on: Boolean): String = if (on) {
        "자동 펌업 켜짐 (기본값 ON) — 안경이 연결되면 이미 받아 둔 안경 APK 를 자동으로 보냅니다"
    } else {
        "자동 펌업 꺼짐 — 안경 앱은 🔄 펌업의 `안경 펌업`을 눌러 직접 보냅니다"
    }

    /** 안경 자막 안내 1줄 */
    fun hudNote(): String = "안경 화면은 위쪽에만 #00FF66 녹색 1~2줄 한글 자막을 띄우고 아래쪽은 비워 둡니다."

    /** 최근 자막 시각을 `방금` / `N초 전` / `N분 전` 으로 */
    fun relativeTime(nowMs: Long, atMs: Long): String {
        if (atMs <= 0L) return ""
        val diffSec = ((nowMs - atMs).coerceAtLeast(0L)) / 1000L
        return when {
            diffSec < 5L -> "방금"
            diffSec < 60L -> "${diffSec}초 전"
            diffSec < 3600L -> "${diffSec / 60L}분 전"
            diffSec < 86400L -> "${diffSec / 3600L}시간 전"
            else -> "${diffSec / 86400L}일 전"
        }
    }
}
