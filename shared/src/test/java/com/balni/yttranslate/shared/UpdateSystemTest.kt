package com.balni.yttranslate.shared

import com.balni.yttranslate.shared.update.ApkTransfer
import com.balni.yttranslate.shared.update.ReleaseInfo
import com.balni.yttranslate.shared.update.ReleaseManifest
import com.balni.yttranslate.shared.update.UpdatePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** GitHub `apk-latest` 릴리스 해석 · 자산 이름 · SHA-256 · 자동 펌업(기본 ON, 새 내려받기는 비밀번호 게이트) 정책 */
class UpdateSystemTest {

    private val releaseJson = """
        {"tag_name":"apk-latest","name":"Balni 유튜브영상번역 apk-latest","published_at":"2026-12-19T05:00:00Z",
         "body":"VERSION_CODE=1\nVERSION_NAME=1.0\n\nBalni 유튜브영상번역 v1.0",
         "assets":[
           {"name":"BalniYtTranslate-Phone-v1.0.apk","size":8123456,"browser_download_url":"https://example.com/phone.apk"},
           {"name":"BalniYtTranslate-Glasses-v1.0.apk","size":4123456,"browser_download_url":"https://example.com/glasses.apk"},
           {"name":"sha256.txt","size":180,"browser_download_url":"https://example.com/sha256.txt"}
         ]}
    """.trimIndent()

    @Test
    fun `저장소_이름과_자산_이름은_balni_yt_translate_v1_0_규칙이다`() {
        assertEquals("ssil247-boop", ReleaseInfo.REPO_OWNER)
        assertEquals("balni-yt-translate", ReleaseInfo.REPO_NAME)
        assertEquals("apk-latest", ReleaseInfo.RELEASE_TAG)
        assertEquals("BalniYtTranslate-Phone-v1.0.apk", ReleaseInfo.PHONE_ASSET_V1_0)
        assertEquals("BalniYtTranslate-Glasses-v1.0.apk", ReleaseInfo.GLASSES_ASSET_V1_0)
        assertTrue(ReleaseInfo.PHONE_ASSET_V1_0.startsWith(ReleaseInfo.PHONE_ASSET_PREFIX))
        assertTrue(ReleaseInfo.GLASSES_ASSET_V1_0.startsWith(ReleaseInfo.GLASSES_ASSET_PREFIX))
    }

    @Test
    fun `릴리스_JSON에서_버전과_폰_안경_자산을_찾는다`() {
        val info = ReleaseManifest.parseReleaseJson(releaseJson)
        assertNotNull(info)
        assertEquals(1, info!!.versionCode)
        assertEquals("1.0", info.versionName)
        assertEquals("v1.0", info.displayVersion())
        assertEquals("BalniYtTranslate-Phone-v1.0.apk", info.phoneApk?.name)
        assertEquals("BalniYtTranslate-Glasses-v1.0.apk", info.glassesApk?.name)
        assertEquals("sha256.txt", info.sha256Asset?.name)
        assertEquals(8123456L, info.phoneApk?.size)
    }

    @Test
    fun `sha256_txt를_읽어_파일별_해시를_대조한다`() {
        val hash = "ab".repeat(32)
        val text = "# comment\n$hash  BalniYtTranslate-Phone-v1.0.apk\n${"cd".repeat(32)} *BalniYtTranslate-Glasses-v1.0.apk\nbadline\n"
        val map = ReleaseManifest.parseSha256(text)
        assertEquals(2, map.size)
        assertEquals(hash, ReleaseManifest.sha256For(text, "BalniYtTranslate-Phone-v1.0.apk"))
        assertEquals("cd".repeat(32), ReleaseManifest.sha256For(text, "BalniYtTranslate-Glasses-v1.0.apk"))
        assertTrue(ReleaseManifest.sha256Matches(hash, hash.uppercase()))
        assertFalse(ReleaseManifest.sha256Matches(hash, "ef".repeat(32)))
        assertFalse(ReleaseManifest.sha256Matches(null, hash))
    }

