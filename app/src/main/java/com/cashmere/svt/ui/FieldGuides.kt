@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.cashmere.svt.ui

import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.cashmere.svt.Actions
import com.cashmere.svt.model.*
import com.cashmere.svt.store.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun PlanetCodesPane(chrome: Chrome,used: Set<String>,initial: String,actions: Actions) {
    var region by rememberSaveable { mutableStateOf(ALL) }
    var filter by rememberSaveable { mutableStateOf(ALL) }
    var focus by rememberSaveable { mutableStateOf(initial) }
    val copy = rememberCopy()
    val rows=filterCodes(region,filter,focus,used)
    val scope=rememberCoroutineScope()
    fun top() { scope.launch { chrome.state.scrollToItem(0) } }
    ScreenFrame(chrome,TabOptions(listOf(ALL,"国服","国际服"),region) { region=it; top() }) {
        item { Choices(listOf(ALL,"长期有效","限时礼包","未标记"),filter) { filter=it; top() } }
        item {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                Label("共 ${rows.size} 条",13,palette.textSecondary.c)
                if (focus.isNotEmpty()) Pill(focus, icon = Symbol.Close) { focus="" }
                Spacer(Modifier.weight(1f))
                MorphingCopyButton("复制未用") { copy(unusedCodeText(rows, used), "已复制") }
            }
        }
        if (rows.isEmpty()) item { Label("没有匹配结果",14,palette.textSecondary.c) }
        items(rows,key={ it.code }) { row ->
            val marked=row.code in used
            val opacity by animateFloatAsState(if (marked) .72f else 1f, M3EMotion.defaultEffects(), label = "usedCode")
            SolidCard(animatedRow().fillMaxWidth().alpha(opacity),corners=18,padding=14) {
                FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Label(row.code,17,weight=FontWeight.Bold,mono=true)
                    Pill(row.region,size=11)
                    val ink=(if (row.permanent) palette.online else palette.timedAmber).c
                    Pill(row.expiry,ink=palette.textPrimary.c,fill=ink.copy(alpha=.18f),size=11)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Label(row.reward, modifier = Modifier.weight(1f))
                    Pill(row.tag, size = 11)
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                    Pill(if (marked) "已使用" else "标记已用",marked) { actions.mark(row) }
                    MorphingCopyButton("复制", prominent = true) { copy(row.code, "已复制") }
                }
            }
        }
    }
}

@Composable
fun FlowersScreen(chrome: Chrome,initial: String) {
    var region by rememberSaveable { mutableStateOf(ALL) }
    var species by rememberSaveable { mutableStateOf(ALL) }
    var query by rememberSaveable { mutableStateOf(initial) }
    var searching by rememberSaveable { mutableStateOf(false) }
    val regional=flowers.filter { region==ALL || it.region==region }
    val scope=rememberCoroutineScope()
    fun top() { scope.launch { chrome.state.scrollToItem(0) } }
    fun show(name: String) { region=ALL; species=ALL; query=name; searching=false; top() }
    val filtered=regional.mapNotNull { flower ->
        val crosses=flower.recipesFor(query)
        if ((species==ALL || species==flower.name) && crosses.isNotEmpty()) flower to crosses else null
    }
    ScreenFrame(chrome,TabOptions(listOf(ALL,"禾夏","塔法","沐雪季","其他"),region) { region=it; species=ALL; top() },
        TabOptions(listOf(ALL)+regional.map { it.name },species) { species=it; top() },search={ searching=true },covered=searching,
        overlay={ SearchContainer(searching) { SearchOverlay("搜索花卉","花卉、亲本或目标花色",query,close={ searching=false },
            results={ q,_ -> buildList {
                flowers.forEach { f ->
                    if (q.trim() in f.name) add(Hit(Page.FLOWERS,f.name,f.name))
                    if (q.isNotBlank()) f.recipesFor(q).forEach { val name=f.fullName(it.result); add(Hit(Page.FLOWERS,name,name)) }
                }
            } },pick={ show(it.key) },apply=::show,reset={ region=ALL; species=ALL; query="" }) } }) {
        if (query.isNotEmpty()) item { Pill(query, icon = Symbol.Close) { query=""; top() } }
        if (filtered.isEmpty()) item { Label("没有匹配结果",14,palette.textSecondary.c) }
        items(filtered,key={ it.first.name }) { (flower,crosses) ->
            SolidCard(animatedRow().fillMaxWidth(),padding=16) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Label(flower.name,20,weight=FontWeight.Bold,modifier=Modifier.weight(1f)); Pill(flower.region)
                }
                crosses.forEach { cross ->
                    HorizontalDivider(color=palette.outlineSoft.c)
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(14.dp).background(sw(FLOWER_SWATCHES.getValue(cross.result)),CircleShape))
                        Label(flower.fullName(cross.result),17,weight=FontWeight.Medium,modifier=Modifier.weight(1f))
                        Rarity(cross.quality)
                    }
                    cross.parents.forEachIndexed { i,pair ->
                        FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                            if (i>0) Label("或")
                            val lookup: (String) -> Unit = { species=flower.name; query=flower.fullName(it); top() }
                            Parent(flower,pair.first,lookup)
                            if (pair.first==pair.second) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                M3Icon(Symbol.Refresh, palette.textSecondary.c, Modifier.size(14.dp))
                                Label("自交")
                            } else { Label("+"); Parent(flower,pair.second,lookup) }
                        }
                    }
                }
                if (flower.source.isNotEmpty()) Label(flower.source,14,palette.pair("355F43","BAD9C1").c)
            }
        }
    }
}

