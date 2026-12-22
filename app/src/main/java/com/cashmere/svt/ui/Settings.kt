@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.cashmere.svt.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import com.cashmere.svt.Actions
import com.cashmere.svt.BuildConfig
import com.cashmere.svt.miyoushe.AccountSnapshot
import com.cashmere.svt.model.*
import com.cashmere.svt.store.Records

@Composable
private fun Swatch(name: String,hex: String,selected: Boolean,modifier: Modifier=Modifier,onClick: () -> Unit) {
    val ink=rgb(hex)
    Column(modifier.clip(RoundedCornerShape(18.dp)).clickable(remember { MutableInteractionSource() },null,onClick=onClick)
        .semantics { this.selected=selected }.padding(5.dp),horizontalAlignment=Alignment.CenterHorizontally) {
        Box(Modifier.size(34.dp).background(ink.c,CircleShape),contentAlignment=Alignment.Center) {
            if (selected) M3Icon(Symbol.Check, onAccentColor(ink).c, Modifier.size(18.dp))
        }
        Label(name,12)
    }
}

@Composable
fun ThemeSettingsPane(
    chrome: Chrome,
    accent: Accent,
    account: AccountSnapshot,
    actions: Actions,
    openLogin: () -> Unit,
    openRecord: () -> Unit,
    about: () -> Unit
) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var input by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    val sheet = rememberGlassSheetState()
    ScreenFrame(chrome,covered=adding,sheet=sheet,overlay={ source ->
        AnimatedGlassSheet(Unit.takeIf { adding }, sheet, source, Thickness.THIN, { adding=false }, fixed=false,
            header = { Label("新增主题色",20,weight=FontWeight.Bold) }) {
            val valid=normalizeHex(input)
            val confirm = {
                if (valid != null && !saving) {
                    val submitted = input
                    saving = true
                    actions.accent(complete = { saved ->
                        saving = false
                        if (saved && input == submitted) adding = false
                    }) { it.add(valid) }
                }
            }
            val focus=remember { FocusRequester() }
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(34.dp).background(rgb(valid ?: accent.hex).c,CircleShape))
                OutlinedTextField(input,{ input=it.uppercase() },Modifier.weight(1f).focusRequester(focus),singleLine=true,
                    label={ Label("RRGGBB") },isError=input.isNotEmpty() && valid==null,
                    keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Ascii,imeAction=ImeAction.Done),
                    keyboardActions=KeyboardActions(onDone={ confirm() }))
            }
            if (input.isNotEmpty() && valid==null) Label("请输入 6 位十六进制色值",13,palette.danger.c)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End) {
                TextButton(onClick={ adding=false }) { Label("取消") }
                Button(onClick=confirm,enabled=valid!=null) { Text("确定") }
            }
            LaunchedEffect(Unit) { focus.requestFocus() }
        }
    }) {
        item {
            ExpressiveBentoCard(false, Modifier.fillMaxWidth(), openLogin) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(palette.primaryContainer.c), contentAlignment = Alignment.Center) {
                        M3Icon(Symbol.Person, palette.onPrimaryContainer.c, Modifier.size(22.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Label("米游社账号", 17, weight = FontWeight.Bold)
                            Pill(
                                if (account.loggedIn) "已登录" else "未登录",
                                ink = if (account.loggedIn) palette.online.c else palette.textSecondary.c,
                                fill = if (account.loggedIn) palette.online.c.copy(alpha = .15f) else palette.subtlePillFill.c,
                                size = 10,
                                bold = account.loggedIn
                            )
                        }
                        val sub = if (account.loggedIn) {
                            listOf(account.nickname.ifEmpty { "米游社用户" }, account.bbsUid.takeIf { it.isNotEmpty() }?.let { "UID $it" }.orEmpty())
                                .filter { it.isNotEmpty() }.joinToString(" · ")
                        } else "扫码、短信或 Cookie 登录以使用战绩与兑换"
                        Label(sub, 13, palette.textSecondary.c)
                    }
                    M3Icon(Symbol.ChevronRight)
                }
            }
        }
        item {
            ExpressiveBentoCard(false, Modifier.fillMaxWidth(), openRecord) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StarValleyEmblemCanvas(5, 44.dp)
                    Column(Modifier.weight(1f)) {
                        Label("星谷战绩", 17, weight = FontWeight.Bold)
                        Label(
                            if (account.loggedIn) "查看星球概览、友邻好感与万象收藏" else "登录后可同步星球数据",
                            13, palette.textSecondary.c
                        )
                    }
                    M3Icon(Symbol.ChevronRight)
                }
            }
        }
        item { ThemePreview(accent) }
        item { SolidCard(Modifier.fillMaxWidth(),padding=14) {
            Label("预设主题色",17,weight=FontWeight.Bold)
            Row { presets.forEach { preset ->
                Swatch(preset.label,preset.hex,preset.key==accent.key,Modifier.weight(1f)) { actions.accent { it.copy(key=preset.key) } }
            } }
        } }
        item { SolidCard(Modifier.fillMaxWidth(),padding=14) {
            Label("自定义主题色",17,weight=FontWeight.Bold)
            FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(4.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                accent.saved.forEach { hex ->
                    Box(Modifier.width(88.dp),contentAlignment=Alignment.Center) {
                        Swatch("#$hex",hex,accent.key=="custom" && hex==accent.hex) { actions.accent { it.add(hex) } }
                        Box(Modifier.align(Alignment.TopEnd).size(26.dp).clip(CircleShape).background(palette.subtlePillFill.c)
                            .semantics { contentDescription="删除 #$hex" }.clickable(remember { MutableInteractionSource() },null) {
                                actions.accent { it.remove(hex) }
                            },contentAlignment=Alignment.Center) { M3Icon(Symbol.Close, palette.textPrimary.c, Modifier.size(14.dp)) }
                    }
                }
                Pill("新增",ink=palette.primary.c, icon = Symbol.Add) { input=""; adding=true }
            }
        } }
        item { ExpressiveBentoCard(false,Modifier.fillMaxWidth(),about) {
            val p=palette
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Canvas(Modifier.size(44.dp)) {
                    val u=size.width/56
                    scale(u,u,Offset.Zero) { translate(28f,28f) {
                        organic(0f,0f,27f,10,.09f,0f,p.primaryContainer.c)
                        scale(.70f,.70f,Offset.Zero) { sprout(0f, p.primary.c, mixColor(rgb("3FA77A"), p.primary, .24f).c) }
                    } }
                }
                Column(Modifier.weight(1f)) {
                    Label("关于",17,weight=FontWeight.Bold); Label("星谷小帮手 · v${BuildConfig.VERSION_NAME}",13,p.textSecondary.c)
                }
                M3Icon(Symbol.ChevronRight)
            }
        } }
    }
}

