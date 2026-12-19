package com.balni.yttranslate.shared.audio

import kotlin.math.sqrt

/** 한 청크의 소리 분석 결과 */
data class VadResult(
    val rms: Double,
    val peak: Int,
    /** 0 인 샘플의 비율 (0.0 ~ 1.0) */
    val zeroRatio: Double,
    /** 사람 말소리로 볼 만큼 충분한 크기인가 */
    val isSpeech: Boolean,
    /** 전부 0 에 가까운 디지털 무음인가 — DRM·캡처 차단이면 이 상태가 계속된다 */
    val isDigitalSilence: Boolean
)

/**
 * 간단한 VAD(음성 활동 감지) — 무음 청크는 번역 API 로 보내지 않아 호출을 아낀다.
 *
 * · RMS(제곱평균제곱근) 가 [SPEECH_RMS_THRESHOLD] 이상이면 말소리로 본다.
 * · 샘플이 거의 전부 0 이면 [isDigitalSilence] — 유튜브 DRM 영상이거나 소리가 없을 때
 *   `AudioPlaybackCapture` 가 0 만 돌려주는 경우다.
 */
object VadGate {

    /** 16-bit PCM(±32768) 기준 — 보통 말소리 RMS 800~5000, 조용한 방 바닥 소음 10~80 */
    const val SPEECH_RMS_THRESHOLD = 220.0

    /**
     * v1.1 마이크 듣기용 임계값 — 마이크는 주변 소음(방 냉장고·에어컨·발자국)이 섞여
     * 바닥 소음이 100~400 RMS 까지 올라간다. 그보다 위(스피커로 듣는 말소리·영상 소리)만 말소리로 본다.
     */
    const val MIC_SPEECH_RMS_THRESHOLD = 520.0

    /** 입력 소스에 맞는 말소리 임계값 */
    fun speechThresholdFor(source: AudioInputSource): Double = when (source) {
        AudioInputSource.MIC -> MIC_SPEECH_RMS_THRESHOLD
        AudioInputSource.INTERNAL -> SPEECH_RMS_THRESHOLD
    }

    /** 이 비율 이상이 0 이면 디지털 무음으로 본다 */
    const val ZERO_RATIO_DIGITAL = 0.999

    fun analyze(
        samples: ShortArray,
        offset: Int = 0,
        count: Int = samples.size - offset,
        speechThreshold: Double = SPEECH_RMS_THRESHOLD
    ): VadResult {
        if (count <= 0) return VadResult(0.0, 0, 1.0, isSpeech = false, isDigitalSilence = true)
        var sumSq = 0.0
        var peak = 0
        var zeros = 0
        val end = (offset + count).coerceAtMost(samples.size)
        var n = 0
        for (i in offset until end) {
            val v = samples[i].toInt()
            sumSq += v.toDouble() * v
            val a = if (v < 0) -v else v
            if (a > peak) peak = a
            if (a == 0) zeros++
            n++
        }
        if (n == 0) return VadResult(0.0, 0, 1.0, isSpeech = false, isDigitalSilence = true)
        val rms = sqrt(sumSq / n)
        val zeroRatio = zeros.toDouble() / n
        val digital = zeroRatio >= ZERO_RATIO_DIGITAL
        return VadResult(
            rms = rms,
            peak = peak,
            zeroRatio = zeroRatio,
            isSpeech = !digital && rms >= speechThreshold,
            isDigitalSilence = digital
        )
    }

    /** 0..100 표시용 소리 크기 */
    fun levelPercent(rms: Double): Int =
        ((rms / 6000.0) * 100.0).toInt().coerceIn(0, 100)
}

enum class CaptureState {
    /** 아직 소리를 받은 적 없음 */
    WAITING_SPEECH,
    /** 말소리가 들림 */
    LISTENING,
    /** 연속으로 0 샘플만 들어옴 — DRM·캡처 차단이거나 소리가 없음 */
    CAPTURE_BLOCKED
}

data class WatchUpdate(
    val previous: CaptureState,
    val current: CaptureState,
    val changed: Boolean,
    val consecutiveZeroChunks: Int
)

/**
 * 연속 무음/0 샘플을 세어 캡처 차단(DRM 등) 상태를 판단한다.
 *
 * · 디지털 무음(전부 0) 청크가 `blockedAfterChunks` 개 연속이면 [CaptureState.CAPTURE_BLOCKED].
 *   기본은 10초 분량(2초 청크 × 5개)이다.
 * · 말소리가 다시 들리거나 0 이 아닌 소리가 들어오면 차단 상태에서 벗어난다.
 */
class CaptureWatch(
    val chunkMs: Int = AudioSpec.CHUNK_INTERVAL_DEFAULT_MS,
    val blockedAfterMs: Int = DEFAULT_BLOCKED_AFTER_MS
) {
    val blockedAfterChunks: Int =
        ((blockedAfterMs + chunkMs - 1) / chunkMs).coerceAtLeast(1)

    var state: CaptureState = CaptureState.WAITING_SPEECH
        private set
    var consecutiveZeroChunks: Int = 0
        private set
    var consecutiveSilentChunks: Int = 0
        private set
    var speechChunks: Int = 0
        private set

    fun onChunk(vad: VadResult): WatchUpdate {
        val prev = state
        when {
            vad.isSpeech -> {
                speechChunks++
                consecutiveZeroChunks = 0
                consecutiveSilentChunks = 0
                state = CaptureState.LISTENING
            }
            vad.isDigitalSilence -> {
                consecutiveZeroChunks++
                consecutiveSilentChunks++
                state = if (consecutiveZeroChunks >= blockedAfterChunks) {
                    CaptureState.CAPTURE_BLOCKED
                } else {
                    CaptureState.WAITING_SPEECH
                }
            }
            else -> {
                // 0 이 아닌 작은 소리 — 바닥 소음·음악 반주 등
                consecutiveZeroChunks = 0
                consecutiveSilentChunks++
                state = CaptureState.WAITING_SPEECH
            }
        }
        return WatchUpdate(
            previous = prev,
            current = state,
            changed = prev != state,
            consecutiveZeroChunks = consecutiveZeroChunks
        )
    }

    fun reset() {
        state = CaptureState.WAITING_SPEECH
        consecutiveZeroChunks = 0
        consecutiveSilentChunks = 0
        speechChunks = 0
    }

    companion object {
        /** 0 샘플이 이만큼(ms) 이어지면 캡처 차단으로 안내한다 */
        const val DEFAULT_BLOCKED_AFTER_MS = 10_000

        fun forChunkMs(chunkMs: Int, blockedAfterMs: Int = DEFAULT_BLOCKED_AFTER_MS): CaptureWatch =
            CaptureWatch(chunkMs.coerceAtLeast(1), blockedAfterMs)
    }
}
