package com.balni.yttranslate.shared.audio

/**
 * 유튜브영상번역 — 폰 내부 재생 소리(`AudioPlaybackCapture`)를 읽는 규격.
 *
 * · 16 kHz · 모노 · 16-bit PCM (little-endian) — 음성 번역에 충분하고 데이터가 작다(1초 = 32 KB).
 * · `MediaProjection` + `AudioPlaybackCapture` 로 `USAGE_MEDIA`(유튜브 등) 만 읽는다.
 * · 청크 간격은 설정에서 1.5 / 2.0 / 3.0 초 중 고른다(기본 2.0초).
 */
object AudioSpec {

    const val SAMPLE_RATE = 16000
    const val CHANNEL_COUNT = 1
    const val ENCODING_NAME = "PCM_16BIT"
    const val BYTES_PER_SAMPLE = 2

    const val CHUNK_INTERVAL_DEFAULT_MS = 2000
    val CHUNK_INTERVAL_OPTIONS_MS: List<Int> = listOf(1500, 2000, 3000)

    /** 청크 간격을 허용 범위의 값으로 다듬는다 — 목록에 없으면 기본 2.0초 */
    fun normalizeChunkInterval(ms: Int): Int =
        if (ms in CHUNK_INTERVAL_OPTIONS_MS) ms else CHUNK_INTERVAL_DEFAULT_MS

    fun chunkIntervalLabel(ms: Int): String {
        val v = normalizeChunkInterval(ms)
        return when (v) {
            1500 -> "1.5초"
            3000 -> "3.0초"
            else -> "2.0초"
        }
    }

    fun samplesPerChunk(chunkMs: Int, sampleRate: Int = SAMPLE_RATE): Int =
        (sampleRate.toLong() * chunkMs / 1000L).toInt().coerceAtLeast(1)

    /** ShortArray PCM → little-endian 바이트 (WAV·BLOB 전송용) */
    fun pcmToLittleEndian(samples: ShortArray, offset: Int = 0, count: Int = samples.size - offset): ByteArray {
        val out = ByteArray(count * BYTES_PER_SAMPLE)
        for (i in 0 until count) {
            val v = samples[offset + i].toInt()
            out[i * 2] = (v and 0xFF).toByte()
            out[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
        }
        return out
    }

    fun littleEndianToPcm(bytes: ByteArray): ShortArray {
        val n = bytes.size / BYTES_PER_SAMPLE
        val out = ShortArray(n)
        for (i in 0 until n) {
            val lo = bytes[i * 2].toInt() and 0xFF
            val hi = bytes[i * 2 + 1].toInt()
            out[i] = ((hi shl 8) or lo).toShort()
        }
        return out
    }

    fun sampleCountMs(sampleCount: Int, sampleRate: Int = SAMPLE_RATE): Long =
        sampleCount.toLong() * 1000L / sampleRate
}
