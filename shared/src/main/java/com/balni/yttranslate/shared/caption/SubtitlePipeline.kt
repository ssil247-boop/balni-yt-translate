package com.balni.yttranslate.shared.caption

import com.balni.yttranslate.shared.audio.AudioChunkSplitter
import com.balni.yttranslate.shared.audio.AudioInputSource
import com.balni.yttranslate.shared.audio.CaptureState
import com.balni.yttranslate.shared.audio.CaptureWatch
import com.balni.yttranslate.shared.audio.PcmChunk
import com.balni.yttranslate.shared.audio.VadGate
import com.balni.yttranslate.shared.engine.EngineException
import com.balni.yttranslate.shared.engine.TranslationOutput
import com.balni.yttranslate.shared.text.LanguageBadge
import com.balni.yttranslate.shared.text.SubtitleFormatter

/** 한 청크를 번역하는 함수 — 폰에서는 실제 HTTP 클라이언트, 테스트에서는 가짜 번역기 */
fun interface SubtitleTranslator {
    fun translate(chunk: PcmChunk): TranslationOutput?
}

sealed class PipelineEvent {
    /** 자막이 나왔다 */
    data class Subtitle(val item: SubtitleItem) : PipelineEvent()
    /** 무음이라 번역 API 를 부르지 않고 건너뜀 */
    data class SkippedSilence(val seq: Int, val rms: Double) : PipelineEvent()
    /** 연속 0 샘플 — DRM·캡처 차단 안내 */
    data class CaptureBlocked(val message: String) : PipelineEvent()
    /** 차단 상태에서 벗어남 */
    data class CaptureRecovered(val message: String) : PipelineEvent()
    /** 번역 요청 실패 — 화면에 안내할 메시지 */
    data class TranslateFailed(val message: String, val kind: String = "") : PipelineEvent()
    /** 말소리처럼 보였지만 번역 결과가 비어 있음(알아들을 수 없는 소리) */
    data class NoSpeech(val seq: Int) : PipelineEvent()
}

/**
 * 소리 캡처 → 청크 분할 → VAD(무음 건너뛰기) → 캡처 차단 감지 → 번역 → 자막 줄바꿈까지의
 * 전 과정을 한 곳에서 잇는 순수 Kotlin 파이프라인.
 *
 * 폰의 `AudioCaptureService` 가 이 객체를 작업 스레드에서 돌리고, 단위 테스트는 가짜 번역기를
 * 넣어 전체 시나리오(무음 스킵·DRM 차단·복구·긴 자막 줄바꿈)를 시뮬레이션한다.
 */
