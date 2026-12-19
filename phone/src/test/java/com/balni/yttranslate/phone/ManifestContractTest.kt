package com.balni.yttranslate.phone

import android.app.Activity
import android.app.Application
import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Modifier

/**
 * **필수 안전 점검 계약** — 모든 Activity·Service 가 `AndroidManifest.xml` 에 정확히 등록돼 있고
 * 클릭 시 `ActivityNotFoundException`·테마·인셋 크래시가 없도록 화면·매니페스트·테마·문구를 검사한다.
 *
 * (2026-12-19 Balni 오토플랜 v1.2 에서 설정 메뉴 클릭 시 SettingsActivity 미등록으로 앱이 닫힌 문제를
 *  다시 만들지 않기 위한 회귀 테스트다.)
 */
class ManifestContractTest {

    private fun projectFile(module: String, path: String): File {
        val candidates = listOf(
            File("../$module/$path"),
            File("$module/$path"),
            File(path)
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("파일을 찾지 못했습니다: $module/$path (cwd=${File(".").absolutePath})")
    }

    private fun phoneFile(path: String): File = projectFile("phone", path)

    private fun readPhone(path: String): String = phoneFile(path).readText()

    private val manifest: String get() = readPhone("src/main/AndroidManifest.xml")

    private fun activityBlocks(): List<String> =
        Regex("<activity[\\s\\S]*?>").findAll(manifest).map { it.value }.toList()

    private fun serviceBlocks(): List<String> =
        Regex("<service[\\s\\S]*?/>").findAll(manifest).map { it.value }.toList()

    private fun activityName(block: String): String =
        Regex("android:name=\"([^\"]+)\"").find(block)?.groupValues?.get(1).orEmpty()

    private fun classOf(manifestName: String): Class<*> {
        val fqcn = if (manifestName.startsWith(".")) "com.balni.yttranslate.phone$manifestName" else manifestName
        return Class.forName(fqcn)
    }

    // ── 폰 매니페스트: Activity 등록 ─────────────────────────────────

    @Test
    fun `MainActivity와_SettingsActivity가_매니페스트에_정확히_등록되어_있다`() {
        val names = activityBlocks().map { activityName(it) }
        assertTrue("MainActivity 등록: $names", names.contains(".MainActivity"))
        assertTrue("SettingsActivity 등록(누락 시 설정 클릭 → ActivityNotFoundException): $names", names.contains(".SettingsActivity"))
        assertEquals("예상치 못한 Activity 가 등록돼 있다: $names", setOf(".MainActivity", ".SettingsActivity"), names.toSet())

        // 등록된 이름은 실제로 AppCompatActivity 를 상속한 클래스여야 한다
        for (n in names) {
            val cls = classOf(n)
            assertTrue("$n 는 Activity 여야 한다", Activity::class.java.isAssignableFrom(cls))
            assertTrue("$n 는 AppCompatActivity 여야 한다(AppCompat 테마)", AppCompatActivity::class.java.isAssignableFrom(cls))
            assertFalse("$n 가 추상 클래스면 안 된다", Modifier.isAbstract(cls.modifiers))
            val hasOnCreate = cls.methods.any { it.name == "onCreate" }
            assertTrue("$n 에 onCreate 가 있어야 한다", hasOnCreate)
        }

        // SettingsActivity 는 밖으로 열리지 않는다(명시적 Intent 로만)
        val settingsBlock = activityBlocks().first { activityName(it) == ".SettingsActivity" }
        assertTrue(settingsBlock.contains("android:exported=\"false\""))
        // MainActivity 는 런처
        val mainBlock = activityBlocks().first { activityName(it) == ".MainActivity" }
        assertTrue(mainBlock.contains("android:exported=\"true\""))
        assertTrue(manifest.contains("android.intent.action.MAIN"))
    }

    @Test
    fun `SettingsActivity_여는_Intent_계약이_명시적이며_패널_상수가_일치한다`() {
        // intent() 는 동반 객체(Companion)의 정적 같은 함수 — 반환형은 Intent
        val companion = Class.forName("com.balni.yttranslate.phone.SettingsActivity\$Companion")
        val method = companion.getMethod("intent", android.content.Context::class.java, String::class.java)
        assertEquals(Intent::class.java, method.returnType)
        assertEquals("panel", SettingsActivity.EXTRA_PANEL)
        assertEquals(UiPolicy.PANEL_CAPTION, SettingsActivity.PANEL_CAPTION)
        assertEquals(UiPolicy.PANEL_API, SettingsActivity.PANEL_API)
        assertEquals(UiPolicy.PANEL_UPDATE, SettingsActivity.PANEL_UPDATE)
        assertEquals(UiPolicy.PANEL_SUPPORT, SettingsActivity.PANEL_SUPPORT)
        // intent() 는 Intent(context, SettingsActivity::class.java) — 명시적 컴포넌트를 쓴다
        val src = readPhone("src/main/java/com/balni/yttranslate/phone/SettingsActivity.kt")
        assertTrue(src.contains("Intent(context, SettingsActivity::class.java).putExtra(EXTRA_PANEL, panel)"))
    }

    @Test
    fun `설정_클릭_경로는_예외를_잡아_앱이_닫히지_않는다`() {
        val main = readPhone("src/main/java/com/balni/yttranslate/phone/MainActivity.kt")
        // openSettingsPanel 은 try/catch 로 감싸고 실패 시 토스트 + CrashRecorder 기록 후 한 번 더 시도한다
        val idx = main.indexOf("private fun openSettingsPanel")
        assertTrue(idx > 0)
        val body = main.substring(idx, main.indexOf("// ── 번역 시작/중지", idx))
        assertTrue(body.contains("try {"))
        assertTrue(body.contains("catch (e: Exception)"))
        assertTrue(body.contains("CrashRecorder.append"))
        assertTrue(body.contains("SettingsActivity.intent(this, panel)"))
        assertTrue(body.contains("Toast.makeText"))
        // ⚙ 팝업 4줄 id → UiPolicy.MENU_ORDER 순서대로 패널 매핑
        assertTrue(main.contains("listOf(R.id.menuCaption, R.id.menuApi, R.id.menuUpdate, R.id.menuSupport)"))
        assertTrue(main.contains("UiPolicy.MENU_ORDER.getOrNull(index)"))
        // 두 Activity 모두 edge-to-edge 인셋 처리(EdgeInsetPolicy)를 거친다
        assertTrue(main.contains("EdgeInsetPolicy.padding("))
        val settings = readPhone("src/main/java/com/balni/yttranslate/phone/SettingsActivity.kt")
        assertTrue(settings.contains("EdgeInsetPolicy.padding("))
        assertTrue(settings.contains("WindowInsetsCompat.Type.displayCutout()"))
    }

    // ── 폰 매니페스트: 서비스·권한·Application ───────────────────────

    @Test
    fun `전경_서비스가_mediaProjection과_microphone을_정확히_선언하고_권한이_있다`() {
        val services = serviceBlocks()
        val capture = services.firstOrNull { it.contains(".AudioCaptureService") }
        assertNotNull("AudioCaptureService 등록", capture)
        // v1.1 — 내부 소리(mediaProjection) + 마이크 듣기(microphone) 두 타입을 정확히 선언한다
        assertTrue(
            "AudioCaptureService 타입: $capture",
            capture!!.contains("android:foregroundServiceType=\"mediaProjection|microphone\"")
        )
        assertTrue(capture.contains("android:exported=\"false\""))

        val link = services.firstOrNull { it.contains(".GlassesLinkService") }
        assertNotNull("GlassesLinkService 등록", link)
        assertTrue(link!!.contains("android:foregroundServiceType=\"connectedDevice\""))

        // 클래스 존재
        assertTrue(android.app.Service::class.java.isAssignableFrom(Class.forName("com.balni.yttranslate.phone.AudioCaptureService")))
        assertTrue(android.app.Service::class.java.isAssignableFrom(Class.forName("com.balni.yttranslate.phone.GlassesLinkService")))

        for (perm in listOf(
            "android.permission.RECORD_AUDIO",
            "android.permission.FOREGROUND_SERVICE",
            "android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION",
            "android.permission.FOREGROUND_SERVICE_MICROPHONE",
            "android.permission.POST_NOTIFICATIONS",
            "android.permission.INTERNET",
            "android.permission.BLUETOOTH_CONNECT",
            "android.permission.REQUEST_INSTALL_PACKAGES",
            "android.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE"
        )) {
            assertTrue("권한 누락: $perm", manifest.contains(perm))
        }
        // v1.1 — 마이크 듣기 소스는 AudioRecord(AudioSource.MIC) 와 microphone FGS 타입을 쓴다
        val captureSrc = readPhone("src/main/java/com/balni/yttranslate/phone/AudioCaptureService.kt")
        assertTrue(captureSrc.contains("MediaRecorder.AudioSource.MIC"))
        assertTrue(captureSrc.contains("FOREGROUND_SERVICE_TYPE_MICROPHONE"))
        // FileProvider
        assertTrue(manifest.contains("androidx.core.content.FileProvider"))
        assertTrue(manifest.contains("android:authorities=\"\${applicationId}.fileprovider\""))
    }

    @Test
    fun `Application_클래스와_테마가_매니페스트와_리소스에_일관되게_있다`() {
        assertTrue(manifest.contains("android:name=\".YtTranslateApplication\""))
        assertTrue(Application::class.java.isAssignableFrom(Class.forName("com.balni.yttranslate.phone.YtTranslateApplication")))
        assertTrue(manifest.contains("android:theme=\"@style/Theme.BalniYtTranslate\""))
        assertTrue(manifest.contains("android:label=\"@string/app_name\""))

        val themes = readPhone("src/main/res/values/themes.xml")
        assertTrue(themes.contains("<style name=\"Theme.BalniYtTranslate\" parent=\"Theme.AppCompat.Light.NoActionBar\">"))
        assertTrue(themes.contains("<style name=\"PopupMenuItem\">"))
        // 상태바·내비바 투명 + 라이트 아이콘(인셋 패딩과 함께 edge-to-edge 대응)
        assertTrue(themes.contains("android:windowLightStatusBar\">true"))
        // 테마 속성 누락·잘못된 부모(Material3 등 미포함 테마)가 없다
        assertFalse(themes.contains("Theme.Material3"))
        assertTrue(readPhone("src/main/res/values/colors.xml").contains("name=\"primary\""))
    }

    // ── 리소스: 앱 이름 · 팝업 4줄 ──────────────────────────────────

    @Test
    fun `앱_표시_이름은_Balni_유튜브영상번역이고_팝업_네_줄이_정책과_같다`() {
        val strings = readPhone("src/main/res/values/strings.xml")
        assertTrue(strings.contains("<string name=\"app_name\">Balni 유튜브영상번역</string>"))
        for (row in UiPolicy.MENU) {
            assertTrue("팝업 문구 ${row.text}", strings.contains("<string name=\"menu_${row.panel}\">${row.text}</string>"))
        }
        val popup = readPhone("src/main/res/layout/popup_settings_menu.xml")
        val ids = Regex("android:id=\"@\\+id/(menu[A-Za-z]+)\"").findAll(popup).map { it.groupValues[1] }.toList()
        assertEquals(UiPolicy.POPUP_ROW_IDS, ids)
        assertEquals(UiPolicy.POPUP_ROW_COUNT, ids.size)
        assertEquals(4, ids.size)
        assertTrue(popup.contains("android:background=\"@drawable/bg_popup_menu\""))
        val bg = readPhone("src/main/res/drawable/bg_popup_menu.xml")
        assertTrue(bg.contains("#FFFFFFFF"))
        assertTrue(bg.contains("android:radius=\"16dp\""))
    }

    // ── 안경 모듈 ────────────────────────────────────────────────────

    @Test
    fun `안경_매니페스트에_HudActivity가_등록되고_테마와_이름이_맞다`() {
        val gManifest = projectFile("glasses", "src/main/AndroidManifest.xml").readText()
        assertTrue(gManifest.contains("android:name=\".HudActivity\""))
        assertTrue(gManifest.contains("android:theme=\"@style/Theme.BalniYtTranslateGlasses\""))
        assertTrue(gManifest.contains("android.intent.action.MAIN"))
        // 안경 HudActivity: 별도 모듈(APK)이라 Class.forName 은 안 되고 소스·매니페스트로 확인한다
        assertTrue(gManifest.contains("android:name=\".HudActivity\""))
        val hudSrc = projectFile("glasses", "src/main/java/com/balni/yttranslate/glasses/HudActivity.kt").readText()
        assertTrue(hudSrc.contains("class HudActivity : AppCompatActivity()"))
        val hudViewSrc = projectFile("glasses", "src/main/java/com/balni/yttranslate/glasses/HudView.kt").readText()
        assertTrue(hudViewSrc.contains("class HudView"))
        // 안경 앱은 별도 앱 ID· version 1.1 (versionCode 2, 2026-12-19)
        val gBuild = projectFile("glasses", "build.gradle.kts").readText()
        assertTrue(gBuild.contains("applicationId = \"com.balni.yttranslate.glasses\""))
        assertTrue(gBuild.contains("versionCode = 2"))
        assertTrue(gBuild.contains("versionName = \"1.1\""))
        val gThemes = projectFile("glasses", "src/main/res/values/themes.xml").readText()
        assertTrue(gThemes.contains("<style name=\"Theme.BalniYtTranslateGlasses\" parent=\"Theme.AppCompat.NoActionBar\">"))
        val gStrings = projectFile("glasses", "src/main/res/values/strings.xml").readText()
        assertTrue(gStrings.contains("<string name=\"app_name\">Balni 유튜브영상번역 안경</string>"))
        // 안경 앱에는 TTS 가 없다 (한국어 더빙 없음)
        assertFalse("안경 앱은 TTS(더빙)를 쓰지 않는다", hudSrc.contains("TextToSpeech"))
        assertFalse(hudSrc.contains("speak("))
    }

    @Test
    fun `안경_화면은_상단_자막만_그리고_HudView에_TTS가_없다`() {
        val src = projectFile("glasses", "src/main/java/com/balni/yttranslate/glasses/HudView.kt").readText()
        assertTrue(src.contains("HudLayoutEngine.build("))
        assertFalse(src.contains("TextToSpeech"))
        // 테마: 검정 배경(투과형 안경에서 검은 부분은 투명하게 보인다)
        val gThemes = projectFile("glasses", "src/main/res/values/themes.xml").readText()
        assertTrue(gThemes.contains("@android:color/black"))
    }
}
