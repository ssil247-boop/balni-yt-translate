package com.balni.yttranslate.shared.hud

import com.balni.yttranslate.shared.caption.SubtitleDisplayPolicy
import com.balni.yttranslate.shared.caption.SubtitleFontSize
import com.balni.yttranslate.shared.protocol.SubtitleMessage

/**
 * 로키드 안경 HUD 레이아웃 엔진 — 480×640 세로 화면, 검정 바탕에 **#00FF66 단색 녹색** 계열 3단계.
 *
 * 유튜브영상번역의 안경 화면 원칙
 *  · **화면 위쪽 30%(640 → 192px) 안에만** 감지 언어 뱃지(`[EN]`) + 한국어 자막 1~2줄 + (옵션) 원문 작게.
 *  · **중앙·하단은 완전히 비운다** — 투과형 안경으로 시야를 확보하기 위해서다.
 *  · 좌표 계산을 안드로이드 밖(`:shared`)에 두어 안경 [HudView] 가 그리는 값과 미리보기 이미지가 같아진다.
 *  · [HudOverlapChecker] 로 겹침 0건·상단 영역 이탈 0건을 단위 테스트에서 확인한다.
 */
enum class HudShade(val argb: Int) {
    BRIGHT(0xFF00FF66.toInt()),
    NORMAL(0xFF00CC52.toInt()),
    DIM(0xFF007A33.toInt())
}

enum class HudAlign { LEFT, CENTER, RIGHT }

data class HudText(
    val text: String,
    val x: Float,
    val baseline: Float,
    val sizePx: Float,
    val align: HudAlign = HudAlign.LEFT,
    val bold: Boolean = false,
    val shade: HudShade = HudShade.NORMAL,
    val maxWidth: Float = 0f
) {
    val estimatedWidth: Float get() = HudLayoutEngine.estimateWidth(text, sizePx)
    val left: Float
        get() = when (align) {
            HudAlign.LEFT -> x
            HudAlign.CENTER -> x - estimatedWidth / 2f
            HudAlign.RIGHT -> x - estimatedWidth
        }
    val right: Float get() = left + estimatedWidth
    val top: Float get() = baseline - sizePx * 0.82f
    val bottom: Float get() = baseline + sizePx * 0.24f
}

data class HudRule(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val shade: HudShade = HudShade.DIM,
    val strokeWidth: Float = 1f
)

data class HudBox(
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val shade: HudShade = HudShade.NORMAL,
    val strokeWidth: Float = 1.5f
)

data class HudFrame(
    val width: Int,
    val height: Int,
    /** 이 y 아래로는 아무것도 그리지 않는다 — 상단 자막 영역의 끝 */
    val topRegionBottom: Float,
    val topOnly: Boolean = true,
    val texts: List<HudText>,
    val rules: List<HudRule> = emptyList(),
    val boxes: List<HudBox> = emptyList(),
    val background: Int = 0xFF000000.toInt()
) {
    fun lines(): List<String> = texts.map { it.text }
}

/** HUD 글자 겹침·화면 이탈·상단 영역 침범 검사 — 테스트에서 "0건"을 확인한다. */
object HudOverlapChecker {

    data class Finding(val kind: String, val a: String, val b: String = "")

