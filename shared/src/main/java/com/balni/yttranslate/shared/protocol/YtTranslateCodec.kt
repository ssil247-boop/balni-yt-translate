package com.balni.yttranslate.shared.protocol

import com.balni.yttranslate.shared.MiniJson
import com.balni.yttranslate.shared.asMap
import com.balni.yttranslate.shared.bool
import com.balni.yttranslate.shared.num
import com.balni.yttranslate.shared.str
import com.balni.yttranslate.shared.caption.SubtitleItem

/**
 * 폰 ↔ 안경 블루투스 SPP(JSON 한 줄, `\n` 구분) 프로토콜 — Balni 내비·오토플랜과 같은 구조다.
 *
 * 폰 → 안경
 *  · `subtitle`   — 안경 상단 자막 한 건 (한국어·원문·언어 뱃지·글자 크기·줄 수·유지 시간)
 *  · `status`     — 상태 한 줄 (캡처 차단 안내 등)
 *  · `clear`      — 자막 지우기
 *  · `apk_start` / `apk_chunk` / `apk_end` — 안경 앱 무선 펌업
 * 안경 → 폰
 *  · `hello`, `ack`, `next`(마지막 자막 다시 요청)
 *  · `version_info` — 안경 앱 버전 보고 (폰이 펌업 여부 판단)
 *  · `apk_result`   — 안경 앱 수신·SHA-256 검증 결과
 */
object Protocol {
    const val TYPE = "t"
    const val ID = "id"
    const val KO = "ko"
    const val ORIG = "orig"
    const val LANG = "lang"
    const val BADGE = "badge"
    const val FONT_SIZE = "fs"
    const val MAX_LINES = "lines"
    const val DURATION = "dur"
    const val SHOW_ORIGINAL = "origOn"
    const val SHOW_BADGE = "badgeOn"
    const val SENT_AT = "sentAt"
    const val STATUS_TEXT = "text"
    const val COUNT = "n"
    const val MESSAGE = "msg"

    const val VERSION = "ver"
    const val VERSION_NAME = "verName"
    const val APK_SIZE = "apkSize"
    const val APK_CHUNKS = "apkN"
    const val APK_INDEX = "apkIdx"
    const val APK_DATA = "data"
    const val APK_SHA = "apkSha"
    const val APK_TARGET = "target"
    const val OK = "ok"

    object MessageType {
        const val SUBTITLE = "subtitle"
        const val STATUS = "status"
        const val CLEAR = "clear"
        const val HELLO = "hello"
        const val ACK = "ack"
        const val NEXT = "next"
        const val VERSION_INFO = "version_info"
        const val APK_START = "apk_start"
        const val APK_CHUNK = "apk_chunk"
        const val APK_END = "apk_end"
        const val APK_RESULT = "apk_result"
    }
}

/** 폰 → 안경: 안경 화면 상단에 띄울 자막 한 건 */
data class SubtitleMessage(
    val id: String = "",
    val korean: String = "",
    val original: String = "",
    val langCode: String = "",
    val badge: String = "",
    val fontSize: String = "medium",
    val maxLines: Int = 2,
    val durationMs: Long = 5000L,
    val showOriginal: Boolean = true,
    val showBadge: Boolean = true,
    val sentAtMillis: Long = 0L
) {
    companion object {
        fun from(item: SubtitleItem, fontSizeKey: String, maxLines: Int, durationMs: Long, showOriginal: Boolean, showBadge: Boolean, sentAt: Long): SubtitleMessage =
            SubtitleMessage(
                id = item.id,
                korean = item.korean,
                original = item.original,
                langCode = item.langCode,
                badge = item.badge,
                fontSize = fontSizeKey,
                maxLines = maxLines,
                durationMs = durationMs,
                showOriginal = showOriginal,
                showBadge = showBadge,
                sentAtMillis = sentAt
            )
    }
}

/** 폰 → 안경: 상태 한 줄 (예: 캡처 차단 안내) */
data class TranslateStatus(
    val text: String = "",
    val count: Int = 0,
    val message: String = ""
)

