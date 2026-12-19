package com.balni.yttranslate.phone

import android.content.Context
import android.content.SharedPreferences
import com.balni.yttranslate.shared.audio.AudioInputSource
import com.balni.yttranslate.shared.audio.AudioSpec
import com.balni.yttranslate.shared.caption.SubtitleDisplayPolicy
import com.balni.yttranslate.shared.caption.SubtitleFontSize
import com.balni.yttranslate.shared.caption.SubtitleItem
import com.balni.yttranslate.shared.caption.SubtitleOptions
import com.balni.yttranslate.shared.engine.TranslationEngine
import com.balni.yttranslate.shared.num
import com.balni.yttranslate.shared.str

/**
 * 이 휴대폰의 `SharedPreferences` 에만 저장하는 설정·상태.
 * **API 키는 여기(이 기기) 밖으로 나가지 않는다** — 소스·APK·저장소에 들어가지 않는다.
 */
class Prefs(context: Context) {

    companion object {
        const val PREFS_NAME = "balni_yttranslate_prefs"

        /** 자동 펌업(연결 시 안경 자동 펌업) 기본값 — 켜짐 */
        const val DEFAULT_AUTO_PUSH_GLASSES: Boolean = true

        const val DEFAULT_FONT_SIZE_KEY = "medium"
        const val DEFAULT_MAX_LINES = 2
        const val DEFAULT_DURATION_MS = SubtitleDisplayPolicy.DEFAULT_DURATION_MS
        const val DEFAULT_SHOW_ORIGINAL = true
        const val DEFAULT_SHOW_BADGE = true
        const val DEFAULT_CHUNK_INTERVAL_MS = AudioSpec.CHUNK_INTERVAL_DEFAULT_MS

        /** 후원 링크 기본값 — 카카오페이 송금 링크 (Balni 내비·부동산·오토플랜과 동일) */
        const val DEFAULT_DONATE_LINK: String = DonationPolicy.DEFAULT_LINK

        /** v1.1 입력 소스 기본값 — 내부 소리 (유튜브 앱에서 막히면 마이크로 1탭 전환) */
        const val DEFAULT_INPUT_SOURCE_KEY: String = AudioInputSource.KEY_INTERNAL

        fun apiKeyPrefName(engine: TranslationEngine): String = "api_key_${engine.id}"
    }

    private val sp: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // ── 번역 엔진 · API 키 ────────────────────────────────────────────

    /** 번역 엔진 id — 기본 "gemini" */
    var engineId: String
        get() = sp.getString("engine_id", TranslationEngine.DEFAULT.id) ?: TranslationEngine.DEFAULT.id
        set(value) { sp.edit().putString("engine_id", TranslationEngine.fromId(value).id).apply() }

    val engine: TranslationEngine get() = TranslationEngine.fromId(engineId)

    var geminiApiKey: String
        get() = sp.getString(apiKeyPrefName(TranslationEngine.GEMINI), "") ?: ""
        set(value) { sp.edit().putString(apiKeyPrefName(TranslationEngine.GEMINI), value.trim()).apply() }

    var openaiApiKey: String
        get() = sp.getString(apiKeyPrefName(TranslationEngine.OPENAI), "") ?: ""
        set(value) { sp.edit().putString(apiKeyPrefName(TranslationEngine.OPENAI), value.trim()).apply() }

    var groqApiKey: String
        get() = sp.getString(apiKeyPrefName(TranslationEngine.GROQ), "") ?: ""
        set(value) { sp.edit().putString(apiKeyPrefName(TranslationEngine.GROQ), value.trim()).apply() }

    fun apiKeyFor(engine: TranslationEngine): String = when (engine) {
        TranslationEngine.GEMINI -> geminiApiKey
        TranslationEngine.OPENAI -> openaiApiKey
        TranslationEngine.GROQ -> groqApiKey
    }

