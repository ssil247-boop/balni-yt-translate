package com.balni.yttranslate.shared

import com.balni.yttranslate.shared.audio.AudioSpec
import com.balni.yttranslate.shared.audio.PcmChunk
import com.balni.yttranslate.shared.caption.PipelineEvent
import com.balni.yttranslate.shared.caption.SubtitleFontSize
import com.balni.yttranslate.shared.caption.SubtitleOptions
import com.balni.yttranslate.shared.caption.SubtitlePipeline
import com.balni.yttranslate.shared.caption.SubtitleTranslator
import com.balni.yttranslate.shared.engine.EngineErrorKind
import com.balni.yttranslate.shared.engine.EngineErrorPolicy
import com.balni.yttranslate.shared.engine.TranslationEngine
import com.balni.yttranslate.shared.engine.TranslationOutput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 소리 캡처 → 청크 → VAD → 번역 → 자막 줄바꿈의 전체 시나리오를 가짜 번역기로 시뮬레이션한다.
 * (무음 스킵 · DRM/캡처 차단·복구 · 오류 안내 · 긴 자막 줄바꿈 · 설정 변경)
 */
class SubtitlePipelineTest {

    private fun tone(count: Int, amplitude: Int = 3000): ShortArray {
        val out = ShortArray(count)
        for (i in 0 until count) out[i] = (if ((i / 40) % 2 == 0) amplitude else -amplitude).toShort()
        return out
    }

    private fun zeros(count: Int): ShortArray = ShortArray(count)

    private class FakeTranslator(var output: TranslationOutput? = TranslationOutput(
        langCode = "EN", original = "Hello everyone and welcome back", korean = "안녕하세요 여러분", engine = TranslationEngine.GEMINI
    )) : SubtitleTranslator {
        val calls = ArrayList<PcmChunk>()
        var error: Exception? = null
        override fun translate(chunk: PcmChunk): TranslationOutput? {
            calls.add(chunk)
            error?.let { throw it }
            return output
        }
    }

    private fun eventsOfType(events: List<PipelineEvent>, clazz: Class<*>): List<PipelineEvent> =
        events.filter { clazz.isInstance(it) }

    @Test
    fun `무음_청크는_번역_API를_부르지_않고_말소리_청크만_자막으로_만든다`() {
        val fake = FakeTranslator()
        var now = 1_000_000L
        val pipeline = SubtitlePipeline(fake, SubtitleOptions(), clock = { now })

        val silent = pipeline.push(zeros(32000))
        assertEquals(1, eventsOfType(silent, PipelineEvent.SkippedSilence::class.java).size)
        assertTrue(fake.calls.isEmpty())
        assertEquals(1, pipeline.skippedSilence)
        assertEquals(0, pipeline.translatedCount)

        now = 1_002_000L
        val speech = pipeline.push(tone(32000))
        val subs = eventsOfType(speech, PipelineEvent.Subtitle::class.java).map { it as PipelineEvent.Subtitle }
        assertEquals(1, subs.size)
        assertEquals(1, fake.calls.size)
        val item = subs[0].item
        assertEquals("안녕하세요 여러분", item.korean)
        assertEquals("EN", item.langCode)
        assertEquals("[EN]", item.badge)
        assertEquals("Hello everyone and welcome back", item.original)
        assertEquals(1_002_000L, item.createdAtMs)
        assertEquals(5000L, item.durationMs)
        assertEquals(1, pipeline.translatedCount)
        assertEquals(1, pipeline.speechChunks)
        assertEquals(2, pipeline.chunksSeen)
    }

    @Test
    fun `번역기가_null이나_빈_결과를_주면_NoSpeech로_자막을_만들지_않는다`() {
        val fake = FakeTranslator(output = null)
        val pipeline = SubtitlePipeline(fake, SubtitleOptions())
        val events = pipeline.push(tone(32000))
        assertEquals(1, eventsOfType(events, PipelineEvent.NoSpeech::class.java).size)
        assertTrue(eventsOfType(events, PipelineEvent.Subtitle::class.java).isEmpty())

        fake.output = TranslationOutput(langCode = "EN", korean = "")
        val events2 = SubtitlePipeline(fake, SubtitleOptions()).push(tone(32000))
        assertEquals(1, eventsOfType(events2, PipelineEvent.NoSpeech::class.java).size)
    }

    @Test
    fun `번역_실패는_TranslateFailed로_안내_문구를_싣는다`() {
        val fake = FakeTranslator()
        fake.error = EngineErrorPolicy.forHttp(429, TranslationEngine.GEMINI, "quota")
        val pipeline = SubtitlePipeline(fake, SubtitleOptions())
        val events = pipeline.push(tone(32000))
        val fails = eventsOfType(events, PipelineEvent.TranslateFailed::class.java).map { it as PipelineEvent.TranslateFailed }
        assertEquals(1, fails.size)
        assertEquals(EngineErrorKind.RATE_LIMIT.name, fails[0].kind)
        assertTrue(fails[0].message.contains("무료 한도"))
        assertTrue(eventsOfType(events, PipelineEvent.Subtitle::class.java).isEmpty())
        assertEquals(0, pipeline.translatedCount)
    }

