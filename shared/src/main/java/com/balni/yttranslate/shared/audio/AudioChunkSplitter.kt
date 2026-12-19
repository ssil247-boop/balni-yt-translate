package com.balni.yttranslate.shared.audio

/** PCM 16kHz 모노의 한 덩어리(청크). [startMs] 는 캡처 시작부터의 위치. */
class PcmChunk(
    val seq: Int,
    val samples: ShortArray,
    val startMs: Long,
    val chunkMs: Int
) {
    val sampleCount: Int get() = samples.size
    val isFull: Boolean get() = sampleCount >= AudioSpec.samplesPerChunk(chunkMs)
    val endMs: Long get() = startMs + AudioSpec.sampleCountMs(sampleCount)

    fun toLittleEndian(): ByteArray = AudioSpec.pcmToLittleEndian(samples)
}

/**
 * PCM 스트림을 일정 길이(청크 간격)의 덩어리로 나눈다.
 *
 * · `AudioRecord.read` 가 100ms 씩 돌려주는 조각을 그대로 넣어도 청크 크기에 맞춰 이어 붙인다.
 * · 가득 차면 [PcmChunk] 로 꺼내 주고, 남은 샘플은 다음 호출로 이어진다.
 * · 중지할 때 [flush] 로 꼬리를 내보낸다 — 400ms 보다 짧은 꼬리는 버린다.
 */
class AudioChunkSplitter(
    val sampleRate: Int = AudioSpec.SAMPLE_RATE,
    val chunkMs: Int = AudioSpec.CHUNK_INTERVAL_DEFAULT_MS
) {
    private val perChunk: Int = AudioSpec.samplesPerChunk(chunkMs, sampleRate)
    private var buffer = ShortArray(perChunk)
    private var filled = 0
    private var seq = 0
    private var emittedSamples = 0L

    val samplesPerChunk: Int get() = perChunk
    val pendingSamples: Int get() = filled
    val emittedChunkCount: Int get() = seq

    fun push(samples: ShortArray, offset: Int = 0, count: Int = samples.size - offset): List<PcmChunk> {
        val out = ArrayList<PcmChunk>()
        if (count <= 0) return out
        var i = offset
        val end = (offset + count).coerceAtMost(samples.size)
        while (i < end) {
            val need = perChunk - filled
            val take = minOf(need, end - i)
            System.arraycopy(samples, i, buffer, filled, take)
            filled += take
            i += take
            if (filled == perChunk) out.add(emit())
        }
        return out
    }

    /** 남은 샘플을 꼬리 청크로 내보낸다. 너무 짧으면 버리고 null. */
    fun flush(): PcmChunk? {
        if (filled < minFlushSamples()) {
            filled = 0
            return null
        }
        return emit()
    }

    fun reset() {
        filled = 0
        seq = 0
        emittedSamples = 0L
        buffer = ShortArray(perChunk)
    }

    private fun emit(): PcmChunk {
        val samples = buffer.copyOf(filled)
        val startMs = emittedSamples * 1000L / sampleRate
        val chunk = PcmChunk(seq = seq++, samples = samples, startMs = startMs, chunkMs = chunkMs)
        emittedSamples += filled
        filled = 0
        return chunk
    }

    private fun minFlushSamples(): Int =
        (sampleRate.toLong() * MIN_FLUSH_MS / 1000L).toInt().coerceAtMost(perChunk).coerceAtLeast(1)

    companion object {
        const val MIN_FLUSH_MS = 400
    }
}