    fun setApiKeyFor(engine: TranslationEngine, value: String) {
        when (engine) {
            TranslationEngine.GEMINI -> geminiApiKey = value
            TranslationEngine.OPENAI -> openaiApiKey = value
            TranslationEngine.GROQ -> groqApiKey = value
        }
    }

    /** 지금 고른 엔진의 키가 있는가 */
    val hasApiKey: Boolean get() = apiKeyFor(engine).isNotBlank()

    // ── 안경 상단 자막 설정 ──────────────────────────────────────────

    var fontSizeKey: String
        get() = sp.getString("font_size", DEFAULT_FONT_SIZE_KEY) ?: DEFAULT_FONT_SIZE_KEY
        set(value) { sp.edit().putString("font_size", SubtitleFontSize.fromKey(value).key).apply() }

    val fontSize: SubtitleFontSize get() = SubtitleFontSize.fromKey(fontSizeKey)

    var maxLines: Int
        get() = SubtitleDisplayPolicy.normalizeLines(sp.getInt("max_lines", DEFAULT_MAX_LINES))
        set(value) { sp.edit().putInt("max_lines", SubtitleDisplayPolicy.normalizeLines(value)).apply() }

    var durationMs: Long
        get() = SubtitleDisplayPolicy.normalizeDuration(sp.getLong("duration_ms", DEFAULT_DURATION_MS))
        set(value) { sp.edit().putLong("duration_ms", SubtitleDisplayPolicy.normalizeDuration(value)).apply() }

    var showOriginal: Boolean
        get() = sp.getBoolean("show_original", DEFAULT_SHOW_ORIGINAL)
        set(value) { sp.edit().putBoolean("show_original", value).apply() }

    var showBadge: Boolean
        get() = sp.getBoolean("show_badge", DEFAULT_SHOW_BADGE)
        set(value) { sp.edit().putBoolean("show_badge", value).apply() }

    var chunkIntervalMs: Int
        get() = AudioSpec.normalizeChunkInterval(sp.getInt("chunk_interval_ms", DEFAULT_CHUNK_INTERVAL_MS))
        set(value) { sp.edit().putInt("chunk_interval_ms", AudioSpec.normalizeChunkInterval(value)).apply() }

    // ── v1.1 입력 소스 (내부 소리 ↔ 마이크 듣기) ─────────────────────

    /** 입력 소스 — 저장된 문자열을 [AudioInputSource] 로 읽는다. 모르는 값이면 내부 소리 */
    var inputSource: AudioInputSource
        get() = AudioInputSource.fromKey(sp.getString("input_source", DEFAULT_INPUT_SOURCE_KEY))
        set(value) { sp.edit().putString("input_source", value.key).apply() }

    /** 저장된 문자열 그대로 — `internal` / `mic` */
    val inputSourceKey: String get() = inputSource.key

    /** 지금 설정으로 만든 자막 옵션 */
    fun subtitleOptions(): SubtitleOptions = SubtitleOptions(
        fontSize = fontSize,
        maxLines = maxLines,
        durationMs = durationMs,
        showOriginal = showOriginal,
        showBadge = showBadge,
        chunkIntervalMs = chunkIntervalMs
    ).normalized()

    // ── 업데이트 · 안경 연결 ─────────────────────────────────────────

    /** 연결 시 안경 자동 펌업 — 기본값 ON (설정에서 끌 수 있다) */
    var autoPushGlasses: Boolean
        get() = sp.getBoolean("auto_push_glasses", DEFAULT_AUTO_PUSH_GLASSES)
        set(value) { sp.edit().putBoolean("auto_push_glasses", value).apply() }

    var glassesLinkOn: Boolean
        get() = sp.getBoolean("glasses_link_on", false)
        set(value) { sp.edit().putBoolean("glasses_link_on", value).apply() }

    var glassesVersionCode: Int
        get() = sp.getInt("glasses_version_code", -1)
        set(value) { sp.edit().putInt("glasses_version_code", value).apply() }

