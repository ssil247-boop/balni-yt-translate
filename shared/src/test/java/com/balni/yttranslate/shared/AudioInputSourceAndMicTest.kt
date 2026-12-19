package com.balni.yttranslate.shared

import com.balni.yttranslate.shared.audio.AudioInputSource
import com.balni.yttranslate.shared.audio.PcmChunk
import com.balni.yttranslate.shared.audio.VadGate
import com.balni.yttranslate.shared.caption.PipelineEvent
import com.balni.yttranslate.shared.caption.SubtitleDisplayPolicy
import com.balni.yttranslate.shared.caption.SubtitleOptions
import com.balni.yttranslate.shared.caption.SubtitlePipeline
import com.balni.yttranslate.shared.caption.SubtitleTranslator
import com.balni.yttranslate.shared.engine.TranslationEngine
import com.balni.yttranslate.shared.engine.TranslationOutput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.1 — 입력 소스(`내부 소리` ↔ `마이크 듣기`) · 마이크 VAD 임계값 · 마이크 0 샘플 안내를 검증한다.
 */
class AudioInputSourceAndMicTest {

    private fun tone(count: Int, amplitude: Int = 3000): ShortArray {
        val out = ShortArray(count)
        for (i in 0 until count) out[i] = (if ((i / 40) % 2 == 0) amplitude else -amplitude).toShort()
        return out
    }

    private fun zeros(count: Int): ShortArray = ShortArray(count)

    private class FakeTranslator : SubtitleTranslator {
        val calls = ArrayList<PcmChunk>()
        override fun translate(chunk: PcmChunk): TranslationOutput? {
            calls.add(chunk)
            return TranslationOutput(
                langCode = "EN",
                original = "Hello everyone and welcome back",
                korean = "안녕하세요 여러분",
                engine = TranslationEngine.GEMINI
            )
        }
    }

    private fun eventsOfType(events: List<PipelineEvent>, clazz: Class<*>): List<PipelineEvent> =
        events.filter { clazz.isInstance(it) }

    // ── 입력 소스 값 ────────────────────────────────────────────────

    @Test
    fun `입력_소스_기본값은_내부_소리이고_mic_문자열로_마이크를_고른다`() {
        assertEquals(AudioInputSource.INTERNAL, AudioInputSource.fromKey(null))
        assertEquals(AudioInputSource.INTERNAL, AudioInputSource.fromKey(""))
        assertEquals(AudioInputSource.INTERNAL, AudioInputSource.fromKey("  "))
        assertEquals(AudioInputSource.INTERNAL, AudioInputSource.fromKey("internal"))
        assertEquals(AudioInputSource.INTERNAL, AudioInputSource.fromKey("bogus"))
        assertEquals(AudioInputSource.MIC, AudioInputSource.fromKey("mic"))
        assertEquals(AudioInputSource.MIC, AudioInputSource.fromKey("  MIC \n"))
        assertEquals(listOf("internal", "mic"), AudioInputSource.allKeys())
        assertEquals(2, AudioInputSource.values().size)
        assertEquals(AudioInputSource.INTERNAL, AudioInputSource.values()[0])
        assertEquals(AudioInputSource.MIC, AudioInputSource.values()[1])
    }

    @Test
    fun `칩_글자와_이름과_안내_문구가_소스별로_다르다`() {
        assertEquals("내부 소리", AudioInputSource.INTERNAL.label)
        assertEquals("내부 소리", AudioInputSource.INTERNAL.chipLabel)
        assertEquals("마이크 듣기", AudioInputSource.MIC.label)
        assertEquals("마이크", AudioInputSource.MIC.chipLabel)
        assertTrue(AudioInputSource.MIC.listeningText.contains("스피커"))
        assertTrue(AudioInputSource.MIC.listeningText.contains("정상 음량"))
        assertTrue(AudioInputSource.INTERNAL.listeningText.contains("유튜브를 재생"))
    }

    // ── 마이크 VAD 임계값 ─────────────────────────────────────────

