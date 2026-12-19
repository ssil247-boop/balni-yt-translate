package com.balni.yttranslate.shared

import com.balni.yttranslate.shared.audio.AudioChunkSplitter
import com.balni.yttranslate.shared.audio.AudioSpec
import com.balni.yttranslate.shared.audio.CaptureState
import com.balni.yttranslate.shared.audio.CaptureWatch
import com.balni.yttranslate.shared.audio.PcmChunk
import com.balni.yttranslate.shared.audio.VadGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 16kHz 모노 PCM 청크 분할 · VAD(무음) · 연속 0 샘플(DRM/캡처 차단) 감지 검증 */
class AudioPipelineTest {

    private fun tone(count: Int, amplitude: Int = 3000): ShortArray {
        // 100Hz 사인파 비슷한 값 — RMS ≈ amplitude / √2
        val out = ShortArray(count)
        for (i in 0 until count) {
            val v = if ((i / 40) % 2 == 0) amplitude else -amplitude
            out[i] = v.toShort()
        }
        return out
    }

    private fun silence(count: Int): ShortArray = ShortArray(count)

    @Test
    fun `2초_청크_간격은_16000Hz에서_32000샘플이고_조각을_이어붙여_나눈다`() {
        val splitter = AudioChunkSplitter(AudioSpec.SAMPLE_RATE, 2000)
        assertEquals(32000, splitter.samplesPerChunk)

        // 100ms (1600 샘플) 조각을 20번 넣으면 정확히 2초 청크 하나
        var emitted = emptyList<PcmChunk>()
        repeat(19) {
            emitted = splitter.push(tone(1600))
            assertTrue("19조각까지는 아직 안 찼다", emitted.isEmpty())
        }
        emitted = splitter.push(tone(1600))
        assertEquals(1, emitted.size)
        val chunk = emitted[0]
        assertEquals(0, chunk.seq)
        assertEquals(32000, chunk.sampleCount)
        assertEquals(0L, chunk.startMs)
        assertTrue(chunk.isFull)
        assertEquals(2000L, chunk.endMs)
        assertEquals(0, splitter.pendingSamples)
    }

    @Test
    fun `여러_청크가_연속으로_나오고_seq와_시작시각이_맞는다`() {
        val splitter = AudioChunkSplitter(AudioSpec.SAMPLE_RATE, 1500) // 24000 샘플
        val big = tone(24000 * 2 + 8000) // 500ms 꼬리(400ms 이상)
        val chunks = splitter.push(big)
        assertEquals(2, chunks.size)
        assertEquals(listOf(0, 1), chunks.map { it.seq })
        assertEquals(listOf(0L, 1500L), chunks.map { it.startMs })
        assertEquals(8000, splitter.pendingSamples)

        // 400ms(6400) 이상 꼬리는 flush 로 내보낸다
        val tail = splitter.flush()
        assertNotNull(tail)
        assertEquals(2, tail!!.seq)
        assertEquals(8000, tail.sampleCount)
        assertEquals(3000L, tail.startMs)
    }

    @Test
    fun `너무_짧은_꼬리는_flush에서_버린다`() {
        val splitter = AudioChunkSplitter(AudioSpec.SAMPLE_RATE, 2000)
        splitter.push(tone(1000)) // 62.5ms — 400ms 미만
        assertNull(splitter.flush())
        assertEquals(0, splitter.pendingSamples)
    }

    @Test
    fun `청크_간격_옵션은_1_5_2_0_3_0초이고_다른_값은_2초로_다듬는다`() {
        assertEquals(listOf(1500, 2000, 3000), AudioSpec.CHUNK_INTERVAL_OPTIONS_MS)
        assertEquals(1500, AudioSpec.normalizeChunkInterval(1500))
        assertEquals(3000, AudioSpec.normalizeChunkInterval(3000))
        assertEquals(2000, AudioSpec.normalizeChunkInterval(999))
        assertEquals("1.5초", AudioSpec.chunkIntervalLabel(1500))
        assertEquals("2.0초", AudioSpec.chunkIntervalLabel(2000))
        assertEquals("3.0초", AudioSpec.chunkIntervalLabel(3000))
    }