    fun check(frame: HudFrame): List<Finding> {
        val out = ArrayList<Finding>()
        val texts = frame.texts

        for (t in texts) {
            if (t.left < -0.5f || t.right > frame.width + 0.5f) {
                out.add(Finding("가로 이탈", t.text, "left=${t.left} right=${t.right} width=${frame.width}"))
            }
            if (t.top < -0.5f || t.bottom > frame.height + 0.5f) {
                out.add(Finding("세로 이탈", t.text, "top=${t.top} bottom=${t.bottom} height=${frame.height}"))
            }
            if (frame.topOnly && t.bottom > frame.topRegionBottom + 0.5f) {
                out.add(Finding("상단 영역 침범", t.text, "bottom=${t.bottom} topRegionBottom=${frame.topRegionBottom}"))
            }
            if (t.sizePx <= 8f || t.sizePx >= 64f) {
                out.add(Finding("글자 크기 이상", t.text, "size=${t.sizePx}"))
            }
            if (t.maxWidth > 0f && t.estimatedWidth > t.maxWidth + 2f) {
                out.add(Finding("폭 초과", t.text, "w=${t.estimatedWidth} max=${t.maxWidth}"))
            }
        }

        for (i in texts.indices) {
            for (j in i + 1 until texts.size) {
                val a = texts[i]
                val b = texts[j]
                val overlapX = a.left < b.right - 0.5f && b.left < a.right - 0.5f
                val overlapY = a.top < b.bottom - 0.5f && b.top < a.bottom - 0.5f
                if (overlapX && overlapY) {
                    out.add(Finding("글자 겹침", a.text, b.text))
                }
            }
        }

        // 구분선이 글자 사각형을 가로지르지 않아야 한다
        for (r in frame.rules) {
            if (r.y1 == r.y2) {
                for (t in texts) {
                    val crossesY = r.y1 > t.top + 1f && r.y1 < t.bottom - 1f
                    val overlapX = r.x1 < t.right - 0.5f && r.x2 > t.left + 0.5f
                    if (crossesY && overlapX) {
                        out.add(Finding("구분선·글자 겹침", t.text, "rule y=${r.y1}"))
                    }
                }
            }
        }

        for (b in frame.boxes) {
            if (b.x < 0f || b.y < 0f || b.x + b.w > frame.width + 0.5f || b.y + b.h > frame.height + 0.5f) {
                out.add(Finding("박스 이탈", "box", "$b"))
            }
        }
        return out
    }

    fun hasOverlap(frame: HudFrame): Boolean = check(frame).isNotEmpty()
}

object HudLayoutEngine {

    const val BASE_WIDTH = 480f
    const val BASE_HEIGHT = 640f

    /** 안경 OS 상단 가장자리 여유 */
    const val TOP_MARGIN_BASE = 16f
    const val PADDING_BASE = 16f
    const val BADGE_SIZE_BASE = 18f
    const val ORIGINAL_SIZE_BASE = 15f
    const val WAITING_SIZE_BASE = 22f
    const val NOTE_SIZE_BASE = 14f

    /** 글자 폭 근사 — monospace(한글 1em, 영문·숫자 0.6em 내외, 공백 0.33em) */
    fun estimateWidth(text: String, sizePx: Float): Float {
        var w = 0f
        for (c in text) {
            w += when {
                c == ' ' -> 0.33f
                c.code in 0x2E80..0xD7AF -> 1.0f
                c in '0'..'9' -> 0.6f
                c.isUpperCase() -> 0.66f
                c in "ilj|!'.,:;·()[]…" -> 0.4f
                else -> 0.56f
            }
        }
        return w * sizePx
    }

    /** [maxWidth] 에 맞게 오른쪽 끝을 `…` 로 줄인다. */
    fun fitTextToWidth(text: String, maxWidth: Float, sizePx: Float): String {
        val t = text.trim()
        if (t.isEmpty() || maxWidth <= 0f) return t
        if (estimateWidth(t, sizePx) <= maxWidth) return t
        var cut = t.length
        while (cut > 1 && estimateWidth(t.substring(0, cut).trimEnd() + "…", sizePx) > maxWidth) cut--
        return t.substring(0, cut).trimEnd() + "…"
    }