    @Test
    fun `마이크_VAD_임계값은_주변_소음보다_높아_작은_소리는_말소리로_보지_않는다`() {
        assertEquals(VadGate.SPEECH_RMS_THRESHOLD, VadGate.speechThresholdFor(AudioInputSource.INTERNAL), 0.0001)
        assertEquals(VadGate.MIC_SPEECH_RMS_THRESHOLD, VadGate.speechThresholdFor(AudioInputSource.MIC), 0.0001)
        assertTrue(VadGate.MIC_SPEECH_RMS_THRESHOLD > VadGate.SPEECH_RMS_THRESHOLD)

        // 진폭 300 사각파 → RMS 300 : 내부 소리 기준으로는 말소리, 마이크 기준(주변 소음)으로는 아님
        val noise = tone(32000, amplitude = 300)
        assertTrue(VadGate.analyze(noise).isSpeech)
        assertFalse(VadGate.analyze(noise, speechThreshold = VadGate.MIC_SPEECH_RMS_THRESHOLD).isSpeech)

        // 진폭 3000 (스피커로 듣는 말소리·영상 소리) → 마이크 기준으로도 말소리
        val loud = tone(32000, amplitude = 3000)
        assertTrue(VadGate.analyze(loud, speechThreshold = VadGate.MIC_SPEECH_RMS_THRESHOLD).isSpeech)
        // 기본 인자(analyze(samples))는 v1.0 내부 소리 기준을 유지한다
        assertTrue(VadGate.analyze(loud).isSpeech)
    }

    // ── 파이프라인: 마이크 듣기 ────────────────────────────────────

    @Test
    fun `마이크_듣기에서_연속_0샘플은_DRM_대신_마이크_무음_안내를_낸다`() {
        val fake = FakeTranslator()
        val pipeline = SubtitlePipeline(
            fake, SubtitleOptions(chunkIntervalMs = 2000), inputSource = AudioInputSource.MIC
        )
        var blockedEvents = 0
        var blockedAt = -1
        var message = ""
        for (i in 1..7) {
            val ev = pipeline.push(zeros(32000))
            val b = eventsOfType(ev, PipelineEvent.CaptureBlocked::class.java)
            if (b.isNotEmpty()) {
                blockedEvents += b.size
                if (blockedAt < 0) blockedAt = i
                message = (b[0] as PipelineEvent.CaptureBlocked).message
            }
        }
        assertEquals(1, blockedEvents)
        assertEquals(5, blockedAt)
        assertTrue(pipeline.blocked)
        assertEquals(SubtitleDisplayPolicy.MIC_NO_SIGNAL_MESSAGE, message)
        assertTrue(message.contains("마이크"))
        assertFalse("마이크 무음은 DRM 이 아니다", message.contains("DRM"))
        assertTrue(fake.calls.isEmpty())

        val recovered = pipeline.push(tone(32000))
        val rec = eventsOfType(recovered, PipelineEvent.CaptureRecovered::class.java)
        assertEquals(1, rec.size)
        assertEquals(SubtitleDisplayPolicy.MIC_RECOVERED_MESSAGE, (rec[0] as PipelineEvent.CaptureRecovered).message)
        assertFalse(pipeline.blocked)
        assertEquals(1, fake.calls.size)
    }

    @Test
    fun `내부_소리_0샘플_안내는_Chrome_브라우저와_마이크_전환을_알려준다`() {
        val fake = FakeTranslator()
        val pipeline = SubtitlePipeline(fake, SubtitleOptions(chunkIntervalMs = 2000))
        assertEquals(AudioInputSource.INTERNAL, pipeline.inputSource)
        var message = ""
        for (i in 1..5) {
            val ev = pipeline.push(zeros(32000))
            eventsOfType(ev, PipelineEvent.CaptureBlocked::class.java).forEach {
                message = (it as PipelineEvent.CaptureBlocked).message
            }
        }
        assertEquals(SubtitleDisplayPolicy.CAPTURE_BLOCKED_MESSAGE, message)
        assertTrue(message.contains("캡처 차단"))
        assertTrue(message.contains("DRM"))
        assertTrue(message.contains("Chrome 브라우저"))
        assertTrue(message.contains("'마이크' 모드로 전환"))
        assertTrue(SubtitleDisplayPolicy.CAPTURE_BLOCKED_SHORT_HINT.contains("Chrome 브라우저"))
        assertTrue(SubtitleDisplayPolicy.CAPTURE_BLOCKED_SHORT_HINT.contains("마이크"))
    }

    @Test
    fun `마이크_듣기는_작은_주변_소음은_건너뛰고_큰_소리만_번역한다`() {
        val fake = FakeTranslator()
        val pipeline = SubtitlePipeline(
            fake, SubtitleOptions(chunkIntervalMs = 2000), inputSource = AudioInputSource.MIC
        )
        // 진폭 300 — 마이크 기준으로는 주변 소음이라 번역하지 않는다
        val quiet = pipeline.push(tone(32000, amplitude = 300))
        assertEquals(1, eventsOfType(quiet, PipelineEvent.SkippedSilence::class.java).size)
        assertTrue(fake.calls.isEmpty())
        // 진폭 3000 — 말소리로 보고 번역한다
        val loud = pipeline.push(tone(32000, amplitude = 3000))
        assertEquals(1, eventsOfType(loud, PipelineEvent.Subtitle::class.java).size)
        assertEquals(1, fake.calls.size)
    }
}