data class GlassesVersion(val versionCode: Int = 0, val versionName: String = "")

data class ApkStartInfo(
    val totalSize: Long = 0L,
    val totalChunks: Int = 0,
    val sha256: String = "",
    val versionCode: Int = 0,
    val versionName: String = "",
    val target: String = TARGET_GLASSES
) {
    companion object {
        const val TARGET_GLASSES = "glasses"
    }
}

data class ApkChunkInfo(val index: Int = 0, val data: String = "")
data class ApkResult(val ok: Boolean = false, val message: String = "")

object YtTranslateCodec {

    fun encodeSubtitle(message: SubtitleMessage): String {
        val sb = StringBuilder(768)
        sb.append('{')
        sb.append(q(Protocol.TYPE)).append(':').append(q(Protocol.MessageType.SUBTITLE)).append(',')
        sb.append(q(Protocol.ID)).append(':').append(q(message.id)).append(',')
        sb.append(q(Protocol.KO)).append(':').append(q(message.korean)).append(',')
        sb.append(q(Protocol.ORIG)).append(':').append(q(message.original)).append(',')
        sb.append(q(Protocol.LANG)).append(':').append(q(message.langCode)).append(',')
        sb.append(q(Protocol.BADGE)).append(':').append(q(message.badge)).append(',')
        sb.append(q(Protocol.FONT_SIZE)).append(':').append(q(message.fontSize)).append(',')
        sb.append(q(Protocol.MAX_LINES)).append(':').append(message.maxLines).append(',')
        sb.append(q(Protocol.DURATION)).append(':').append(message.durationMs).append(',')
        sb.append(q(Protocol.SHOW_ORIGINAL)).append(':').append(message.showOriginal).append(',')
        sb.append(q(Protocol.SHOW_BADGE)).append(':').append(message.showBadge).append(',')
        sb.append(q(Protocol.SENT_AT)).append(':').append(message.sentAtMillis)
        sb.append('}')
        return sb.toString()
    }

    fun decodeSubtitle(line: String): SubtitleMessage? {
        val map = runCatching { MiniJson.parseObject(line) }.getOrNull() ?: return null
        if (map.str(Protocol.TYPE) != Protocol.MessageType.SUBTITLE) return null
        val ko = map.str(Protocol.KO)
        if (ko.isBlank()) return null
        return SubtitleMessage(
            id = map.str(Protocol.ID),
            korean = ko,
            original = map.str(Protocol.ORIG),
            langCode = map.str(Protocol.LANG),
            badge = map.str(Protocol.BADGE),
            fontSize = map.str(Protocol.FONT_SIZE).ifBlank { "medium" },
            maxLines = map.num(Protocol.MAX_LINES).toInt().takeIf { it in 1..4 } ?: 2,
            durationMs = map.num(Protocol.DURATION).toLong().takeIf { it > 0 } ?: 5000L,
            showOriginal = map.bool(Protocol.SHOW_ORIGINAL),
            showBadge = map.bool(Protocol.SHOW_BADGE),
            sentAtMillis = map.num(Protocol.SENT_AT).toLong()
        )
    }

    fun encodeStatus(status: TranslateStatus): String =
        "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.STATUS) + "," +
            q(Protocol.STATUS_TEXT) + ":" + q(status.text) + "," +
            q(Protocol.COUNT) + ":" + status.count + "," +
            q(Protocol.MESSAGE) + ":" + q(status.message) + "}"

    fun decodeStatus(line: String): TranslateStatus? {
        val map = runCatching { MiniJson.parseObject(line) }.getOrNull() ?: return null
        if (map.str(Protocol.TYPE) != Protocol.MessageType.STATUS) return null
        return TranslateStatus(
            text = map.str(Protocol.STATUS_TEXT),
            count = map.num(Protocol.COUNT).toInt(),
            message = map.str(Protocol.MESSAGE)
        )
    }