@Composable
private fun Parent(flower: PlanetFlower,color: String,lookup: (String) -> Unit) {
    val name=flower.fullName(color)
    if (flower.crosses.any { it.result==color }) {
        val interaction = remember { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        val scale by animateFloatAsState(if (pressed) .94f else 1f, M3EMotion.fastSpatial(), label = "parentPress")
        Box(Modifier.graphicsLayer { scaleX = scale; scaleY = scale }.clip(CircleShape)
            .background(palette.primaryContainer.c.copy(alpha = .76f))
            .clickable(interaction, null, role = Role.Button) { lookup(color) }
            .padding(horizontal = 8.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
            Label(name, 14, palette.primary.c, FontWeight.Medium)
        }
    } else Label(name)
}

@Stable
class NeighborsUiState(
    val expandedByNeighbor: SnapshotStateMap<String,Boolean> = mutableStateMapOf(),
    val segmentByNeighbor: SnapshotStateMap<String,String> = mutableStateMapOf()
)

internal val NeighborsUiStateSaver: Saver<NeighborsUiState,Any> = listSaver<NeighborsUiState,String>(
    save = { state ->
        buildList {
            state.expandedByNeighbor.forEach { (id,expanded) -> add("E\u0001$id\u0001$expanded") }
            state.segmentByNeighbor.forEach { (id,segment) -> add("S\u0001$id\u0001$segment") }
        }
    },
    restore = { values ->
        NeighborsUiState().apply {
            values.forEach { entry ->
                val parts=entry.split('\u0001',limit=3)
                if (parts.size==3) {
                    when (parts[0]) {
                        "E" -> if (parts[2]=="true" || parts[2]=="false") expandedByNeighbor[parts[1]]=parts[2].toBoolean()
                        "S" -> segmentByNeighbor[parts[1]]=parts[2]
                    }
                }
            }
        }
    }
)

@Composable
fun NeighborsScreen(
    chrome: Chrome,
    initial: String,
    records: Records,
    guides: GuidebookState,
    giftHistory: GiftHistoryState,
    actions: Actions,
    uiState: NeighborsUiState
) {
    var region by rememberSaveable { mutableStateOf(ALL) }
    var query by rememberSaveable { mutableStateOf(initial) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var settledQuery by rememberSaveable { mutableStateOf("") }
    val scope=rememberCoroutineScope()
    val context=LocalContext.current
    val haptic=LocalHapticFeedback.current
    val snackbarHostState=remember { SnackbarHostState() }
    val expandedByNeighbor=uiState.expandedByNeighbor
    val segmentByNeighbor=uiState.segmentByNeighbor
    var editor by remember { mutableStateOf<GiftEditorRequest?>(null) }
    var editorSession by remember { mutableLongStateOf(0L) }
    var deletingId by remember { mutableStateOf<String?>(null) }
    var undoRecord by remember { mutableStateOf<NeighborGiftRecord?>(null) }
    var undoGeneration by remember { mutableIntStateOf(0) }
    var undoRestoring by remember { mutableStateOf(false) }
    fun top() { scope.launch { chrome.state.scrollToItem(0) } }
    fun show(q: String) { region=ALL; query=q; searching=false; top() }
    val rows=neighbors.filter { (region==ALL || it.region==region) && it.matches(query) }
    val historyByNeighbor: Map<String,List<NeighborGiftRecord>> = remember(giftHistory) {
        if (giftHistory is GiftHistoryState.Ready) {
            giftHistory.records.groupBy { it.neighborId }.mapValues { sortNeighborGiftRecords(it.value) }
        } else emptyMap()
    }
    LaunchedEffect(query) {
        if (query!=settledQuery) {
            settledQuery=query
            expandedByNeighbor.clear()
            segmentByNeighbor.clear()
        }
    }
    fun isExpanded(person: PlanetNeighbor): Boolean = expandedByNeighbor[person.id] ?: query.isNotBlank()
    fun openEditor(person: PlanetNeighbor, record: NeighborGiftRecord?, selectable: Boolean) {
        editorSession++
        editor=GiftEditorRequest(editorSession,person,record,selectable)
    }
    fun offerUndo(snapshot: NeighborGiftRecord, message: String = "已删除") {
        undoRecord=snapshot
        val generation=++undoGeneration
        scope.launch {
            if (generation!=undoGeneration) return@launch
            snackbarHostState.currentSnackbarData?.dismiss()
            if (generation!=undoGeneration) return@launch
            val result=snackbarHostState.showSnackbar(
                message=message,actionLabel="撤销",withDismissAction=false,duration=SnackbarDuration.Indefinite
            )
            if (result==SnackbarResult.ActionPerformed && generation==undoGeneration) {
                undoRestoring=true
                try {
                    actions.restoreGift(snapshot)
                    if (generation==undoGeneration && undoRecord?.id==snapshot.id) undoRecord=null
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (failure: Throwable) {
                    if (generation==undoGeneration) offerUndo(snapshot,"撤销失败（${giftHistoryErrorMessage(failure)}）")
                } finally {
                    undoRestoring=false
                }
            }
        }
    }
    fun deleteRecord(record: NeighborGiftRecord) {
        if (deletingId!=null || undoRestoring) return
        deletingId=record.id
        scope.launch {
            try {
                val removed=actions.deleteGift(record.id)
                deletingId=null
                segmentByNeighbor[record.neighborId]="送礼记录"
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                offerUndo(removed)
            } catch (cancel: CancellationException) {
                deletingId=null
                throw cancel
            } catch (failure: Throwable) {
                deletingId=null
                Toast.makeText(context,"删除失败（${giftHistoryErrorMessage(failure)}）",Toast.LENGTH_SHORT).show()
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        ScreenFrame(chrome,TabOptions(listOf(ALL,"初始","禾夏","塔法","沐雪季"),region) { region=it; top() },
            search={ searching=true },covered=searching || editor!=null,rowSpacing=3.dp,overlay={
                if (!searching && editor==null) {
                    val preferred=rows.lastOrNull(::isExpanded) ?: rows.firstOrNull() ?: neighbors.first()
                    Box(Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start=16.dp,bottom=16.dp)) {
                        GiftExtendedFab { openEditor(preferred,null,true) }
                    }
                }
                SearchContainer(searching) { SearchOverlay("搜索友邻","姓名、礼物或词条",query,close={ searching=false },
                    results={ q,_ -> neighbors.filter { it.matches(q) }.map { Hit(Page.NEIGHBORS,it.name,it.name,it.region) } },
                    pick={ show(it.key) },apply=::show,reset={ region=ALL; query="" }) }
            }) {
            if (query.isNotEmpty()) item {
                Box(Modifier.padding(bottom=9.dp)) { Pill(query, icon = Symbol.Close) { query=""; top() } }
            }
            if (rows.isEmpty()) item { Label("没有匹配结果",14,palette.textSecondary.c) }
            rows.forEach { person ->
                val expanded=isExpanded(person)
                val personHistory=historyByNeighbor[person.id].orEmpty()
                val segment=segmentByNeighbor[person.id] ?: if (personHistory.isNotEmpty()) "送礼记录" else "喜好"
                val connectedHistory=expanded && segment=="送礼记录" && giftHistory is GiftHistoryState.Ready
                item(key="neighbor:${person.id}") {
                    val marked=records.gifts[person.name].orEmpty()
                    val interaction=remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val pressScale by animateFloatAsState(if (pressed) .985f else 1f,
                        M3EMotion.fastSpatial(),label="neighborCardPress")
                    val angle by animateFloatAsState(if (expanded) 180f else 0f,
                        M3EMotion.fastSpatial(),label="neighborChevron")
                    SolidCard(animatedRow().fillMaxWidth().padding(bottom=if (connectedHistory) 0.dp else 9.dp),
                        customShape=if (connectedHistory) NeighborGroupHeadShape else null,padding=16) {
                        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).graphicsLayer {
                            scaleX=pressScale; scaleY=pressScale
                        }.clip(RoundedCornerShape(12.dp))
                            .clickable(interaction,null,role=Role.Button) {
                                val next=!expanded
                                expandedByNeighbor[person.id]=next
                                if (next && segmentByNeighbor[person.id]==null) {
                                    segmentByNeighbor[person.id]=if (personHistory.isNotEmpty()) "送礼记录" else "喜好"
                                }
                            },
                            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Column(Modifier.weight(1f)) { Label(person.name,20,weight=FontWeight.Bold); Label(person.region) }
                            Label("已解锁 ${marked.size}/${person.markable.size}",14,palette.primary.c)
                            M3Icon(Symbol.ExpandMore,palette.textSecondary.c,Modifier.size(24.dp).rotate(angle))
                        }
                        if (expanded) {
                            HorizontalDivider(color=palette.outlineSoft.c)
                            GiftSegmentGroup(selected=segment) { segmentByNeighbor[person.id]=it }
                            if (segment=="喜好") {
                                NeighborPreferenceContent(person,marked,query,actions)
                            } else {
                                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                                    horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                    if (giftHistory is GiftHistoryState.Ready) {
                                        Label("共 ${personHistory.size} 条",12,palette.textSecondary.c,FontWeight.Medium)
                                    } else {
                                        GiftHistoryReadStatus(giftHistory)
                                    }
                                    Spacer(Modifier.weight(1f))
                                    Pill("记礼物",size=12,ink=palette.onPrimaryContainer.c,fill=palette.primaryContainer.c) {
                                        openEditor(person,null,false)
                                    }
                                }
                            }
                        }
                    }
                }
                if (connectedHistory) {
                    if (personHistory.isEmpty()) {
                        item(key="gift-empty:${person.id}") {
                            NeighborGiftEmptyCard(animatedRow().padding(bottom=9.dp))
                        }
                    } else {
                        itemsIndexed(personHistory,key={ _,it -> "gift:${person.id}:${it.id}" }) { index,record ->
                            val last=index==personHistory.lastIndex
                            NeighborGiftRecordCard(
                                record=record,
                                deleting=deletingId==record.id,
                                shape=if (last) NeighborGroupTailShape else NeighborGroupRowShape,
                                modifier=animatedRow().padding(bottom=if (last) 9.dp else 0.dp),
                                onEdit={ openEditor(person,record,false) },
                                onDelete={ deleteRecord(record) }
                            )
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbarHostState,Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
            .padding(start=16.dp,end=16.dp,bottom=82.dp))
        editor?.let { request ->
            key(request.session) {
                NeighborGiftEditorSheet(
                    initialNeighbor=request.neighbor,
                    initialRecord=request.record,
                    selectableNeighbors=if (request.selectable) neighbors else null,
                    guides=guides,
                    actions=actions,
                    onDismiss={ editor=null },
                    onSaved={ saved ->
                        expandedByNeighbor[saved.neighborId]=true
                        segmentByNeighbor[saved.neighborId]="送礼记录"
                        editor=null
                    }
                )
            }
        }
    }
}

private data class GiftEditorRequest(
    val session: Long,
    val neighbor: PlanetNeighbor,
    val record: NeighborGiftRecord?,
    val selectable: Boolean
)

@Composable
private fun NeighborPreferenceContent(
    person: PlanetNeighbor,
    marked: Set<String>,
    query: String,
    actions: Actions
) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        listOf("喜爱礼物" to person.gifts,"好感词条" to person.tags).forEach { (label,items) ->
            Label(label,15,weight=FontWeight.SemiBold)
            FlowRow(itemVerticalAlignment = Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                items.forEach { item ->
                    val checked=item in marked
                    val radius by animateDpAsState(if (checked) 10.dp else 20.dp,
                        M3EMotion.fastSpatial(), label = "giftShape")
                    val shape = RoundedCornerShape(radius.coerceAtLeast(0.dp))
                    val fill by animateColorAsState(if (checked) palette.primary.c else Color.Transparent,
                        M3EMotion.fastEffects(), label = "giftFill")
                    val ink by animateColorAsState(if (checked) palette.onPrimary.c else palette.textPrimary.c,
                        M3EMotion.fastEffects(), label = "giftInk")
                    val edge by animateColorAsState(if (checked) palette.primary.c else palette.textSecondary.c.copy(alpha=.5f),
                        M3EMotion.fastEffects(), label = "giftEdge")
                    Box(Modifier.heightIn(min=48.dp).clip(shape).background(fill).border(1.dp, edge, shape)
                        .toggleable(value = checked, interactionSource = remember { MutableInteractionSource() },
                            indication = null, role = Role.Checkbox, onValueChange = { actions.mark(person,item) })
                        .padding(horizontal=11.dp),contentAlignment=Alignment.Center) {
                        Label(item,14,ink,
                            if (query.isNotBlank() && query in item) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val danger = palette.pair("893B2E","FFB8A9").c
            M3Icon(Symbol.Block, danger, Modifier.size(16.dp))
            Label("反感 · 退回",14,danger,FontWeight.Bold)
        }
        Label(person.rejected.joinToString("、"),15,
            weight=if (query.isNotBlank() && person.rejected.any { query in it }) FontWeight.Bold else FontWeight.Normal)
    }
}