    /**
     * 안경 HUD 프레임을 만든다.
     * @param subtitle 표시할 자막 (null 이면 대기 화면)
     * @param notice 잠깐 보여 줄 안내(펌업 진행률 등) — 자막이 없을 때만 대신 보여 준다
     */
    fun build(
        subtitle: SubtitleMessage?,
        width: Int = SubtitleDisplayPolicy.HUD_WIDTH,
        height: Int = SubtitleDisplayPolicy.HUD_HEIGHT,
        notice: String = "",
        connected: Boolean = true
    ): HudFrame {
        val scale = width / BASE_WIDTH
        val pad = PADDING_BASE * scale
        val topMargin = TOP_MARGIN_BASE * scale
        val maxW = width - pad * 2f
        val topBottom = SubtitleDisplayPolicy.topRegionBottom(height)
        val texts = ArrayList<HudText>(6)
        val rules = ArrayList<HudRule>(1)

        fun addText(text: String, baseline: Float, sizePx: Float, bold: Boolean, shade: HudShade) {
            texts.add(
                HudText(
                    text = text,
                    x = pad,
                    baseline = baseline,
                    sizePx = sizePx,
                    align = HudAlign.LEFT,
                    bold = bold,
                    shade = shade,
                    maxWidth = maxW
                )
            )
        }

        if (subtitle == null) {
            val size = WAITING_SIZE_BASE * scale
            val noteSize = NOTE_SIZE_BASE * scale
            val title = when {
                notice.isNotBlank() -> fitTextToWidth(notice, maxW, size)
                connected -> "자막 대기 중"
                else -> "폰 연결 대기 중"
            }
            addText(title, topMargin + size * 0.82f, size, bold = true, shade = HudShade.BRIGHT)
            val note = when {
                notice.isNotBlank() -> ""
                connected -> "폰에서 번역을 시작하면 위쪽에 한글 자막이 뜹니다"
                else -> "폰에서 유튜브영상번역을 실행하세요"
            }
            if (note.isNotBlank()) {
                val baseline = topMargin + size * 0.82f + size * 0.24f + 8f * scale + noteSize * 0.82f
                addText(fitTextToWidth(note, maxW, noteSize), baseline, noteSize, bold = false, shade = HudShade.NORMAL)
            }
            return HudFrame(
                width = width,
                height = height,
                topRegionBottom = topBottom,
                topOnly = true,
                texts = texts,
                rules = rules
            )
        }

        val fontSize = SubtitleFontSize.fromKey(subtitle.fontSize).glyphPx * scale
        var cursorY = topMargin

        // ① 감지 언어 뱃지 [EN]
        if (subtitle.showBadge && subtitle.badge.isNotBlank()) {
            val badgeSize = BADGE_SIZE_BASE * scale
            val baseline = cursorY + badgeSize * 0.82f
            addText(fitTextToWidth(subtitle.badge, maxW, badgeSize), baseline, badgeSize, bold = true, shade = HudShade.NORMAL)
            cursorY = baseline + badgeSize * 0.24f + 6f * scale
        }

        // ② 한국어 자막 1~2줄 (BRIGHT #00FF66)
        val lines = subtitle.korean.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.take(subtitle.maxLines.coerceAtLeast(1))
        val lineHeight = fontSize * 1.22f
        var baseline = cursorY + fontSize * 0.82f
        var lastBaseline = baseline
        for (line in lines) {
            addText(fitTextToWidth(line, maxW, fontSize), baseline, fontSize, bold = true, shade = HudShade.BRIGHT)
            lastBaseline = baseline
            baseline += lineHeight
        }

        // ③ 원문 작게 (옵션)
        if (subtitle.showOriginal && subtitle.original.isNotBlank()) {
            val origSize = ORIGINAL_SIZE_BASE * scale
            val origBaseline = lastBaseline + fontSize * 0.24f + 5f * scale + origSize * 0.82f
            addText(fitTextToWidth(subtitle.original, maxW, origSize), origBaseline, origSize, bold = false, shade = HudShade.NORMAL)
        }

        // ④ 상단 영역 끝 구분선
        rules.add(HudRule(pad, topBottom - 1f, width - pad, topBottom - 1f, HudShade.DIM, 1f))

        return HudFrame(
            width = width,
            height = height,
            topRegionBottom = topBottom,
            topOnly = true,
            texts = texts,
            rules = rules
        )
    }
}