    fun encodeClear(): String = "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.CLEAR) + "}"

    fun encodeHello(): String = "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.HELLO) + "}"

    fun encodeNext(): String = "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.NEXT) + "}"

    fun encodeAck(id: String): String =
        "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.ACK) + "," + q(Protocol.ID) + ":" + q(id) + "}"

    fun encodeVersionInfo(version: GlassesVersion): String =
        "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.VERSION_INFO) + "," +
            q(Protocol.VERSION) + ":" + version.versionCode + "," +
            q(Protocol.VERSION_NAME) + ":" + q(version.versionName) + "}"

    fun decodeVersionInfo(line: String): GlassesVersion? {
        val map = runCatching { MiniJson.parseObject(line) }.getOrNull() ?: return null
        if (map.str(Protocol.TYPE) != Protocol.MessageType.VERSION_INFO) return null
        return GlassesVersion(
            versionCode = map.num(Protocol.VERSION).toInt(),
            versionName = map.str(Protocol.VERSION_NAME)
        )
    }

    fun encodeApkStart(info: ApkStartInfo): String =
        "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.APK_START) + "," +
            q(Protocol.APK_SIZE) + ":" + info.totalSize + "," +
            q(Protocol.APK_CHUNKS) + ":" + info.totalChunks + "," +
            q(Protocol.APK_SHA) + ":" + q(info.sha256) + "," +
            q(Protocol.VERSION) + ":" + info.versionCode + "," +
            q(Protocol.VERSION_NAME) + ":" + q(info.versionName) + "," +
            q(Protocol.APK_TARGET) + ":" + q(info.target) + "}"

    fun decodeApkStart(line: String): ApkStartInfo? {
        val map = runCatching { MiniJson.parseObject(line) }.getOrNull() ?: return null
        if (map.str(Protocol.TYPE) != Protocol.MessageType.APK_START) return null
        return ApkStartInfo(
            totalSize = map.num(Protocol.APK_SIZE).toLong(),
            totalChunks = map.num(Protocol.APK_CHUNKS).toInt(),
            sha256 = map.str(Protocol.APK_SHA),
            versionCode = map.num(Protocol.VERSION).toInt(),
            versionName = map.str(Protocol.VERSION_NAME),
            target = map.str(Protocol.APK_TARGET).ifBlank { ApkStartInfo.TARGET_GLASSES }
        )
    }

    fun encodeApkChunk(index: Int, base64: String): String =
        "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.APK_CHUNK) + "," +
            q(Protocol.APK_INDEX) + ":" + index + "," +
            q(Protocol.APK_DATA) + ":" + q(base64) + "}"

    fun encodeApkChunk(info: ApkChunkInfo): String = encodeApkChunk(info.index, info.data)

    fun decodeApkChunk(line: String): ApkChunkInfo? {
        val map = runCatching { MiniJson.parseObject(line) }.getOrNull() ?: return null
        if (map.str(Protocol.TYPE) != Protocol.MessageType.APK_CHUNK) return null
        return ApkChunkInfo(
            index = map.num(Protocol.APK_INDEX).toInt(),
            data = map.str(Protocol.APK_DATA)
        )
    }

    fun encodeApkEnd(): String = "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.APK_END) + "}"

    fun encodeApkResult(result: ApkResult): String =
        "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.APK_RESULT) + "," +
            q(Protocol.OK) + ":" + result.ok + "," +
            q(Protocol.MESSAGE) + ":" + q(result.message) + "}"

    fun decodeApkResult(line: String): ApkResult? {
        val map = runCatching { MiniJson.parseObject(line) }.getOrNull() ?: return null
        if (map.str(Protocol.TYPE) != Protocol.MessageType.APK_RESULT) return null
        return ApkResult(ok = map.bool(Protocol.OK), message = map.str(Protocol.MESSAGE))
    }

    /** 수신 메시지 종류만 빠르게 */
    fun typeOf(line: String): String =
        Regex("\\\"t\\\"\\s*:\\s*\\\"([^\\\"]+)\\\"").find(line)?.groupValues?.get(1).orEmpty()

    private fun q(value: String): String = MiniJson.quote(value)
}
