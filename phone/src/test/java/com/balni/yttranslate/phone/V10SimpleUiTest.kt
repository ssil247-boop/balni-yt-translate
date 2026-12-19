package com.balni.yttranslate.phone

import com.balni.yttranslate.shared.caption.SubtitleOptions
import com.balni.yttranslate.shared.update.ReleaseInfo
import com.balni.yttranslate.shared.update.UpdatePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.0 — 심플 메인 + ⚙ 드롭다운 공식(부동산 급매 · 내비 · 오토플랜과 동일)과
 * 공통 안전장치(edge-to-edge 인셋 · CrashRecorder)의 화면 정책 계약을 검증한다.
 */
class V10SimpleUiTest {

    // ── ⚙ 드롭다운 4줄 ───────────────────────────────────────────────

    @Test
    fun `⚙_드롭다운은_네_줄이고_자막번역설정_API입력_펌업_후원하기_순서다`() {
        val menu = UiPolicy.MENU
        assertEquals(4, menu.size)
        assertEquals(
            listOf(UiPolicy.PANEL_CAPTION, UiPolicy.PANEL_API, UiPolicy.PANEL_UPDATE, UiPolicy.PANEL_SUPPORT),
            menu.map { it.panel }
        )
        assertEquals(
            listOf(
                "⚙️ 자막 · 번역 설정",
                "🔑 API 입력",
                "🔄 펌업 (업데이트)",
                "☕ 후원하기"
            ),
            menu.map { it.text }
        )
        assertEquals(menu.map { it.panel }, UiPolicy.MENU_ORDER)
        assertEquals("자막 · 번역 설정", UiPolicy.panelTitle(UiPolicy.PANEL_CAPTION))
        assertEquals("⚙️", UiPolicy.panelEmoji(UiPolicy.PANEL_CAPTION))
        assertEquals("API 입력", UiPolicy.panelTitle(UiPolicy.PANEL_API))
        assertEquals("펌업 (업데이트)", UiPolicy.panelTitle(UiPolicy.PANEL_UPDATE))
        assertEquals("후원하기", UiPolicy.panelTitle(UiPolicy.PANEL_SUPPORT))
        assertNotNull(UiPolicy.menuRow(UiPolicy.PANEL_SUPPORT))
        assertNull(UiPolicy.menuRow("nope"))
        assertEquals(4, menu.map { it.panel }.toSet().size)
    }

    @Test
    fun `팝업_정책은_너비_240dp_둥근_흰색_4줄이고_버튼_오른쪽에_맞춘다`() {
        assertEquals(240, UiPolicy.POPUP_WIDTH_DP)
        assertEquals(50, UiPolicy.POPUP_ROW_HEIGHT_DP)
        assertEquals(16, UiPolicy.POPUP_CORNER_RADIUS_DP)
        assertEquals(6, UiPolicy.POPUP_Y_OFFSET_DP)
        assertEquals(4, UiPolicy.POPUP_ROW_COUNT)
        assertEquals(4, UiPolicy.POPUP_ROW_IDS.size)
        assertEquals(4, UiPolicy.POPUP_ROW_IDS.toSet().size)
        // ⚙ 버튼(46dp=138px @3x) 오른쪽 끝에 240dp(720px) 팝업 오른쪽 끝을 맞춘다
        assertEquals(138 - 720, UiPolicy.popupXOffset(138, 720))
    }

    // ── 헤더 · 메인 문구 ─────────────────────────────────────────────

    @Test
    fun `앱_이름은_Balni_유튜브영상번역이고_헤더_상태가_상황별로_바뀐다`() {
        assertEquals("Balni 유튜브영상번역", UiPolicy.APP_TITLE)
        assertEquals("Balni 유튜브영상번역 안경", UiPolicy.GLASSES_APP_NAME)
        assertEquals("● 대기 중 · ROKID 미연결", UiPolicy.headerStatus(capturing = false, linkOn = false, connected = 0))
        assertEquals("● 대기 중 · ROKID 연결 대기", UiPolicy.headerStatus(false, true, 0))
        assertEquals("● 대기 중 · ROKID 연결됨", UiPolicy.headerStatus(false, true, 1))
        assertEquals("● 번역 중 · ROKID 미연결", UiPolicy.headerStatus(true, false, 0))
        assertEquals("● 번역 중 · ROKID 연결됨", UiPolicy.headerStatus(true, true, 1))
        assertEquals("● 번역 중 · ⚠ 캡처 차단 (DRM 의심)", UiPolicy.headerStatusBlocked())
    }

