@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.cashmere.svt.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.layout
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.*
import com.cashmere.svt.model.*
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class Chrome(val page: Page,val state: LazyListState,val back: (() -> Unit)? = null,
                  val homeTab: Int = 0,val selectTab: (Int) -> Unit = {},val globalSearch: () -> Unit = {},
                  val captureBackdrop: Boolean = true)
data class TabOptions(val options: List<String>,val selected: String,val choose: (String) -> Unit)
@Composable
fun rememberCopy(): (String, String) -> Boolean {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    return remember(context, haptic) {
        { text, message ->
            val copied = text.isNotEmpty() && runCatching {
                val clipboard = requireNotNull(context.getSystemService(ClipboardManager::class.java))
                clipboard.setPrimaryClip(ClipData.newPlainText("星谷小帮手", text))
            }.isSuccess
            if (copied) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            Toast.makeText(context, if (copied) message else "复制失败，请重试", Toast.LENGTH_SHORT).show()
            copied
        }
    }
}

@Composable
fun RoundAction(symbol: Symbol, name: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 1f else 0f, M3EMotion.fastSpatial(), label = "iconPress")
    val shape = RoundedCornerShape((20f - 8f * press).dp)
    Box(modifier.size(40.dp).graphicsLayer { scaleX = 1f - .10f * press; scaleY = scaleX }
        .clip(shape).background(palette.primaryContainer.c.copy(alpha = .78f))
        .clickable(source, null, role = Role.Button, onClick = onClick).semantics { contentDescription = name },
        contentAlignment = Alignment.Center) { M3Icon(symbol, palette.onPrimaryContainer.c, Modifier.size(20.dp)) }
}