    @Test
    fun `연속_0_샘플_5청크_10초면_캡처_차단_안내가_한_번_나오고_말소리에서_복구된다`() {
        val fake = FakeTranslator()
        val pipeline = SubtitlePipeline(fake, SubtitleOptions(chunkIntervalMs = 2000))
        var blockedEvents = 0
        var blockedAt = -1
        for (i in 1..7) {
            val ev = pipeline.push(zeros(32000))
            val b = eventsOfType(ev, PipelineEvent.CaptureBlocked::class.java)
            if (b.isNotEmpty()) {
                blockedEvents += b.size
                if (blockedAt < 0) blockedAt = i
                val msg = (b[0] as PipelineEvent.CaptureBlocked).message
                assertTrue(msg.contains("캡처 차단"))
                assertTrue(msg.contains("DRM"))
            }
        }
        assertEquals(1, blockedEvents) // 안내는 한 번만
        assertEquals(5, blockedAt) // 5청크 = 10초
        assertTrue(pipeline.blocked)
        assertTrue(fake.calls.isEmpty()) // 차단 중에도 번역 호출 없음

        val recovered = pipeline.push(tone(32000))
        val rec = eventsOfType(recovered, PipelineEvent.CaptureRecovered::class.java)
        assertEquals(1, rec.size)
        assertFalse(pipeline.blocked)
        // 복구된 그 청크도 말소리라 자막이 나온다
        assertEquals(1, eventsOfType(recovered, PipelineEvent.Subtitle::class.java).size)
        assertEquals(1, fake.calls.size)
    }

    @Test
    fun `긴_한국어_번역은_설정_줄수와_글자수에_맞춰_줄바꿈하고_말줄임한다`() {
        val fake = FakeTranslator(
            output = TranslationOutput(
                langCode = "JA",
                original = "今日はとても良い天気ですね、皆さんこんにちは",
                korean = "오늘은 정말 날씨가 좋네요 여러분 안녕하세요 그리고 오늘 영상에서는 아주 중요한 이야기를 해 보겠습니다",
                engine = TranslationEngine.GEMINI
            )
        )
        val pipeline = SubtitlePipeline(fake, SubtitleOptions(fontSize = SubtitleFontSize.MEDIUM, maxLines = 2))
        val ev = pipeline.push(tone(32000))
        val item = (ev.first { it is PipelineEvent.Subtitle } as PipelineEvent.Subtitle).item
        assertEquals(2, item.lines.size)
        assertTrue(item.korean.contains("\n"))
        item.lines.forEach { assertTrue("줄 길이 ${it.length} <= 14: $it", it.length <= 14) }
        assertTrue(item.lines.last().endsWith("…"))
        assertEquals("[JA]", item.badge)

        // 1줄 설정이면 한 줄 + 말줄임
        val one = SubtitlePipeline(fake, SubtitleOptions(maxLines = 1)).push(tone(32000))
        val oneItem = (one.first { it is PipelineEvent.Subtitle } as PipelineEvent.Subtitle).item
        assertEquals(1, oneItem.lines.size)
        assertTrue(oneItem.lines[0].endsWith("…"))
    }

    @Test
    fun `설정을_바꾸면_다음_청크부터_글자_크기와_청크_간격이_적용된다`() {
        val fake = FakeTranslator(output = TranslationOutput(langCode = "EN", korean = "가나다라마바사아자차카타파하가나다라마바사", original = "test"))
        val pipeline = SubtitlePipeline(fake, SubtitleOptions(fontSize = SubtitleFontSize.SMALL, maxLines = 2))
        pipeline.updateOptions(SubtitleOptions(fontSize = SubtitleFontSize.LARGE, maxLines = 2, chunkIntervalMs = 1500))
        assertEquals(1500, pipeline.options.chunkIntervalMs)
        // 1500ms = 24000 샘플이 한 청크
        val events = pipeline.push(tone(24000))
        val item = (events.first { it is PipelineEvent.Subtitle } as PipelineEvent.Subtitle).item
        // 대(36px) → 한 줄 12자
        item.lines.forEach { assertTrue("줄 길이 ${it.length} <= 12", it.length <= 12) }
    }

    @Test
    fun `중지할_때_남은_꼬리_청크도_flush로_번역한다`() {
        val fake = FakeTranslator()
        val pipeline = SubtitlePipeline(fake, SubtitleOptions(chunkIntervalMs = 2000))
        // 2초(32000) + 1초(16000) → 청크 1개 나오고 1초가 남는다
        val first = pipeline.push(tone(48000))
        assertEquals(1, eventsOfType(first, PipelineEvent.Subtitle::class.java).size)
        assertEquals(16000, 16000)
        val tail = pipeline.flush()
        val tailSubs = eventsOfType(tail, PipelineEvent.Subtitle::class.java)
        assertEquals(1, tailSubs.size)
        assertEquals(2, fake.calls.size)
        assertEquals(16000, fake.calls[1].sampleCount)
        // 그 뒤 flush 는 비어 있다
        assertTrue(pipeline.flush().isEmpty())
    }

    @Test
    fun `청크는_순서대로_seq가_붙고_번역기에는_리틀엔디언_PCM이_전달된다`() {
        val fake = FakeTranslator()
        val pipeline = SubtitlePipeline(fake, SubtitleOptions(chunkIntervalMs = 1500))
        pipeline.push(tone(24000))
        pipeline.push(tone(24000))
        assertEquals(listOf(0, 1), fake.calls.map { it.seq })
        assertEquals(listOf(0L, 1500L), fake.calls.map { it.startMs })
        assertEquals(24000 * 2, fake.calls[0].toLittleEndian().size)
        assertEquals(AudioSpec.SAMPLE_RATE, 16000)
    }
}
