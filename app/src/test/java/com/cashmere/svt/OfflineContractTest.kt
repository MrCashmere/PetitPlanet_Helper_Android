package com.cashmere.svt

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class OfflineContractTest {
    private val sources = File(mainDir, "java").walkTopDown().filter { it.extension == "kt" }.toList()
    private fun body(f: File) = f.readText().replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
        .lineSequence().filterNot { it.trimStart().startsWith("//") }.joinToString("\n")

    @Test fun manifestRequestsOnlyNetworkPermissionsAndExposesOnlyLauncher() {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(mainDir, "AndroidManifest.xml"))
        val elements = doc.getElementsByTagName("*")
        val perms = (0 until elements.length)
            .map { elements.item(it) }
            .filter { it.nodeName == "uses-permission" }
            .mapNotNull { it.attributes.getNamedItem("android:name")?.nodeValue }
            .toSet()
        assertEquals(
            setOf("android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE"),
            perms
        )
        assertEquals(1, doc.getElementsByTagName("activity").length)
        assertEquals(0, doc.getElementsByTagName("data").length)
        assertEquals(0, doc.getElementsByTagName("service").length)
    }

    @Test fun trackedSourcesAndGradleContainZeroLeakedExternalConfigOrPrivateRefs() {
        val appRoot = requireNotNull(mainDir.canonicalFile.parentFile?.parentFile)
        val projectRoot = requireNotNull(appRoot.parentFile)
        val srcRoot = File(appRoot, "src")
        val gradleFile = File(appRoot, "build.gradle.kts")
        val exampleFile = File(projectRoot, "api.local.properties.example")
        assertTrue("Missing src dir: $srcRoot", srcRoot.isDirectory)
        assertTrue("Missing app/build.gradle.kts: $gradleFile", gradleFile.isFile)
        assertTrue("Missing api.local.properties.example: $exampleFile", exampleFile.isFile)
        val files = srcRoot.walkTopDown().filter { it.isFile }.toList() + listOf(gradleFile, exampleFile)
        val forbiddenHosts = listOf(
            listOf("mihoyo", "com").joinToString("."),
            listOf("miyoushe", "com").joinToString("."),
            listOf("geetest", "com").joinToString(".")
        )
        val localSecretValues = File(projectRoot, "api.local.properties").takeIf { it.isFile }
            ?.readLines()
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() && !it.startsWith("#") && '=' in it }
            ?.map { it.substringAfter('=').trim() }
            ?.filter { v ->
                (v.length >= 9 || v.any { it in "/._0123456789" }) &&
                    !v.startsWith("PLACEHOLDER_") &&
                    !v.contains(".example.invalid") &&
                    !Regex("""^\d+\.\d+\.\d+$""").matches(v)
            }
            ?.distinct()
            .orEmpty()
        val hardcodedUrl = Regex("""https?://[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}""")
        val binaryExts = setOf("png", "jpg", "jpeg", "webp", "ico")
        files.filter { it.extension.lowercase() !in binaryExts }.forEach { f ->
            val content = f.readText()
            forbiddenHosts.forEach { host ->
                assertFalse("Leaked host in ${f.relativeTo(projectRoot)}: $host", content.contains(host, ignoreCase = true))
            }
            localSecretValues.forEach { secret ->
                assertFalse("Leaked local config value in ${f.relativeTo(projectRoot)}", content.contains(secret))
            }
            if (f.canonicalPath.startsWith(mainDir.canonicalPath) && f.extension.lowercase() in setOf("kt", "java", "html", "js")) {
                assertFalse("Hardcoded URL in ${f.relativeTo(projectRoot)}", hardcodedUrl.containsMatchIn(content))
            }
        }
    }

    @Test fun captchaAssetsHaveNoHardcodedScriptSourcesOrAutoSolveLogic() {
        val captchaDir = File(mainDir, "assets/captcha")
        val v3 = File(captchaDir, "geetest_v3.html").readText()
        val v4 = File(captchaDir, "geetest_v4.html").readText()
        for ((name, text) in listOf("geetest_v3.html" to v3, "geetest_v4.html" to v4)) {
            assertFalse("Hardcoded script src in $name", Regex("""<script[^>]+src\s*=""", RegexOption.IGNORE_CASE).containsMatchIn(text))
        }
        val autoSolvePattern = Regex("""(?i)(ocr|tesseract|opencv|yolo|2captcha|anticaptcha|solveCaptcha|autoSolve|autoDrag|simulateTrack|BezierTrack|dispatchTouchEvent)""")
        val allTextFiles = mainDir.canonicalFile.walkTopDown()
            .filter { it.isFile && it.extension in setOf("kt", "java", "html", "js", "xml") }
            .toList()
        allTextFiles.forEach { f ->
            val text = if (f.extension == "kt") body(f) else f.readText()
            assertFalse("Forbidden auto-captcha reference in ${f.name}", autoSolvePattern.containsMatchIn(text))
        }
    }

    @Test fun engineeringTermsStayOffScreen() {
        val forbidden = Regex("""["][^"\n]*(?:红线|工程口径|未建模|门禁|实时模糊|RuntimeShader|AGSL|WebView|DataStore|调试模式|性能档位|模糊开关|卡片沾色)[^"\n]*["]""")
        sources.filter { it.parentFile?.name == "ui" }.forEach { assertFalse(it.name, forbidden.containsMatchIn(body(it))) }
    }

    @Test fun disclaimerIsExactlyTheFourSourceSentences() {
        val settings = body(sources.single { it.name == "Settings.kt" })
        val block = settings.substringAfter("val disclaimer=listOf(").substringBefore("\n)")
        val lines = Regex("\"([^\"\n]+)\"").findAll(block).map { it.groupValues[1] }.toList()
        assertEquals(
            listOf(
                "本应用「星谷小帮手」为个人独立开发的辅助工具，图鉴资料本机离线可用。",
                "可选的米游社账号登录、战绩查询与礼包兑换仅在用户主动操作时发起。",
                "本应用与上海米哈游网络科技股份有限公司及其关联公司无任何关联。",
                "本应用并非官方出品，未获得其授权、赞助或背书。"
            ),
            lines
        )
        assertTrue(settings.contains("disclaimer.forEach { Label(it"))
    }

    @Test fun solidCardAndMotionContracts() {
        val card = body(sources.single { it.name == "Surfaces.kt" }).substringAfter("fun SolidCard(").substringBefore("fun ExpressiveBentoCard(")
        assertTrue(card.contains("background(palette.cardSurface.c)"))
        assertTrue("border(1.dp, outline, shape)" in card && "outline = palette.outlineSoft.c" in card)
        assertEquals(1, Regex("""RoundedCornerShape\(""").findAll(card).count())
        assertTrue("remember(corners) { RoundedCornerShape(corners.dp) }" in card)
        assertTrue("onDrawWithContent" in card)
        assertFalse(card.contains("drawBackdrop") || card.contains(".blur("))
        val pill = source("Surfaces.kt").substringAfter("fun Pill(").substringBefore("fun MorphingCopyButton(")
        for (component in listOf(card, pill)) {
            val readOnly = component.substringBefore("} else {")
            assertTrue("if (onClick == null)" in readOnly)
            assertFalse("MutableInteractionSource" in readOnly || "animate" in readOnly)
            val press = component.substringAfter("} else {")
            assertTrue(press.indexOf(".clickable(") in 0 until press.indexOf(".graphicsLayer"))
            assertTrue("indication = null" in press)
        }
        val scene = source("ValleyCanvas.kt")
        assertTrue("if (visible && active) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED)" in scene)
        assertTrue("delta >= 33_000_000L" in scene)
        val glass = source("LiquidGlass.kt")
        assertTrue("Build.VERSION.SDK_INT >= 31) Modifier.drawBackdrop(" in glass)
        assertTrue("val useLens = Build.VERSION.SDK_INT >= 33 && height > 0.01f && amount > 0.01f" in glass)
        assertTrue("if (useLens) lens(" in glass && "highlight = if (useLens)" in glass)
    }

    private fun source(name: String) = body(sources.single { it.name == name })

    @Test fun dashboardOmitsRecipeApplianceChips() {
        val dashboard = source("Dashboard.kt")
        for (sourceToken in listOf("appliances", "\"煮锅\"", "\"榨汁机\"", "\"烤箱\"")) {
            assertFalse("Dashboard renders recipe appliance chips via $sourceToken", sourceToken in dashboard)
        }
    }

    @Test fun homeAndSubpagesRecordOnlyTheirOwnContent() {
        val activity = source("MainActivity.kt")
        val frame = source("ScreenFrame.kt")
        assertFalse(".layerBackdrop(homeSource)" in activity)
        assertTrue("LocalHomeBackdrop provides homeSource" in activity)
        assertTrue("if (chrome.back == null) LocalHomeBackdrop.current else null" in frame)
        assertTrue("if (chrome.captureBackdrop) Modifier.layerBackdrop(source)" in frame)
        assertTrue("!state.isScrollInProgress" in frame && "!transition.isRunning" in activity)
        assertFalse("IntrinsicSize" in source("Dashboard.kt"))
    }

    @Test fun outgoingPagesAndClosingSearchReleaseInput() {
        val activity = source("MainActivity.kt")
        assertTrue("tween<T>(150, easing = CubicBezierEasing(0.3f, 0f, 1f, 1f))" in activity)
        val transitions = activity.substringAfter("transitionSpec = {").substringBefore("}) { screen")
        assertTrue("}.apply { targetContentZIndex = 1f }" in transitions)
        val exits = Regex("""(?:slideOutHorizontally|slideOutVertically|scaleOut|fadeOut)\((\w+)\(""")
            .findAll(transitions).map { it.groupValues[1] }.toList()
        assertEquals(List(7) { "screenExit" }, exits)
        val search = source("M3EMotion.kt").substringAfter("fun SearchContainer(").substringBefore("fun ChangingCount(")
        assertTrue("if (visible) Box(Modifier.fillMaxSize().modalInput()) { content() }" in search)
        assertFalse(".modalInput()" in source("ScreenFrame.kt").substringAfter("fun SearchOverlay(").substringBefore("val LocalHomeBackdrop"))
    }

    @Test fun redemptionCountsComeFromTheBundledList() {
        val data = source("PlanetCodes.kt").substringAfter("val codes = listOf(")
        assertTrue(data.trimStart().startsWith("PlanetCode(\"XBGDGOGO\""))
        assertEquals(22, Regex("""PlanetCode\(""").findAll(data).count())
        assertTrue("codes.count" in source("Dashboard.kt") && "codes.size" in source("Settings.kt"))
    }

    @Test fun firstFrameAndAssetReadersRemainNonBlocking() {
        val activity = source("MainActivity.kt")
        assertTrue(activity.indexOf("GuidebookRepository.preload(") in 0 until activity.indexOf("setContent {"))
        assertFalse(activity.contains("CircularProgressIndicator") || activity.contains("runBlocking"))
        val repo = source("GuidebookRepository.kt")
        assertEquals(2, Regex("""async\(Dispatchers\.IO\)""").findAll(repo).count())
        val model = source("Guidebook.kt")
        assertTrue("com.google.gson.stream.JsonReader" in model)
        for (dom in listOf("JsonObject", "JsonArray", "JsonParser")) assertFalse(dom in model)
    }

    @Test fun dockCapturesItsShellAndGlyphsBeforeDrawingTheLens() {
        val glass = source("LiquidGlass.kt")
        val effects = glass.substringAfter("effects={").substringBefore("highlight =")
        assertEquals(
            listOf("if (blurDp > 0.01f) blur(blurDp.dp.toPx())"),
            effects.lineSequence().map(String::trim).filter { "blur(" in it }.toList()
        )
        assertTrue("depthEffect = depthEffect, chromaticAberration = dispersion" in effects)
        assertTrue("rememberCombinedBackdrop(source, dockBackdrop)" in glass)
        val capture = glass.substringAfter(".layerBackdrop(dockBackdrop)")
        val shell = capture.indexOf(".frostedBar(source, dock)")
        val indicator = capture.indexOf(".alpha(1f - progress)")
        val glyphs = capture.indexOf("DockIcon(i,isActive")
        val lens = capture.indexOf("combined, blurDp = 0f")
        assertTrue(shell >= 0 && shell < indicator && indicator < glyphs && glyphs < lens)
        assertTrue("blurDp = 6f, height = if (dock) 12f else 10f, amount = if (dock) 20f else 16f" in glass)
        assertTrue("depthEffect = false, dispersion = false, tint = frostedTint(palette.dark)" in glass)
        assertTrue(".frostedBar(source, dock = true)" in glass && ".frostedBar(source, dock = true)" in source("ScreenFrame.kt"))
        assertTrue("height = (if (dock) 10f else 6f) * progress, amount = (if (dock) 18f else 10f) * progress" in capture)
        assertTrue(".alpha((progress * 2.4f).coerceIn(0f, 1f))" in capture)
        assertFalse("tabInk" in glass)
    }

    @Test fun detailDefaultsAndBothSheetHostsUseThinGlass() {
        val store = source("ValleyStore.kt")
        assertTrue("thickness: Thickness = Thickness.THIN" in store)
        assertTrue("Thickness.fromStored(values[material] as? String)" in store)
        assertTrue("Thickness.THIN" in source("Settings.kt"))
        val sheet = source("AnimatedGlassSheet.kt")
        assertTrue("RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)" in sheet)
        assertTrue("blurDp = thickness.blur.toFloat(), height = 0f, amount = 0f" in sheet)
        assertFalse("Spacer(Modifier.fillMaxWidth().height(1.dp)" in sheet)
        assertTrue("AnimatedGlassSheet(" in source("GuideScreen.kt") && "AnimatedGlassSheet(" in source("Settings.kt"))
    }

    @Test fun everyFlowRowCentersItsChildrenAndAllControlsUseVectors() {
        sources.filter { it.parentFile?.name == "ui" }.forEach {
            val text = body(it)
            assertFalse(it.name, Regex("[‹›×◒↺⌃⌄✓]").containsMatchIn(text))
            assertFalse(it.name, "StarburstCopyEffect" in text)
            Regex("""FlowRow\(([^{}]*)\)\s*\{""").findAll(text).forEach { row ->
                assertTrue(it.name, "itemVerticalAlignment = Alignment.CenterVertically" in row.groupValues[1])
            }
        }
    }

    @Test fun assetsAndIconsAreStandalone() {
        val assets = File(mainDir, "assets/data")
        assertEquals(setOf("planet-recipes.json", "planet-catalog.json"), assets.list()!!.toSet())
        val tokens = File(mainDir, "res/mipmap-anydpi-v26/ic_launcher.xml").readText()
        for (layer in listOf("foreground", "background")) {
            assertTrue("@mipmap/ic_valley_$layer" in tokens)
            for (density in listOf("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"))
                assertTrue(File(mainDir, "res/mipmap-$density/ic_valley_$layer.png").length() > 0)
        }
        val build = File(requireNotNull(mainDir.canonicalFile.parentFile?.parentFile?.parentFile), "build.gradle.kts").readText()
        assertFalse(build.contains("../"))
    }
}