@Composable
fun ScreenFrame(chrome: Chrome,tabs: TabOptions?=null,inlineTabs: TabOptions?=null,
                search: (() -> Unit)?=null,covered: Boolean=false, sheet: GlassSheetState? = null,
                rowSpacing: Dp? = null,
                overlay: @Composable BoxScope.(Backdrop) -> Unit = {},
                rows: LazyListScope.() -> Unit) {
    val p=palette
    val bg=p.pageBackground.c
    val homeBackdrop = if (chrome.back == null) LocalHomeBackdrop.current else null
    val source = homeBackdrop ?: rememberLayerBackdrop { drawRect(bg); drawContent() }
    val showDock = LocalDockVisibility.current
    val obscured = covered || sheet?.mounted == true
    SideEffect { if (chrome.back == null) showDock(!obscured) }
    val density=LocalDensity.current
    val state=chrome.state
    BoxWithConstraints(Modifier.fillMaxSize().background(bg)) {
        val rail=maxWidth>=600.dp && chrome.back==null
        val large=chrome.back==null && !rail
        val scroll by remember(state,density) { derivedStateOf {
            if (state.firstVisibleItemIndex>0) 180f else state.firstVisibleItemScrollOffset/density.density
        } }
        val fraction = if (large) (scroll / 56f).coerceIn(0f, 1f) else if (scroll > 4f) 1f else 0f
        val header = when { rail -> 0f; large -> 108f - 44f * fraction; else -> 64f }
        val initialHeader = if (large) 108 else if (rail) 0 else 64
        val top = initialHeader + if (tabs == null) 8 else 60
        val container by animateColorAsState(lerp(bg, p.topBarScrolledSurface.c, fraction),
            M3EMotion.defaultEffects(), label = "barContainer")
        val line by animateFloatAsState(fraction, M3EMotion.defaultEffects(), label = "barHairline")
        val navInset=WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val depthLayer = if (sheet != null && sheet.mounted) Modifier.graphicsLayer {
            val depth = sheet.effectiveProgress
            scaleX = 1f - .032f * depth
            scaleY = scaleX
            transformOrigin = TransformOrigin(.5f, .35f)
            shape = RoundedCornerShape((20f * depth).dp)
            clip = depth > 0f
        } else Modifier
        Box(Modifier.fillMaxSize().then(depthLayer).background(bg)) {
            val insets = Modifier.statusBarsPadding().displayCutoutPadding().padding(start = if (rail) 96.dp else 0.dp)
            val active = LocalCanvasActive.current
            CompositionLocalProvider(LocalCanvasActive provides (active && !obscured && !state.isScrollInProgress)) {
                // Record the full background even behind the rail. Glass controls draw outside this layer.
                val capture = if (chrome.captureBackdrop) Modifier.layerBackdrop(source) else Modifier
                Box(Modifier.fillMaxSize().then(capture).then(insets), contentAlignment = Alignment.TopCenter) {
                    LazyColumn(Modifier.widthIn(max=1080.dp).fillMaxSize(),state=state,
                        contentPadding=PaddingValues(start=16.dp,end=16.dp,top=top.dp,bottom=navInset+96.dp),
                        verticalArrangement=Arrangement.spacedBy(rowSpacing ?: if (chrome.page in listOf(Page.HOME,Page.ME)) 14.dp else 10.dp)) {
                        if (inlineTabs!=null) item(key="species") { Spacer(Modifier.height(44.dp)) }
                        rows()
                    }
                }
            }
            if (inlineTabs != null || tabs != null || search != null) Box(Modifier.fillMaxSize().then(insets),
                contentAlignment = Alignment.TopCenter) {
                if (inlineTabs!=null) {
                    val inlineTabsVisible by remember(state) {
                        derivedStateOf { state.layoutInfo.visibleItemsInfo.any { it.key=="species" } }
                    }
                    val topPx=with(density) { top.dp.roundToPx() }
                    if (inlineTabsVisible) Box(Modifier.widthIn(max=1080.dp).fillMaxWidth()
                        .layout { measurable, constraints ->
                            val placeable=measurable.measure(constraints)
                            layout(placeable.width, placeable.height) {
                                val itemY=state.layoutInfo.visibleItemsInfo.firstOrNull { it.key=="species" }?.offset
                                if (itemY!=null) placeable.placeRelative(0, topPx+itemY)
                            }
                        }
                        .padding(horizontal=16.dp)) {
                        LiquidTopTabs(source,inlineTabs.options,inlineTabs.selected,inlineTabs.choose,Modifier.fillMaxWidth())
                    }
                }
                if (tabs!=null) LiquidTopTabOverlay(source,tabs.options,tabs.selected,tabs.choose,Modifier.offset(y=(header+8).dp))
                if (search!=null) LiquidActionOrb(source,search,Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
            }
            if (!rail) {
                Column(Modifier.fillMaxWidth().background(container).statusBarsPadding()
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))) {
                    Box(Modifier.fillMaxWidth().height(header.dp)) {
                        val title = if (large && chrome.homeTab == 1) "兑换码" else chrome.page.title
                        if (large) {
                            Text(title, Modifier.align(Alignment.BottomStart).padding(start = 20.dp, end = 20.dp,
                                bottom = (14f + 4f * fraction).dp), color = p.textPrimary.c,
                                fontSize = (32f - 10f * fraction).sp, lineHeight = (40f - 12f * fraction).sp,
                                fontWeight = FontWeight((700 - 100 * fraction).toInt()), letterSpacing = (-.5f + .3f * fraction).sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } else {
                            Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                chrome.back?.let { RoundAction(Symbol.ArrowBack, "返回", onClick = it) }
                                Text(title, color = p.textPrimary.c, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                                    letterSpacing = (-.2f).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(.5.dp)
                            .background(p.outlineSoft.c.copy(alpha = p.outlineSoft.c.alpha * line.coerceIn(0f, 1f))))
                    }
                }
            }
        }
        overlay(source)
    }
}

@Composable
fun SearchOverlay(title: String,hint: String,initial: String="",domains: List<String> = emptyList(),
                  suggestions: List<Pair<String,List<String>>> = emptyList(),close: () -> Unit,
                  results: (String,String) -> List<Hit>,pick: (Hit) -> Unit,apply: ((String) -> Unit)?=null,
                  reset: () -> Unit = {},debounce: Boolean = false,onQueryChange: (String) -> Unit = {},
                  renderHit: (@Composable (Hit, Boolean) -> Unit)? = null) {
    var query by rememberSaveable { mutableStateOf(initial) }
    var domain by rememberSaveable { mutableStateOf(ALL) }
    var settled by rememberSaveable { mutableStateOf(initial) }
    val currentChange by rememberUpdatedState(onQueryChange)
    fun commit(value: String) {
        settled=value
        currentChange(value)
    }
    fun edit(value: String) {
        query=value
        if (!debounce || value.isBlank()) commit(value)
    }
    LaunchedEffect(query) {
        if (query != settled) {
            delay(120)
            if (query != settled) commit(query)
        }
    }
    val matches=remember(settled,domain,results) { results(settled,domain) }
    val keyboard=LocalSoftwareKeyboardController.current
    val focus=remember { FocusRequester() }
    val p=palette
    val source=rememberLayerBackdrop { drawRect(p.pageBackground.c); drawContent() }
    val finish={ keyboard?.hide(); if (query != settled) commit(query); close() }
    val submit={
        keyboard?.hide()
        if (apply != null) { settled=query; apply(query) }
        else if (query != settled) commit(query)
    }
    BackHandler(onBack=finish)
    Box(Modifier.fillMaxSize().background(p.pageBackground.c)
        .statusBarsPadding().navigationBarsPadding().imePadding(),contentAlignment=Alignment.TopCenter) {
        Column(Modifier.widthIn(max=960.dp).fillMaxSize().layerBackdrop(source).padding(horizontal=16.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Row(Modifier.height(58.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                RoundAction(Symbol.ArrowBack,"返回",onClick=finish)
                Label(title,20,weight=FontWeight.Bold,modifier=Modifier.weight(1f))
                if (query.isNotBlank()) Label("共 ${matches.size} 条",13,p.textSecondary.c)
            }
            if (domains.isNotEmpty()) Choices(domains,domain) { domain=it }
            val list=rememberLazyListState()
            LaunchedEffect(settled,domain) { list.scrollToItem(0) }
            LazyColumn(state=list,contentPadding=PaddingValues(bottom=82.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                if (query.isBlank()) suggestions.forEach { (label,words) -> item {
                    Label(label,15,weight=FontWeight.SemiBold)
                    FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(6.dp)) { words.forEach { Pill(it) { edit(it) } } }
                } }
                if (query.isNotBlank() && matches.isEmpty()) item { Label("没有匹配结果",14,p.textSecondary.c) }
                items(matches,key={ it.page.name+":"+it.key }) { hit ->
                    Box(animatedRow().fillMaxWidth()) {
                        if (renderHit != null) renderHit(hit, query == settled)
                        else SolidCard(Modifier.fillMaxWidth(), onClick = { if (query == settled) { keyboard?.hide(); pick(hit) } }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Label(hit.name,16,modifier=Modifier.weight(1f))
                                Label(listOf(hit.detail,hit.page.domain).filter(String::isNotEmpty).joinToString(" · "),12,p.textSecondary.c)
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.align(Alignment.BottomCenter).widthIn(max=720.dp).fillMaxWidth().padding(12.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            RoundAction(Symbol.Refresh,"重置筛选") { edit(""); domain=ALL; reset() }
            Row(Modifier.weight(1f).height(52.dp).valleyGlass(source).padding(horizontal=14.dp),
                verticalAlignment=Alignment.CenterVertically) {
                BasicTextField(query,{ edit(it) },Modifier.weight(1f).focusRequester(focus).semantics { contentDescription=hint },
                    textStyle=TextStyle(color=p.textPrimary.c,fontSize=16.sp),singleLine=true,cursorBrush=SolidColor(p.primary.c),
                    keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),keyboardActions=KeyboardActions(onSearch={ submit() }),
                    decorationBox={ input -> Box { if (query.isEmpty()) Label(hint,14,p.textSecondary.c); input() } })
                if (query.isNotEmpty()) RoundAction(Symbol.Close,"清空搜索") { edit("") }
            }
            LiquidActionOrb(source,submit)
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}


val LocalHomeBackdrop = compositionLocalOf<LayerBackdrop?> { null }
val LocalDockVisibility = compositionLocalOf<(Boolean) -> Unit> { {} }

// The dock lives above the tab state holders. Its release spring survives a change of screen.
@Composable
fun PrimaryNavigation(source: Backdrop,chrome: Chrome) {
    val scope=rememberCoroutineScope()
    val reselect: () -> Unit = { scope.launch { chrome.state.animateScrollToItem(0) }; Unit }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth < 600.dp) {
            Row(Modifier.align(Alignment.BottomCenter).displayCutoutPadding().navigationBarsPadding()
                .padding(start=16.dp,end=16.dp,bottom=12.dp),horizontalArrangement=Arrangement.spacedBy(12.dp),
                verticalAlignment=Alignment.CenterVertically) {
                LiquidBottomTabs(source,chrome.homeTab,chrome.selectTab,reselect,Modifier.weight(1f))
                LiquidActionOrb(source,chrome.globalSearch)
            }
        } else {
            Column(Modifier.align(Alignment.CenterStart).width(96.dp).systemBarsPadding().padding(6.dp),
                horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)) {
                listOf("谷地","兑换码","我").forEachIndexed { i,s ->
                    val selected = i == chrome.homeTab
                    Box(Modifier.fillMaxWidth().height(52.dp)
                        .frostedBar(source, dock = true)
                        .clip(CircleShape).clickable(remember { MutableInteractionSource() },null,role=Role.Tab) {
                            if (selected) reselect() else chrome.selectTab(i)
                        },contentAlignment=Alignment.Center) { Label(s,14,if (selected) palette.primary.c else palette.tabInactiveInk.c) }
                }
                LiquidActionOrb(source,chrome.globalSearch)
            }
        }
    }
}


// Join hit testing for the whole overlay, including its empty areas, without adding an empty accessibility action.
fun Modifier.modalInput(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent() }
}