    @Test
    fun `PCM_바이트_변환은_리틀엔디언으로_왕복한다`() {
        val samples = shortArrayOf(0, 1, -1, 32767, -32768, 12345)
        val bytes = AudioSpec.pcmToLittleEndian(samples)
        assertEquals(samples.size * 2, bytes.size)
        assertEquals(0x39.toByte(), bytes[10]) // 12345 = 0x3039 → low byte 0x39
        assertEquals(0x30.toByte(), bytes[11])
        val back = AudioSpec.littleEndianToPcm(bytes)
        assertTrue(samples.contentEquals(back))
    }

    @Test
    fun `VAD는_말소리는_통과시키고_무음과_작은_바닥소음은_건너뛴다`() {
        val speech = VadGate.analyze(tone(16000, amplitude = 3000))
        assertTrue(speech.isSpeech)
        assertFalse(speech.isDigitalSilence)
        assertTrue(speech.rms > VadGate.SPEECH_RMS_THRESHOLD)

        val zeros = VadGate.analyze(silence(16000))
        assertFalse(zeros.isSpeech)
        assertTrue(zeros.isDigitalSilence)
        assertEquals(1.0, zeros.zeroRatio, 0.0001)

        // 0 은 아니지만 아주 작은 바닥 소음 (±30) — 말소리 아님, 디지털 무음도 아님
        val noise = VadGate.analyze(tone(16000, amplitude = 30))
        assertFalse(noise.isSpeech)
        assertFalse(noise.isDigitalSilence)
    }

    @Test
    fun `연속_0_샘플이_10초_이어지면_캡처_차단으로_바뀌고_말소리가_들리면_풀린다`() {
        val watch = CaptureWatch.forChunkMs(2000) // 5청크 = 10초
        assertEquals(5, watch.blockedAfterChunks)
        val zero = VadGate.analyze(silence(32000))
        val speech = VadGate.analyze(tone(32000))

        repeat(4) { i ->
            val u = watch.onChunk(zero)
            assertEquals(CaptureState.WAITING_SPEECH, u.current)
            assertFalse("4청크(${i + 1})까지는 차단 아님", u.changed)
        }
        val blocked = watch.onChunk(zero)
        assertTrue(blocked.changed)
        assertEquals(CaptureState.CAPTURE_BLOCKED, blocked.current)
        assertEquals(CaptureState.CAPTURE_BLOCKED, watch.state)

        // 여전히 0 이면 다시 changed 되지 않는다(안내 한 번만)
        val again = watch.onChunk(zero)
        assertFalse(again.changed)

        // 말소리가 들리면 LISTENING 으로 복구
        val recovered = watch.onChunk(speech)
        assertTrue(recovered.changed)
        assertEquals(CaptureState.LISTENING, recovered.current)
        assertEquals(0, watch.consecutiveZeroChunks)
        assertEquals(1, watch.speechChunks)
    }

    @Test
    fun `0이_아닌_작은_소리가_끼면_0샘플_연속_카운트가_초기화된다`() {
        val watch = CaptureWatch.forChunkMs(2000)
        val zero = VadGate.analyze(silence(32000))
        val noise = VadGate.analyze(tone(32000, amplitude = 20))
        repeat(3) { watch.onChunk(zero) }
        assertEquals(3, watch.consecutiveZeroChunks)
        watch.onChunk(noise)
        assertEquals(0, watch.consecutiveZeroChunks)
        assertEquals(CaptureState.WAITING_SPEECH, watch.state)
        repeat(4) { watch.onChunk(zero) }
        assertEquals(CaptureState.WAITING_SPEECH, watch.state) // 다시 4개 — 아직 차단 아님
        watch.onChunk(zero)
        assertEquals(CaptureState.CAPTURE_BLOCKED, watch.state)
    }
}