    var glassesVersionName: String
        get() = sp.getString("glasses_version_name", "") ?: ""
        set(value) { sp.edit().putString("glasses_version_name", value).apply() }

    var lastPushedGlassesVersionCode: Int
        get() = sp.getInt("last_pushed_glasses_version_code", 0)
        set(value) { sp.edit().putInt("last_pushed_glasses_version_code", value).apply() }

    var lastUpdateCheckAt: Long
        get() = sp.getLong("last_update_check_at", 0L)
        set(value) { sp.edit().putLong("last_update_check_at", value).apply() }

    // ── 후원 ─────────────────────────────────────────────────────────

    /** 후원 링크 — 저장된 값이 없거나 잘못되면 기본 카카오페이 송금 링크 */
    var donateLink: String
        get() = DonationPolicy.resolveLink(sp.getString("donate_link", null))
        set(value) { sp.edit().putString("donate_link", DonationPolicy.normalizeLink(value) ?: "").apply() }

    /** 마지막으로 고른 후원 금액 (기본 1,000원) */
    var lastDonateAmount: Int
        get() = sp.getInt("last_donate_amount", DonationPolicy.AMOUNT_1000)
        set(value) { sp.edit().putInt("last_donate_amount", value).apply() }

    // ── 상태 ─────────────────────────────────────────────────────────

    var lastStatus: String
        get() = sp.getString("last_status", "") ?: ""
        set(value) { sp.edit().putString("last_status", value).apply() }

    /** 최근 번역 자막(미리보기 카드용) — PrefsCodec JSON 한 줄 */
    var lastSubtitleJson: String
        get() = sp.getString("last_subtitle_json", "") ?: ""
        set(value) { sp.edit().putString("last_subtitle_json", value).apply() }

    fun lastSubtitle(): SubtitleItem? = PrefsCodec.decodeSubtitle(lastSubtitleJson)

    fun saveLastSubtitle(item: SubtitleItem) { lastSubtitleJson = PrefsCodec.encodeSubtitle(item) }
}

/** 최근 자막 한 건을 Prefs 문자열로 저장하는 작은 코덱 (순수 Kotlin, JVM 테스트 가능) */
object PrefsCodec {

    fun encodeSubtitle(item: SubtitleItem): String {
        val sb = StringBuilder()
        sb.append('{')
        sb.append("\"id\":").append(q(item.id)).append(',')
        sb.append("\"korean\":").append(q(item.korean)).append(',')
        sb.append("\"original\":").append(q(item.original)).append(',')
        sb.append("\"langCode\":").append(q(item.langCode)).append(',')
        sb.append("\"badge\":").append(q(item.badge)).append(',')
        sb.append("\"createdAtMs\":").append(item.createdAtMs).append(',')
        sb.append("\"durationMs\":").append(item.durationMs).append(',')
        sb.append("\"engineId\":").append(q(item.engineId))
        sb.append('}')
        return sb.toString()
    }

    fun decodeSubtitle(json: String): SubtitleItem? {
        if (json.isBlank()) return null
        val m = runCatching { com.balni.yttranslate.shared.MiniJson.parseObject(json) }.getOrNull() ?: return null
        val korean = m.str("korean")
        if (korean.isBlank()) return null
        val lines = korean.split('\n').filter { it.isNotBlank() }
        return SubtitleItem(
            id = m.str("id"),
            korean = korean,
            lines = lines,
            original = m.str("original"),
            langCode = m.str("langCode"),
            badge = m.str("badge"),
            createdAtMs = m.num("createdAtMs").toLong(),
            durationMs = m.num("durationMs").toLong().takeIf { it > 0 } ?: SubtitleDisplayPolicy.DEFAULT_DURATION_MS,
            engineId = m.str("engineId").ifBlank { TranslationEngine.DEFAULT.id }
        )
    }

    private fun q(v: String): String = com.balni.yttranslate.shared.MiniJson.quote(v)
}