    @Test
    fun `ROKID_연결_칩과_번역_버튼_글자`() {
        assertEquals("ROKID 연결", UiPolicy.linkChipText(false, 0))
        assertEquals("ROKID 연결 중", UiPolicy.linkChipText(true, 0))
        assertEquals("ROKID 연결됨", UiPolicy.linkChipText(true, 1))
        assertEquals("▶ 번역 시작", UiPolicy.mainButtonText(false))
        assertEquals("■ 번역 중지", UiPolicy.mainButtonText(true))
    }

    @Test
    fun `요약_1줄은_기본값에서_지연_약_1점5에서_3초를_보여준다`() {
        assertEquals("감지: 자동 · 안경 상단 자막 · 지연 약 1.5~3초", UiPolicy.summaryLine(SubtitleOptions()))
        assertTrue(UiPolicy.summaryLine(SubtitleOptions(chunkIntervalMs = 1500)).contains("약 1~2초"))
        assertTrue(UiPolicy.summaryLine(SubtitleOptions(chunkIntervalMs = 3000)).contains("약 2.5~4초"))
    }

    @Test
    fun `상태_줄은_번역중_차단_오류_안내를_우선순위대로_보여준다`() {
        assertTrue(UiPolicy.statusLine(true, true, "", "⚠ 차단").contains("차단"))
        assertEquals("오류 메시지", UiPolicy.statusLine(true, true, "오류 메시지", ""))
        assertEquals("오류 메시지", UiPolicy.statusLine(true, false, "오류 메시지", "안내"))
        assertTrue(UiPolicy.statusLine(true, false, "", "안내").contains("안내"))
        assertTrue(UiPolicy.statusLine(true, false, "", "").contains("소리를 듣고 있어요"))
        assertEquals("지난 안내", UiPolicy.statusLine(false, false, "", "지난 안내"))
        assertTrue(UiPolicy.statusLine(false, false, "", "").contains("번역 시작을 누르면"))
        assertTrue(UiPolicy.statusLine(false, false, "", "").contains("더빙 없음"))
    }

    @Test
    fun `미리보기_카드_문구와_상대시각`() {
        assertTrue(UiPolicy.recentSubtitleEmptyText().contains("아직 번역한 자막이 없습니다"))
        assertEquals("[EN] 영어", UiPolicy.previewLangLine("[EN]", "영어"))
        assertEquals("자동 감지", UiPolicy.previewLangLine("", ""))
        assertEquals("Gemini Audio (기본) · 방금", UiPolicy.subtitleMeta("Gemini Audio (기본)", "방금"))
        assertEquals("Gemini Audio (기본)", UiPolicy.subtitleMeta("Gemini Audio (기본)", ""))
        assertEquals("방금", UiPolicy.relativeTime(10_000L, 9_995L))
        assertEquals("5초 전", UiPolicy.relativeTime(15_000L, 10_000L))
        assertEquals("2분 전", UiPolicy.relativeTime(130_000L, 10_000L))
        assertEquals("3시간 전", UiPolicy.relativeTime(10_800_000L + 10_000L, 10_000L))
        assertEquals("", UiPolicy.relativeTime(10_000L, 0L))
    }

    @Test
    fun `안경_HUD_안내는_상단_전용_00FF66_녹색을_말한다`() {
        assertTrue(UiPolicy.hudNote().contains("#00FF66"))
        assertTrue(UiPolicy.hudNote().contains("위쪽"))
        assertTrue(UiPolicy.hudNote().contains("비워"))
    }

    // ── 버전·릴리스 자산 ──────────────────────────────────────────────

    @Test
    fun `v1_1_버전과_릴리스_자산_이름`() {
        assertEquals("1.1", BuildConfig.VERSION_NAME)
        assertEquals(2, BuildConfig.VERSION_CODE)
        assertEquals("BalniYtTranslate-Phone-v1.1.apk", ReleaseInfo.PHONE_ASSET_V1_1)
        assertEquals("BalniYtTranslate-Glasses-v1.1.apk", ReleaseInfo.GLASSES_ASSET_V1_1)
        // v1.0 자산 이름은 문서·이력용으로 남아 있다
        assertEquals("BalniYtTranslate-Phone-v1.0.apk", ReleaseInfo.PHONE_ASSET_V1_0)
        assertEquals("BalniYtTranslate-Glasses-v1.0.apk", ReleaseInfo.GLASSES_ASSET_V1_0)
        val remote = ReleaseInfo(tagName = "apk-latest", versionCode = 2, versionName = "1.1")
        assertEquals("새 버전 v1.1 있음 · 지금 업데이트", UpdatePolicy.bannerText(1, remote))
    }
}
