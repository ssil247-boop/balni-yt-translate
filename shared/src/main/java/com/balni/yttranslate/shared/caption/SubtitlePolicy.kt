package com.balni.yttranslate.shared.caption

import com.balni.yttranslate.shared.audio.AudioSpec
import com.balni.yttranslate.shared.text.LanguageBadge
import com.balni.yttranslate.shared.text.SubtitleFormatter
import com.balni.yttranslate.shared.text.WrappedSubtitle

/** 안경 상단 자막 글자 크기 — HUD 480px 폭 기준 픽셀 크기 */
enum class SubtitleFontSize(val key: String, val label: String, val glyphPx: Float) {
    SMALL("small", "소", 24f),
    MEDIUM("medium", "중", 30f),
    LARGE("large", "대", 36f);

    companion object {
        fun fromKey(key: String?): SubtitleFontSize =
            values().firstOrNull { it.key == key?.trim()?.lowercase() } ?: MEDIUM
    }
}

/** 자막 표시 설정 — 기본값은 "깔끔단순" (중간 크기 · 2줄 · 5초 · 원문·뱃지 표시 · 2초 청크) */
data class SubtitleOptions(
    val fontSize: SubtitleFontSize = SubtitleFontSize.MEDIUM,
    val maxLines: Int = 2,
    val durationMs: Long = SubtitleDisplayPolicy.DEFAULT_DURATION_MS,
    val showOriginal: Boolean = true,
    val showBadge: Boolean = true,
    val chunkIntervalMs: Int = AudioSpec.CHUNK_INTERVAL_DEFAULT_MS
) {
    fun normalized(): SubtitleOptions = SubtitleOptions(
        fontSize = fontSize,
        maxLines = SubtitleDisplayPolicy.normalizeLines(maxLines),
        durationMs = SubtitleDisplayPolicy.normalizeDuration(durationMs),
        showOriginal = showOriginal,
        showBadge = showBadge,
        chunkIntervalMs = AudioSpec.normalizeChunkInterval(chunkIntervalMs)
    )
}

/**
 * 자막 표시 정책 — 유지 시간(3/5/8초), 줄 수(1/2), 글자 크기(소/중/대), HUD 상단 영역.
 * 안경 화면은 **위쪽 30% 안에만** 자막을 그리고 중앙·하단은 비워 둔다.
 */
object SubtitleDisplayPolicy {

    val DURATION_OPTIONS_MS: List<Long> = listOf(3000L, 5000L, 8000L)
    const val DEFAULT_DURATION_MS = 5000L

    val LINE_OPTIONS: List<Int> = listOf(1, 2)

    const val HUD_WIDTH = 480
    const val HUD_HEIGHT = 640
    const val HUD_HORIZONTAL_PADDING = 16

    /** 안경 화면에서 자막을 그리는 영역 — 화면 높이의 30% (640 → 192px) */
    const val TOP_REGION_RATIO = 0.30f

    /**
     * v1.1 — 내부 소리 모드에서 연속 0 샘플이 이어질 때.
     * 유튜브 앱처럼 `AudioPlaybackCapture` 를 막아 둔 앱은 0 샘플만 들어오므로 Chrome 브라우저 또는 1탭 마이크 전환을 안내한다.
     */
    const val CAPTURE_BLOCKED_MESSAGE =
        "⚠ 캡처 차단 — 0 샘플이 계속돼요. DRM 영상은 자막을 읽을 수 없어요. Chrome 브라우저에서 재생하거나 '마이크' 모드로 전환하세요"

    /** 화면에 함께 띄우는 짧은 안내 (1탭 전환 버튼 위 설명) */
    const val CAPTURE_BLOCKED_SHORT_HINT = "Chrome 브라우저에서 재생하거나 '마이크' 모드로 전환하세요"

    /** v1.1 — 마이크 듣기 모드에서 0 샘플(마이크 무음)이 이어질 때. DRM 이 아니라 마이크 확인 안내 */
    const val MIC_NO_SIGNAL_MESSAGE =
        "⚠ 마이크에 소리가 들어오지 않아요 — 스피커 볼륨을 올리고 마이크를 가리지 않았는지 확인해 주세요"

    const val CAPTURE_RECOVERED_MESSAGE = "소리가 다시 들어와 번역을 이어갑니다"
    const val MIC_RECOVERED_MESSAGE = "다시 소리가 들어와 번역을 이어갑니다"

    fun normalizeDuration(ms: Long): Long = if (ms in DURATION_OPTIONS_MS) ms else DEFAULT_DURATION_MS

    fun durationLabel(ms: Long): String = "${normalizeDuration(ms) / 1000}초"

    fun normalizeLines(n: Int): Int = if (n in LINE_OPTIONS) n else 2

    fun linesLabel(n: Int): String = "${normalizeLines(n)}줄"

    /** 메인 요약 1줄에 쓰는 지연 안내 — 청크 간격별 */
    fun latencyLabel(chunkIntervalMs: Int): String = when (AudioSpec.normalizeChunkInterval(chunkIntervalMs)) {
        1500 -> "약 1~2초"
        3000 -> "약 2.5~4초"
        else -> "약 1.5~3초"
    }

    /** 메인 본문 요약 1줄 — `감지: 자동 · 안경 상단 자막 · 지연 약 1.5~3초` */
    fun summaryLine(options: SubtitleOptions): String {
        val o = options.normalized()
        return "감지: 자동 · 안경 상단 자막 · 지연 ${latencyLabel(o.chunkIntervalMs)}"
    }

    fun topRegionBottom(height: Int): Float = height * TOP_REGION_RATIO

    /** HUD 480px 폭 기준 한 줄 글자 수 */
    fun maxCharsPerLine(fontSize: SubtitleFontSize, width: Int = HUD_WIDTH): Int {
        val scale = width.toFloat() / HUD_WIDTH
        return SubtitleFormatter.maxCharsPerLine(
            widthPx = width,
            fontSizePx = fontSize.glyphPx * scale,
            horizontalPaddingPx = (HUD_HORIZONTAL_PADDING * scale).toInt()
        )
    }

    /** 한국어 번역문을 설정(글자 크기·줄 수)에 맞춰 줄바꿈한다. */
    fun format(korean: String, options: SubtitleOptions): WrappedSubtitle {
        val o = options.normalized()
        return SubtitleFormatter.wrap(korean, maxCharsPerLine(o.fontSize), o.maxLines)
    }

    fun isValidDuration(ms: Long): Boolean = ms in DURATION_OPTIONS_MS
}

/** 번역 한 건이 끝나 안경·폰에 보여 줄 자막 */
data class SubtitleItem(
    val id: String,
    /** 줄바꿈(\n)까지 끝난 한국어 자막 */
    val korean: String,
    val lines: List<String>,
    val original: String = "",
    val langCode: String = "",
    val badge: String = "",
    val createdAtMs: Long = 0L,
    val durationMs: Long = SubtitleDisplayPolicy.DEFAULT_DURATION_MS,
    val engineId: String = "gemini"
) {
    val expiresAtMs: Long get() = createdAtMs + durationMs
    fun isExpired(nowMs: Long): Boolean = nowMs >= expiresAtMs

    /** 폰 미리보기 카드에 쓰는 한 줄 요약 */
    val oneLine: String get() = korean.replace('\n', ' ')

    /** 안경으로 보낼 때 쓰는 ISO 코드 (뱃지가 없어도 langCode 로 계산) */
    val normalizedLang: String get() = if (langCode.isNotBlank()) langCode else LanguageBadge.normalize(badge)
}
