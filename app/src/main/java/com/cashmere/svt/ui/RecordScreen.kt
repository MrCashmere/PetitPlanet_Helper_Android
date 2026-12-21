@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.cashmere.svt.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cashmere.svt.miyoushe.*
import com.cashmere.svt.model.mixColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

@Composable
fun RecordScreen(
    chrome: Chrome,
    snapshot: AccountSnapshot,
    authRepository: AuthRepository,
    recordRepository: PlanetRecordRepository,
    onOpenLogin: () -> Unit
) {
    var roles by remember(snapshot.activeKey, snapshot.revision) {
        mutableStateOf(authRepository.cachedRoles(ExternalApiConfig.planetGameBiz).orEmpty())
    }
    var selectedRoleId by remember(snapshot.activeKey) { mutableStateOf("") }
    var loadedOverview by remember(snapshot.activeKey) { mutableStateOf<PlanetRecordOverview?>(null) }
    var loading by remember(snapshot.activeKey, selectedRoleId) { mutableStateOf(false) }
    var errorMessage by remember(snapshot.activeKey, selectedRoleId) { mutableStateOf("") }
    var refreshNonce by remember(snapshot.activeKey, selectedRoleId) { mutableIntStateOf(0) }

    val activeRole = remember(roles, selectedRoleId) {
        roles.firstOrNull { "${it.region}:${it.roleId}" == selectedRoleId }
            ?: roles.firstOrNull { it.isChosen }
            ?: roles.firstOrNull()
    }
    val activeRoleKey = activeRole?.let { "${it.region}:${it.roleId}" }.orEmpty()

    val overview = loadedOverview?.takeIf { it.belongsTo(activeRole) }

    LaunchedEffect(snapshot.loggedIn, snapshot.activeKey, selectedRoleId, refreshNonce) {
        if (!snapshot.loggedIn) {
            roles = emptyList()
            loadedOverview = null
            errorMessage = ""
            return@LaunchedEffect
        }
        loading = true
        errorMessage = ""
        val force = refreshNonce > 0
        try {
            val loadedRoles = authRepository.loadBoundRoles(ExternalApiConfig.planetGameBiz, force = force)
            coroutineContext.ensureActive()
            roles = loadedRoles
            val target = loadedRoles.firstOrNull { "${it.region}:${it.roleId}" == selectedRoleId }
                ?: loadedRoles.firstOrNull { it.isChosen }
                ?: loadedRoles.firstOrNull()
            val result = target?.let { recordRepository.loadOverview(it, forceRefresh = force) }
            coroutineContext.ensureActive()
            loadedOverview = result
        } catch (err: CancellationException) {
            throw err
        } catch (err: Throwable) {
            coroutineContext.ensureActive()
            errorMessage = err.toMiyousheException().userText
        } finally {
            if (coroutineContext.isActive) loading = false
        }
    }

    val p = palette
    val wheatInt = if (p.dark) 0xFFF2BC74.toInt() else 0xFFD99B38.toInt()
    val mossInt = if (p.dark) 0xFF8CD492.toInt() else 0xFF74B87A.toInt()
    val wheat = wheatInt.c
    val moss = mossInt.c

    fun tint(accentInt: Int): Color =
        mixColor(p.cardSurface, accentInt, if (p.dark) .18f else .16f).c

    fun ink(accentInt: Int, bgColor: Color): Color {
        val candidate = mixColor(p.textPrimary, accentInt, if (p.dark) .80f else .45f)
        val fgLum = relativeLuminance(candidate) + 0.05
        val bgLum = relativeLuminance(bgColor.toArgb()) + 0.05
        if (max(fgLum, bgLum) >= 4.5 * min(fgLum, bgLum)) return candidate.c
        return if (bgLum >= 4.5 * 0.05) Color.Black else Color.White
    }

    ScreenFrame(chrome) {
        if (!snapshot.loggedIn) {
            item {
                SolidCard(Modifier.fillMaxWidth(), corners = 26, padding = 20) {
                    Column(
                        Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StarValleyEmblemCanvas(5, 64.dp)
                        Label("星谷战绩", 20, weight = FontWeight.Bold)
                        Label("登录后可查看星球入住天数、露卡树等级、友邻好感与万象收藏进度。", 13, p.textSecondary.c)
                        Pill("前往登录", selected = true, icon = Symbol.Person, onClick = onOpenLogin)
                    }
                }
            }
            return@ScreenFrame
        }

        item {
            SolidCard(Modifier.fillMaxWidth(), corners = 24, padding = 14) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val avatarUrl = overview?.avatarUrl.orEmpty()
                    if (avatarUrl.isNotEmpty()) {
                        RemoteImage(
                            url = avatarUrl,
                            contentDescription = null,
                            modifier = Modifier.size(44.dp).clip(CircleShape).border(1.dp, moss.copy(alpha = .5f), CircleShape),
                            fallback = { StarValleyEmblemCanvas(5, 44.dp) }
                        )
                    } else {
                        StarValleyEmblemCanvas(5, 44.dp)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            overview?.roleName?.ifEmpty { activeRole?.nickname.orEmpty() }.orEmpty().ifEmpty { "星布谷地角色" },
                            color = p.textPrimary.c,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val infoLine = buildList {
                            activeRole?.regionName?.ifEmpty { activeRole.region }?.let { if (it.isNotEmpty()) add(it) }
                            val level = overview?.level?.takeIf { it > 0 } ?: activeRole?.level ?: 0
                            if (level > 0) add("Lv.$level")
                            activeRole?.roleId?.let { if (it.isNotEmpty()) add("UID $it") }
                        }.joinToString(" · ")
                        if (infoLine.isNotEmpty()) Label(infoLine, 12, p.textSecondary.c, mono = true)
                    }
                    RoundAction(Symbol.Refresh, "刷新战绩") { if (!loading) refreshNonce++ }
                }
                if (roles.size > 1) {
                    FlowRow(
                        itemVerticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        roles.forEach { role ->
                            val key = "${role.region}:${role.roleId}"
                            Pill(role.nickname.ifEmpty { role.roleId }, selected = key == activeRoleKey, size = 12) {
                                if (key != activeRoleKey) loadedOverview = null
                                selectedRoleId = key
                            }
                        }
                    }
                }
            }
        }

        if (loading && overview == null) {
            item {
                SolidCard(Modifier.fillMaxWidth(), corners = 24, padding = 20) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Label("正在读取星谷战绩…", 14, p.textSecondary.c)
                    }
                }
            }
            return@ScreenFrame
        }

        if (errorMessage.isNotEmpty()) {
            item {
                SolidCard(Modifier.fillMaxWidth(), corners = 24, padding = 16) {
                    Label(errorMessage, 14, p.danger.c)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("重试", ink = p.onPrimaryContainer.c, fill = p.primaryContainer.c, icon = Symbol.Refresh) {
                            refreshNonce++
                        }
                        if (errorMessage.contains("登录")) {
                            Pill("重新登录", selected = true, icon = Symbol.Person, onClick = onOpenLogin)
                        }
                    }
                }
            }
        }

        if (!loading && activeRole == null && errorMessage.isEmpty()) {
            item {
                SolidCard(Modifier.fillMaxWidth(), corners = 24, padding = 20) {
                    Label("当前账号未绑定星布谷地角色", 15, weight = FontWeight.SemiBold)
                    Label("请确认已绑定国服角色后点击刷新。", 13, p.textSecondary.c)
                }
            }
            return@ScreenFrame
        }

        val planet = overview ?: return@ScreenFrame
        if (!planet.nativeAvailable) {
            item {
                SolidCard(Modifier.fillMaxWidth(), corners = 24, padding = 20) {
                    Label(planet.fallbackHint.ifEmpty { "暂时无法读取星布谷地战绩，请稍后重试。" }, 14, p.textSecondary.c)
                    Pill("重新加载", selected = true, icon = Symbol.Refresh) { refreshNonce++ }
                }
            }
            return@ScreenFrame
        }

        // 1. Planet overview card
        val planetName = listOf(planet.galaxyName.trim(), planet.mainLandName.trim()).filter { it.isNotEmpty() }.joinToString(" · ")
        val scoreMetric = when {
            planet.codexScore >= 0 -> "图鉴评分" to planet.codexScore.toString()
            planet.houseScore >= 0 -> "房屋评分" to planet.houseScore.toString()
            planet.achievementScore >= 0 -> "成就评分" to planet.achievementScore.toString()
            else -> null
        }
        val metrics = buildList {
            if (planet.loginDays >= 0) add(Triple("已入住天数", planet.loginDays.toString(), wheatInt))
            if (planet.planetTreeLevel >= 0) add(Triple("露卡树等级", "Lv.${planet.planetTreeLevel}", mossInt))
            scoreMetric?.let { add(Triple(it.first, it.second, wheatInt)) }
        }
        if (planetName.isNotEmpty() || planet.backgroundUrl.isNotEmpty() || metrics.isNotEmpty()) {
            item {
                val shape = RoundedCornerShape(24.dp)
                Column(
                    Modifier.fillMaxWidth().clip(shape).background(p.cardSurface.c)
                        .border(1.dp, p.outlineSoft.c, shape)
                ) {
                    if (planetName.isNotEmpty() || planet.backgroundUrl.isNotEmpty()) {
                        val bannerHeight = if (planet.backgroundUrl.isNotEmpty()) 116.dp else 74.dp
                        Box(Modifier.fillMaxWidth().height(bannerHeight), contentAlignment = Alignment.BottomStart) {
                            if (planet.backgroundUrl.isNotEmpty()) {
                                RemoteImage(
                                    url = planet.backgroundUrl,
                                    contentDescription = null,
                                    modifier = Modifier.matchParentSize(),
                                    contentScale = ContentScale.Crop,
                                    alpha = if (p.dark) .66f else .84f,
                                    fallback = { RecordBannerBackdropCanvas(Modifier.fillMaxSize()) }
                                )
                            } else {
                                RecordBannerBackdropCanvas(Modifier.matchParentSize())
                            }
                            Box(
                                Modifier.matchParentSize().background(
                                    Brush.verticalGradient(
                                        0f to wheat.copy(alpha = .08f),
                                        .42f to p.cardSurface.c.copy(alpha = .12f),
                                        1f to p.cardSurface.c
                                    )
                                )
                            )
                            if (planetName.isNotEmpty()) {
                                val pillBg = tint(wheatInt)
                                val pillInk = ink(wheatInt, pillBg)
                                Text(
                                    planetName,
                                    color = pillInk,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = if (metrics.isNotEmpty()) 4.dp else 12.dp)
                                        .clip(CircleShape).background(pillBg).padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                    if (metrics.isNotEmpty()) {
                        Row(
                            Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            metrics.forEach { (label, value, accentInt) ->
                                val bg = tint(accentInt)
                                val fg = ink(accentInt, bg)
                                Column(
                                    Modifier.weight(1f).heightIn(min = 70.dp).clip(RoundedCornerShape(22.dp))
                                        .background(bg).padding(horizontal = 6.dp, vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(label, color = fg, fontSize = 11.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, maxLines = 1)
                                    Text(
                                        value,
                                        color = fg,
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Neighbors card (5-col grid)
        if (planet.neighbors.isNotEmpty()) {
            item {
                SolidCard(Modifier.fillMaxWidth(), corners = 24, padding = 14) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Label("我的友邻", 17, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Pill("${planet.neighbors.size}", ink = ink(mossInt, tint(mossInt)), fill = tint(mossInt), size = 12, bold = true)
                    }
                    planet.neighbors.chunked(5).forEach { rowItems ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            rowItems.forEach { item ->
                                Column(
                                    Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        Modifier.size(44.dp).clip(CircleShape).background(p.subtlePillFill.c)
                                            .border(1.dp, moss.copy(alpha = .50f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (item.icon.isNotEmpty()) {
                                            RemoteImage(
                                                url = item.icon,
                                                contentDescription = item.name,
                                                modifier = Modifier.fillMaxSize().clip(CircleShape),
                                                fallback = { M3Icon(Symbol.Person, moss, Modifier.size(20.dp)) }
                                            )
                                        } else {
                                            M3Icon(Symbol.Person, moss, Modifier.size(20.dp))
                                        }
                                    }
                                    if (item.name.isNotEmpty()) {
                                        Text(
                                            item.name,
                                            color = p.textPrimary.c,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                    if (item.favorLevel >= 0) {
                                        val badgeBg = tint(mossInt)
                                        Text(
                                            "Lv.${item.favorLevel}",
                                            color = ink(mossInt, badgeBg),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            style = TextStyle(fontFeatureSettings = "tnum"),
                                            modifier = Modifier.clip(CircleShape).background(badgeBg).padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            repeat(5 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }

        // 3. Collection card
        val codexPct = PlanetRecordRepository.collectionPercent(planet.codexPercent, planet.codexCur, planet.codexTotal)
        if (planet.codexTotal > 0 || planet.codexCur >= 0 || planet.codexPercent >= 0 || planet.codexScore >= 0 || planet.categories.isNotEmpty()) {
            item {
                SolidCard(Modifier.fillMaxWidth(), corners = 24, padding = 14) {
                    Label("万象收藏", 17, weight = FontWeight.Bold)
                    if (planet.codexTotal > 0 || planet.codexCur >= 0 || planet.codexPercent >= 0 || planet.codexScore >= 0) {
                        val wheatBg = tint(wheatInt)
                        val wheatInk = ink(wheatInt, wheatBg)
                        val summaryStart = mixColor(p.cardSurface, wheatInt, if (p.dark) .15f else .10f).c
                        val summaryEnd = mixColor(p.cardSurface, mossInt, if (p.dark) .13f else .08f).c
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                                .background(Brush.horizontalGradient(listOf(summaryStart, summaryEnd)))
                                .border(1.dp, wheat.copy(alpha = if (p.dark) .24f else .18f), RoundedCornerShape(18.dp))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (planet.codexTotal > 0 || planet.codexCur >= 0 || planet.codexPercent >= 0) {
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (planet.codexTotal > 0 && codexPct >= 0.0) {
                                        PlanetScallopGauge(
                                            progress = (codexPct / 100.0).toFloat(),
                                            valueText = "${formatPercent(codexPct)}%",
                                            subText = "收集度",
                                            accentColor = wheatInk,
                                            containerColor = wheatBg,
                                            onContainerColor = wheatInk,
                                            gaugeSize = 104.dp
                                        )
                                    } else if (codexPct >= 0.0) {
                                        Label("收集度 ${formatPercent(codexPct)}%", 14, p.textPrimary.c, FontWeight.SemiBold)
                                    }
                                    val countText = PlanetRecordRepository.collectionCount(planet.codexCur, planet.codexTotal)
                                    if (countText.isNotEmpty()) {
                                        Label(countText, 14, p.textPrimary.c, FontWeight.Bold, mono = true)
                                    }
                                }
                            }
                            if (planet.codexScore >= 0) {
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Label("图鉴总分", 12, p.textSecondary.c)
                                    Text(
                                        planet.codexScore.toString(),
                                        color = ink(wheatInt, p.cardSurface.c),
                                        fontSize = 26.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                }
                            }
                        }
                    }

                    planet.categories.chunked(2).forEachIndexed { rowIdx, pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEachIndexed { colIdx, cat ->
                                val idx = rowIdx * 2 + colIdx
                                val accentInt = if (idx % 2 == 0) mossInt else wheatInt
                                val catTint = tint(accentInt)
                                val catCardBg = mixColor(p.cardSurface, accentInt, if (p.dark) .14f else .10f).c
                                val catInk = ink(accentInt, catCardBg)
                                val catPct = PlanetRecordRepository.collectionPercent(cat.percent, cat.cur, cat.total)
                                Column(
                                    Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                                        .background(catCardBg)
                                        .border(1.dp, accentInt.c.copy(alpha = if (p.dark) .22f else .16f), RoundedCornerShape(18.dp))
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (cat.icon.isNotEmpty()) {
                                            Box(
                                                Modifier.size(32.dp).clip(CircleShape).background(catTint),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                RemoteImage(
                                                    url = cat.icon,
                                                    contentDescription = cat.name,
                                                    modifier = Modifier.size(28.dp).clip(CircleShape),
                                                    fallback = { M3Icon(Symbol.Trophy, catInk, Modifier.size(16.dp)) }
                                                )
                                            }
                                        }
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                cat.name.ifEmpty { "收藏" },
                                                color = p.textPrimary.c,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val metricText = when {
                                                cat.cur >= 0 -> PlanetRecordRepository.collectionCount(cat.cur, cat.total)
                                                catPct >= 0.0 -> "${formatPercent(catPct)}%"
                                                cat.total > 0 -> "总数 ${cat.total}"
                                                else -> ""
                                            }
                                            if (metricText.isNotEmpty()) {
                                                Text(
                                                    metricText,
                                                    color = catInk,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    style = TextStyle(fontFeatureSettings = "tnum")
                                                )
                                            }
                                        }
                                    }
                                    if (cat.total > 0 && catPct >= 0.0) {
                                        PlanetWavyProgressBar(
                                            progress = (catPct / 100.0).toFloat(),
                                            activeColor = catInk,
                                            trackColor = mixColor(p.cardSurface, accentInt, if (p.dark) .28f else .22f).c,
                                            barHeight = 14.dp
                                        )
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

private fun formatPercent(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString() else String.format(java.util.Locale.US, "%.1f", value)

private fun relativeLuminance(argb: Int): Double {
    fun channel(shift: Int): Double {
        val c = ((argb ushr shift) and 0xFF) / 255.0
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
}
