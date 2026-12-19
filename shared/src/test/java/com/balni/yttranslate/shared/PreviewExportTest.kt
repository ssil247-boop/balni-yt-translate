package com.balni.yttranslate.shared

import com.balni.yttranslate.shared.hud.HudFrame
import com.balni.yttranslate.shared.hud.HudLayoutEngine
import com.balni.yttranslate.shared.protocol.SubtitleMessage
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 미리보기용 HUD 프레임 내보내기 — 실제 [HudLayoutEngine] 이 계산한 좌표를 JSON 으로 떨어뜨려
 * 안경 480×640 예상화면이 실기기 배치와 똑같이 나오게 한다. (검증 도구)
 */
class PreviewExportTest {

    private val outDir = File("/workspace/downloads/balni-yt-translate")

    private val enSubtitle = SubtitleMessage(
        id = "preview-en",
        korean = "오늘 영상에서 정말 중요한 걸\n알려드릴게요",
        original = "I've got something really important to show you today",
        langCode = "EN", badge = "[EN]", fontSize = "medium", maxLines = 2,
        durationMs = 5000L, showOriginal = true, showBadge = true, sentAtMillis = 1L
    )

    private val jaSubtitle = SubtitleMessage(
        id = "preview-ja",
        korean = "오늘은 정말 날씨가 좋네요",
        original = "今日は本当にいい天気ですね",
        langCode = "JA", badge = "[JA]", fontSize = "large", maxLines = 1,
        durationMs = 5000L, showOriginal = false, showBadge = true, sentAtMillis = 2L
    )

    @Test
    fun `HUD 프레임을 미리보기용 JSON 으로 내보낸다`() {
        outDir.mkdirs()
        write("hud_480_subtitle_en.json", frameJson(HudLayoutEngine.build(enSubtitle, 480, 640)))
        write("hud_480_subtitle_ja.json", frameJson(HudLayoutEngine.build(jaSubtitle, 480, 640)))
        write("hud_480_waiting.json", frameJson(HudLayoutEngine.build(null, 480, 640, connected = true)))
        assertTrue(File(outDir, "hud_480_subtitle_en.json").exists())
    }

    private fun write(name: String, json: String) {
        File(outDir, name).writeText(json, Charsets.UTF_8)
    }

    private fun frameJson(frame: HudFrame): String {
        val sb = StringBuilder()
        sb.append("{")
        sb.append("\"width\":").append(frame.width).append(",")
        sb.append("\"height\":").append(frame.height).append(",")
        sb.append("\"topRegionBottom\":").append(frame.topRegionBottom).append(",")
        sb.append("\"texts\":[")
        frame.texts.forEachIndexed { i, t ->
            if (i > 0) sb.append(",")
            sb.append("{")
            sb.append("\"text\":\"").append(esc(t.text)).append("\",")
            sb.append("\"x\":").append(t.x).append(",")
            sb.append("\"baseline\":").append(t.baseline).append(",")
            sb.append("\"size\":").append(t.sizePx).append(",")
            sb.append("\"align\":\"").append(t.align.name).append("\",")
            sb.append("\"bold\":").append(t.bold).append(",")
            sb.append("\"shade\":\"").append(t.shade.name).append("\"")
            sb.append("}")
        }
        sb.append("],\"rules\":[")
        frame.rules.forEachIndexed { i, r ->
            if (i > 0) sb.append(",")
            sb.append("{\"x1\":").append(r.x1).append(",\"y1\":").append(r.y1)
                .append(",\"x2\":").append(r.x2).append(",\"y2\":").append(r.y2)
                .append(",\"shade\":\"").append(r.shade.name).append("\"}")
        }
        sb.append("]}")
        return sb.toString()
    }

    private fun esc(s: String): String = s
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
}
