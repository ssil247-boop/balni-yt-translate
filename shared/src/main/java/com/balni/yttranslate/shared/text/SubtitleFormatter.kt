package com.balni.yttranslate.shared.text

/** 줄바꿈 결과 — 줄 목록과 잘림 여부 */
data class WrappedSubtitle(val lines: List<String>, val truncated: Boolean) {
    val text: String get() = lines.joinToString("\n")
    val isEmpty: Boolean get() = lines.isEmpty()
}

/**
 * 안경 상단 자막의 글 다듬기·줄바꿈·길이 제한.
 *
 * · 줄바꿈·여러 공백을 공백 하나로 펴고 앞뒤 따옴표를 뗀다.
 * · 한 줄 글자 수([maxCharsPerLine])에 맞춰 줄을 나누고(공백이 있으면 공백에서 자른다),
 *   [maxLines] 줄을 넘으면 마지막 줄 끝을 `…` 로 줄인다.
 * · 한 줄 글자 수는 HUD 폭에서 계산한다 — 한글 1자 = 글자 크기(px) 폭으로 보수적으로 잡는다.
 */
object SubtitleFormatter {

    fun normalize(text: String): String {
        var t = text.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ').replace('\t', ' ')
        t = t.replace(Regex("\\s+"), " ").trim()
        t = t.trim('"', '\'', '“', '”', '‘', '’')
        return t.trim()
    }

    /** 한 줄에 들어가는 글자 수 — HUD 폭(px) · 글자 크기(px) · 좌우 여백(px) */
    fun maxCharsPerLine(widthPx: Int, fontSizePx: Float, horizontalPaddingPx: Int): Int {
        if (fontSizePx <= 0f) return 4
        val usable = (widthPx - horizontalPaddingPx * 2).coerceAtLeast(1)
        return (usable / fontSizePx).toInt().coerceAtLeast(4)
    }

    fun ellipsize(text: String, maxChars: Int): String {
        val t = normalize(text)
        if (t.length <= maxChars) return t
        if (maxChars <= 1) return "…".take(maxChars)
        return t.substring(0, maxChars - 1).trimEnd() + "…"
    }

    /**
     * [text] 를 [maxCharsPerLine] 자 이하 [maxLines] 줄로 나눈다.
     * 넘치면 마지막 줄을 `…` 로 끝낸다.
     */
    fun wrap(text: String, maxCharsPerLine: Int, maxLines: Int): WrappedSubtitle {
        val limit = maxCharsPerLine.coerceAtLeast(2)
        val maxL = maxLines.coerceAtLeast(1)
        val s = normalize(text)
        if (s.isEmpty()) return WrappedSubtitle(emptyList(), false)

        val lines = ArrayList<String>(maxL)
        var rest = s
        var truncated = false

        while (rest.isNotEmpty() && lines.size < maxL) {
            if (rest.length <= limit) {
                lines.add(rest)
                rest = ""
                break
            }
            val isLastLine = lines.size == maxL - 1
            if (isLastLine) {
                val cut = smartCut(rest, (limit - 1).coerceAtLeast(1))
                val head = rest.substring(0, cut).trimEnd()
                lines.add((if (head.length >= limit) head.substring(0, limit - 1) else head) + "…")
                rest = ""
                truncated = true
                break
            }
            val cut = smartCut(rest, limit)
            lines.add(rest.substring(0, cut).trimEnd())
            rest = rest.substring(cut).trimStart()
        }
        if (rest.isNotEmpty()) truncated = true
        return WrappedSubtitle(lines.filter { it.isNotEmpty() }, truncated)
    }

    /** [limit] 자 이하에서 자를 위치 — 공백이 뒤쪽 절반 안에 있으면 그 공백에서, 아니면 [limit]. */
    private fun smartCut(s: String, limit: Int): Int {
        val max = limit.coerceAtMost(s.length)
        if (max <= 0) return 0
        if (s.length <= max) return s.length
        // 다음 글자가 공백이면 그냥 거기서 자른다
        if (s[max] == ' ') return max
        val window = s.substring(0, max)
        val space = window.lastIndexOf(' ')
        if (space >= max / 2 && space > 0) return space
        return max
    }
}