    @Test
    fun `새_버전_판단과_배너_문구`() {
        val remote = ReleaseInfo(tagName = "apk-latest", versionCode = 2, versionName = "1.1")
        assertTrue(UpdatePolicy.isNewer(2, 1))
        assertFalse(UpdatePolicy.isNewer(1, 1))
        assertFalse(UpdatePolicy.isNewer(null, 1))
        assertEquals("새 버전 v1.1 있음 · 지금 업데이트", UpdatePolicy.bannerText(1, remote))
        assertEquals("", UpdatePolicy.bannerText(2, remote))
        assertEquals("새 버전 있음 (v1.1) → 지금 업데이트", UpdatePolicy.phoneStatusText(1, "1.0", remote))
        assertEquals("최신 버전 사용 중 (v1.0)", UpdatePolicy.phoneStatusText(1, "1.0", ReleaseInfo(versionCode = 1, versionName = "1.0")))
        assertEquals("업데이트 정보를 확인하지 못했습니다", UpdatePolicy.phoneStatusText(1, "1.0", null))
        assertEquals("안경 버전 미확인", UpdatePolicy.glassesVersionText(-1, ""))
        assertEquals("안경 v1.0", UpdatePolicy.glassesVersionText(1, "1.0"))
    }

    @Test
    fun `자동_펌업은_기본_켜짐이고_이미_받아둔_APK만_보낸다`() {
        // 새 내려받기(alreadyDownloaded=false)는 자동 펌업으로 보내지 않는다 → 비밀번호 게이트(수동) 필요
        assertFalse(
            UpdatePolicy.shouldPushGlasses(
                glassesVersionCode = -1, remoteVersionCode = 1, autoPushEnabled = true,
                glassesConnected = true, alreadyPushedVersionCode = 0, alreadyDownloaded = false
            )
        )
        // 이미 받아 둔 APK 가 있으면 자동으로 보낸다
        assertTrue(
            UpdatePolicy.shouldPushGlasses(
                glassesVersionCode = -1, remoteVersionCode = 1, autoPushEnabled = true,
                glassesConnected = true, alreadyPushedVersionCode = 0, alreadyDownloaded = true
            )
        )
        // 이미 같은 버전을 보냈거나 안경이 이미 최신이면 안 보낸다
        assertFalse(UpdatePolicy.shouldPushGlasses(0, 1, true, true, alreadyPushedVersionCode = 1, alreadyDownloaded = true))
        assertFalse(UpdatePolicy.shouldPushGlasses(1, 1, true, true, 0, alreadyDownloaded = true))
        // 자동 펌업을 끄거나 안경이 연결되지 않았으면 안 보낸다
        assertFalse(UpdatePolicy.shouldPushGlasses(-1, 1, autoPushEnabled = false, glassesConnected = true))
        assertFalse(UpdatePolicy.shouldPushGlasses(-1, 1, autoPushEnabled = true, glassesConnected = false))
    }

    @Test
    fun `펌업_비밀번호가_필요하다는_안내_문구는_비밀번호를_담지_않는다`() {
        assertTrue(UpdatePolicy.PASSWORD_REQUIRED_MESSAGE.contains("펌업 비밀번호"))
        assertTrue(UpdatePolicy.PASSWORD_REQUIRED_MESSAGE.contains("펌업"))
        assertFalse(UpdatePolicy.PASSWORD_REQUIRED_MESSAGE.any { it in '0'..'9' })
    }

    @Test
    fun `APK_조각_분할과_합치기와_해시`() {
        val bytes = ByteArray(3072 * 2 + 100) { (it % 251).toByte() }
        assertEquals(3, ApkTransfer.totalChunks(bytes.size.toLong()))
        assertEquals(3072, ApkTransfer.chunkAt(bytes, 0).size)
        assertEquals(100, ApkTransfer.chunkAt(bytes, 2).size)
        val chunks = (0 until 3).map { ApkTransfer.decodeChunk(ApkTransfer.encodeChunk(bytes, it))!! }
        assertTrue(bytes.contentEquals(ApkTransfer.assemble(chunks, bytes.size.toLong())))
        assertEquals(ApkTransfer.sha256Hex(bytes), ApkTransfer.sha256Hex(bytes.inputStream()))
        assertEquals(64, ApkTransfer.sha256Hex(bytes).length)
        assertEquals(50, ApkTransfer.progressPercent(1, 2))
        assertEquals(100, ApkTransfer.progressPercent(5, 5))
        assertNull(ApkTransfer.decodeChunk("@@not base64@@"))
    }

    @Test
    fun `전송_진행률_문구`() {
        assertEquals("안경 전송 중 50%...", UpdatePolicy.transferProgressText(1, 2))
        assertTrue(UpdatePolicy.transferDoneText("v1.0").contains("v1.0"))
        assertTrue(UpdatePolicy.transferFailedText("끊김").contains("끊김"))
        assertEquals("새 버전 내려받는 중 50%...", UpdatePolicy.downloadProgressText(50, 100))
    }
}