val disclaimer=listOf(
    "本应用「星谷小帮手」为个人独立开发的辅助工具，图鉴资料本机离线可用。",
    "可选的米游社账号登录、战绩查询与礼包兑换仅在用户主动操作时发起。",
    "本应用与上海米哈游网络科技股份有限公司及其关联公司无任何关联。",
    "本应用并非官方出品，未获得其授权、赞助或背书。"
)

@Composable
fun AboutScreen(chrome: Chrome,book: Guidebook,ready: Boolean,records: Records) {
    val copy=rememberCopy()
    val version="v${BuildConfig.VERSION_NAME} · ${BuildConfig.VERSION_CODE}"
    val stats=listOf("菜谱图鉴" to (if (ready) "${book.recipes.size} 道" else "…"),"万象图鉴" to (if (ready) "${book.catalog.size} 条" else "…"),
        "花卉杂交" to "$totalCrosses 组","已知兑换码" to "${codes.size} 条")
    ScreenFrame(chrome) {
        item { AboutCelestialCanvas(version) { copy(version,"已复制版本信息") } }
        item { ExpressiveWaveDivider() }
        for (first in listOf(0,2)) item {
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                for (i in first..first+1) SolidCard(Modifier.weight(1f),corners=22,padding=14) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        val accent = rgb(listOf("C38845", "8972BF", "5A9A77", "BC728D")[i])
                        val petals = mixColor(palette.cardSurface, accent, .34f).c
                        Canvas(Modifier.size(18.dp)) {
                            organic(center.x, center.y, size.minDimension * .49f, 8, .10f, 0f, petals)
                            drawCircle(accent.c, radius = size.minDimension * .15f, center = center)
                        }
                        Label(stats[i].first,13,palette.textSecondary.c)
                    }
                    ChangingCount(stats[i].second) { Label(it,20,weight=FontWeight.Bold) }
                }
            }
        }
        item { SolidCard(Modifier.fillMaxWidth(),corners=24,padding=16) {
            InfoRow("应用名称","星谷小帮手"); InfoRow("包名",BuildConfig.APPLICATION_ID)
            InfoRow("版本","${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"); InfoRow("运行方式","离线图鉴 · 可选账号查询")
            InfoRow("本机记录","友邻已解锁 ${records.marked}/$totalGifts · 兑换码已用 ${records.used.size}/${codes.size}")
        } }
        item { SolidCard(Modifier.fillMaxWidth(),corners=24,padding=16) {
            Label("独立声明",15,weight=FontWeight.SemiBold)
            disclaimer.forEach { Label(it,13,palette.textSecondary.c) }
        } }
        item { AboutConstellationFooter() }
    }
}