class SubtitlePipeline(
    private val translator: SubtitleTranslator,
    options: SubtitleOptions = SubtitleOptions(),
    private val clock: () -> Long = { System.currentTimeMillis() },
    /** v1.1 입력 소스 — 마이크 듣기는 VAD 임계값이 높고, 0 샘플은 DRM 이 아니라 마이크 무음 안내를 냅니다. */
    val inputSource: AudioInputSource = AudioInputSource.INTERNAL
) {
    var options: SubtitleOptions = options.normalized()
        private set

    private var splitter = AudioChunkSplitter(chunkMs = this.options.chunkIntervalMs)
    private var watch = CaptureWatch.forChunkMs(this.options.chunkIntervalMs)

    var chunksSeen: Int = 0
        private set
    var speechChunks: Int = 0
        private set
    var translatedCount: Int = 0
        private set
    var skippedSilence: Int = 0
        private set
    var blocked: Boolean = false
        private set

    /** 설정이 바뀌면(글자 크기·줄 수·청크 간격) 다음 청크부터 적용한다. 청크 간격이 바뀌면 분할기를 새로 만든다. */
    fun updateOptions(next: SubtitleOptions) {
        val normalized = next.normalized()
        if (normalized.chunkIntervalMs != options.chunkIntervalMs) {
            splitter = AudioChunkSplitter(chunkMs = normalized.chunkIntervalMs)
            watch = CaptureWatch.forChunkMs(normalized.chunkIntervalMs)
            blocked = false
        }
        options = normalized
    }

    fun push(samples: ShortArray, offset: Int = 0, count: Int = samples.size - offset): List<PipelineEvent> {
        val events = ArrayList<PipelineEvent>()
        for (chunk in splitter.push(samples, offset, count)) events += process(chunk)
        return events
    }

    /** 중지할 때 남은 꼬리 청크(400ms 이상) 처리 */
    fun flush(): List<PipelineEvent> {
        val tail = splitter.flush() ?: return emptyList()
        return process(tail)
    }

    fun reset() {
        options = options.normalized()
        splitter = AudioChunkSplitter(chunkMs = options.chunkIntervalMs)
        watch = CaptureWatch.forChunkMs(options.chunkIntervalMs)
        chunksSeen = 0
        speechChunks = 0
        translatedCount = 0
        skippedSilence = 0
        blocked = false
    }

    private fun process(chunk: PcmChunk): List<PipelineEvent> {
        chunksSeen++
        val events = ArrayList<PipelineEvent>(2)
        val vad = VadGate.analyze(
            chunk.samples,
            speechThreshold = VadGate.speechThresholdFor(inputSource)
        )
        val update = watch.onChunk(vad)

        if (update.changed && update.current == CaptureState.CAPTURE_BLOCKED) {
            blocked = true
            events.add(PipelineEvent.CaptureBlocked(blockedMessage()))
        }
        if (update.changed && update.previous == CaptureState.CAPTURE_BLOCKED && update.current != CaptureState.CAPTURE_BLOCKED) {
            blocked = false
            events.add(PipelineEvent.CaptureRecovered(recoveredMessage()))
        }

        if (!vad.isSpeech) {
            skippedSilence++
            events.add(PipelineEvent.SkippedSilence(chunk.seq, vad.rms))
            return events
        }

        speechChunks++
        val output: TranslationOutput? = try {
            translator.translate(chunk)
        } catch (e: EngineException) {
            events.add(PipelineEvent.TranslateFailed(e.message, e.kind.name))
            return events
        } catch (e: Exception) {
            events.add(PipelineEvent.TranslateFailed(e.message ?: "번역 요청을 처리하지 못했습니다"))
            return events
        }
        if (output == null || output.isEmpty) {
            events.add(PipelineEvent.NoSpeech(chunk.seq))
            return events
        }

        val wrapped = SubtitleDisplayPolicy.format(output.korean, options)
        if (wrapped.isEmpty) {
            events.add(PipelineEvent.NoSpeech(chunk.seq))
            return events
        }
        val created = clock()
        val lang = LanguageBadge.normalize(output.langCode)
        val item = SubtitleItem(
            id = "sub-${chunk.seq}-$created",
            korean = wrapped.text,
            lines = wrapped.lines,
            original = SubtitleFormatter.normalize(output.original),
            langCode = lang,
            badge = if (lang.isBlank()) "" else "[$lang]",
            createdAtMs = created,
            durationMs = options.durationMs,
            engineId = output.engine.id
        )
        translatedCount++
        events.add(PipelineEvent.Subtitle(item))
        return events
    }

    /**
     * 0 샘플이 계속될 때의 안내 — 내부 소리는 DRM·캡처 차단 + Chrome/마이크 전환 안내,
     * 마이크 듣기는 DRM 이 아니라 마이크 무음(음량·마이크 확인) 안내.
     */
    private fun blockedMessage(): String = when (inputSource) {
        AudioInputSource.MIC -> SubtitleDisplayPolicy.MIC_NO_SIGNAL_MESSAGE
        AudioInputSource.INTERNAL -> SubtitleDisplayPolicy.CAPTURE_BLOCKED_MESSAGE
    }

    private fun recoveredMessage(): String = when (inputSource) {
        AudioInputSource.MIC -> SubtitleDisplayPolicy.MIC_RECOVERED_MESSAGE
        AudioInputSource.INTERNAL -> SubtitleDisplayPolicy.CAPTURE_RECOVERED_MESSAGE
    }
}
