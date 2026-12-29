package com.cashmere.svt.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.cashmere.svt.miyoushe.AccountSnapshot
import com.cashmere.svt.model.*
import com.cashmere.svt.store.Records

@Composable
fun Dashboard(
    chrome: Chrome,
    book: Guidebook,
    ready: Boolean,
    records: Records,
    account: AccountSnapshot,
    open: (Page,String,String) -> Unit
) {
    val d=LocalDensity.current.density
    val pages=listOf(Page.RECIPES,Page.FLOWERS,Page.NEIGHBORS,Page.CODES,Page.CATALOG)
    val recipeCount = if (ready) book.recipes.size.toString() else "…"
    val catalogCount = if (ready) book.publicCount.toString() else "…"
    val nowMs = rememberCodeTime()
    val unused = codes.count { !it.isExpired(nowMs) && it.code !in records.used }
    val summaries=listOf("共 $recipeCount 道菜谱","${flowers.size} 品种 · $totalCrosses 配方",
        "已解锁 ${records.marked} / $totalGifts","未标记 $unused 条","${catalogGroups.size-1} 大分类")
    val recordSummary = if (account.loggedIn) {
        val label = account.nickname.ifEmpty { account.bbsUid.ifEmpty { "已登录" } }
        "$label · 点击查看星球概览与收藏进度"
    } else {
        "登录米游社后查看星球概览、友邻与万象收藏"
    }
    ScreenFrame(chrome) {
        item { StarValleyHeroCanvas({ if (chrome.state.firstVisibleItemIndex==0) chrome.state.firstVisibleItemScrollOffset/d else 180f },
            "菜谱 $recipeCount · 花卉 ${flowers.size} · 友邻 ${records.marked}/$totalGifts · 图鉴 $catalogCount") }
        item { ExpressiveWaveDivider() }
        item {
            ExpressiveBentoCard(true,Modifier.fillMaxWidth(),{ open(Page.RECORD,"",ALL) }) {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                    StarValleyEmblemCanvas(5,56.dp)
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                            Label(Page.RECORD.title,19,weight=FontWeight.Bold)
                            Pill(
                                if (account.loggedIn) "已登录" else "未登录",
                                ink = if (account.loggedIn) palette.online.c else palette.textSecondary.c,
                                fill = if (account.loggedIn) palette.online.c.copy(alpha = .15f) else palette.subtlePillFill.c,
                                size = 10,
                                bold = account.loggedIn
                            )
                        }
                        Label(recordSummary,13,palette.textSecondary.c)
                    }
                    M3Icon(Symbol.ChevronRight)
                }
            }
        }
        item {
            ExpressiveBentoCard(true,Modifier.fillMaxWidth(),{ open(Page.RECIPES,"",ALL) }) {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                    StarValleyEmblemCanvas(0,56.dp)
                    Column(Modifier.weight(1f)) {
                        Label(Page.RECIPES.title,19,weight=FontWeight.Bold)
                        ChangingCount(summaries[0]) { Label(it,13,palette.textSecondary.c) }
                    }
                    M3Icon(Symbol.ChevronRight)
                }
            }
        }
        for (first in listOf(1,3)) item {
            Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                for (i in first..first+1) ExpressiveBentoCard(false,Modifier.weight(1f).height(if (i < 3) 156.dp else 148.dp),
                    { open(pages[i],"",ALL) }) {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                        StarValleyEmblemCanvas(i)
                        when (i) {
                            1 -> Row(horizontalArrangement=Arrangement.spacedBy(2.dp)) {
                                listOf("EA93AD","F2CA70","C9ACD9","A2CBBD").forEach { Box(Modifier.size(7.dp).background(sw(it),CircleShape)) }
                            }
                            2 -> ExpressiveWavyRing(records.marked,totalGifts)
                            3 -> Box(Modifier.weight(1f).padding(start = 2.dp), contentAlignment = Alignment.TopEnd) {
                                Text(
                                    "国服 ${codes.count { it.region == "国服" }} · 国际 ${codes.count { it.region == "国际服" }}",
                                    Modifier.background(palette.primaryContainer.c, RoundedCornerShape(9.dp))
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                    color = palette.textSecondary.c, fontSize = 10.sp, lineHeight = 13.sp,
                                    fontWeight = FontWeight.Medium, textAlign = TextAlign.Center
                                )
                            }
                            else -> ChangingCount("$catalogCount 条") { Pill(it, fill=palette.primaryContainer.c, size=10) }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Label(pages[i].title,17,weight=FontWeight.Bold)
                    Label(summaries[i],12,palette.textSecondary.c)
                }
            }
        }
    }
}
