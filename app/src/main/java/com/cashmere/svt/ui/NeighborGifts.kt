/**
 * 友邻送礼记录界面：卡内分段、分组历史记录行、记礼物/编辑记录半模态表单与单槽撤销入口。
 * 复用现有 ScreenFrame、ValleyTheme 与 M3EMotion；历史记录由外层 LazyColumn 渲染，仅表单候选项使用独立滚动列表。
 */
@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.cashmere.svt.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.cashmere.svt.Actions
import com.cashmere.svt.model.*
import com.cashmere.svt.store.GiftHistoryState
import com.cashmere.svt.store.GuidebookState
import com.cashmere.svt.store.giftHistoryErrorMessage
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.cashmere.svt.store.GiftWriteSlot
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import java.time.LocalDate

internal val NeighborGroupHeadShape: Shape =
    RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
internal val NeighborGroupRowShape: Shape = RoundedCornerShape(6.dp)
internal val NeighborGroupTailShape: Shape =
    RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
private val SegmentStartShape =
    RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp, topEnd = 6.dp, bottomEnd = 6.dp)
private val SegmentMiddleShape = RoundedCornerShape(6.dp)
private val SegmentEndShape =
    RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 18.dp, bottomEnd = 18.dp)

@Composable
internal fun GiftHistoryReadStatus(history: GiftHistoryState) {
    when (history) {
        GiftHistoryState.Loading -> Label("读取中", 12, palette.textSecondary.c, FontWeight.Medium)
        is GiftHistoryState.Failed -> Label("读取失败（${history.message}）", 12, palette.danger.c, FontWeight.Medium)
        is GiftHistoryState.Ready -> Unit
    }
}

@Composable
internal fun GiftSegmentGroup(
    selected: String,
    options: List<String> = listOf("喜好", "送礼记录"),
    onSelect: (String) -> Unit
) {
    val p = palette
    Row(
        Modifier.fillMaxWidth().height(35.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEachIndexed { index, option ->
            val active = option == selected
            val shape = when (index) {
                0 -> SegmentStartShape
                options.lastIndex -> SegmentEndShape
                else -> SegmentMiddleShape
            }
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            val scale by animateFloatAsState(
                if (pressed) .97f else 1f,
                M3EMotion.fastSpatial(),
                label = "segmentPress"
            )
            val fill by animateColorAsState(
                if (active) p.primary.c else p.primaryContainer.c,
                M3EMotion.fastEffects(),
                label = "segmentFill"
            )
            val ink by animateColorAsState(
                if (active) p.onPrimary.c else p.onPrimaryContainer.c,
                M3EMotion.fastEffects(),
                label = "segmentInk"
            )
            Box(
                Modifier.weight(1f).fillMaxHeight().graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.clip(shape).background(fill).selectable(
                    selected = active,
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Tab
                ) { onSelect(option) },
                contentAlignment = Alignment.Center
            ) {
                Label(option, 13, ink, if (active) FontWeight.SemiBold else FontWeight.Medium)
            }
        }
    }
}

@Composable
internal fun GiftExtendedFab(onClick: () -> Unit) {
    ExtendedFloatingActionButton(
        onClick = onClick,
        containerColor = palette.primaryContainer.c,
        contentColor = palette.onPrimaryContainer.c,
        icon = { M3Icon(Symbol.Add, palette.onPrimaryContainer.c, Modifier.size(20.dp)) },
        text = { Label("记礼物", 14, palette.onPrimaryContainer.c, FontWeight.SemiBold) }
    )
}

@Composable
internal fun NeighborGiftRecordCard(
    record: NeighborGiftRecord,
    deleting: Boolean,
    modifier: Modifier = Modifier,
    shape: Shape = NeighborGroupRowShape,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val p = palette
    val (sourceInk, sourceFill) = p.giftSourceTone(record.catalogRef?.source)
    SolidCard(modifier.fillMaxWidth(), customShape = shape, padding = 14) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Label(record.giftName, 16, weight = FontWeight.SemiBold)
                FlowRow(
                    itemVerticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Label(formatGiftDateDisplay(record.sentOn), 13, p.textSecondary.c)
                    Pill(giftSourceLabel(record.catalogRef?.source), size = 11,
                        ink = sourceInk.c, fill = sourceFill.c)
                }
            }
            if (deleting) {
                Label("删除中", 13, p.textSecondary.c)
            } else {
                TextButton(
                    onClick = onEdit,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 44.dp)
                ) { Label("编辑", 14, p.primary.c, FontWeight.Medium) }
                TextButton(
                    onClick = onDelete,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 44.dp)
                ) { Label("删除", 14, p.danger.c, FontWeight.Medium) }
            }
        }
    }
}

@Composable
internal fun NeighborGiftEmptyCard(modifier: Modifier = Modifier) {
    SolidCard(modifier.fillMaxWidth(), customShape = NeighborGroupTailShape, padding = 14) {
        Label("暂无送礼记录", 14, palette.textSecondary.c)
    }
}

@Composable
private fun GiftCandidateCard(
    candidate: GiftSearchCandidate,
    selected: Boolean,
    onClick: () -> Unit
) {
    val p = palette
    val (sourceInk, sourceFill) = p.giftSourceTone(candidate.source)
    val subtitle = listOf(candidate.category, candidate.detail)
        .filter(String::isNotBlank)
        .joinToString(" · ")
    SolidCard(Modifier.fillMaxWidth(), corners = 14, padding = 0, onClick = onClick) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        candidate.name,
                        modifier = Modifier.weight(1f),
                        color = p.textPrimary.c,
                        fontSize = 15.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (candidate.badge.isNotEmpty()) {
                        Pill(candidate.badge, size = 11, bold = true,
                            ink = p.onPrimaryContainer.c, fill = p.primaryContainer.c)
                    }
                    Pill(candidate.sourceLabel, size = 11, ink = sourceInk.c, fill = sourceFill.c)
                }
                if (subtitle.isNotEmpty()) {
                    Text(
                        subtitle,
                        color = p.textSecondary.c,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (selected) M3Icon(Symbol.Check, p.primary.c, Modifier.size(18.dp))
        }
    }
}

internal val GiftCatalogRefSaver: Saver<GiftCatalogRef?, Any> = Saver(
    save = { ref -> if (ref == null) arrayListOf<String>() else arrayListOf(ref.source, ref.id) },
    restore = { raw ->
        val parts = raw as? List<*> ?: return@Saver null
        if (parts.size == 2) {
            val source = parts[0] as? String ?: return@Saver null
            val id = parts[1] as? String ?: return@Saver null
            GiftCatalogRef(source, id)
        } else null
    }
)

// 旧页面暂停后只保留任务，不消费结果。否则在保存界面状态与销毁之间仍会丢失撤销入口。
@Composable
internal fun DeliverGiftWrite(
    slot: GiftWriteSlot,
    task: GiftWriteSlot.Task?,
    deliver: (Result<NeighborGiftRecord>) -> Unit
) {
    if (task == null) return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latest by rememberUpdatedState(deliver)
    LaunchedEffect(lifecycle, task) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            slot.consume(task) { latest(it) }
        }
    }
}

@Composable
internal fun NeighborGiftEditorSheet(
    session: Long,
    initialNeighbor: PlanetNeighbor,
    initialRecord: NeighborGiftRecord?,
    selectableNeighbors: List<PlanetNeighbor>?,
    guides: GuidebookState,
    actions: Actions,
    onDismiss: () -> Unit,
    onSaved: (NeighborGiftRecord) -> Unit
) {
    val p = palette
    val keyboard = LocalSoftwareKeyboardController.current
    val searchIndex = guides.giftSearchIndex
    val choices = selectableNeighbors ?: listOf(initialNeighbor)
    val draftKey = "$session:${initialNeighbor.id}:${initialRecord?.id.orEmpty()}"
    var neighborId by rememberSaveable(draftKey) { mutableStateOf(initialNeighbor.id) }
    val neighbor = choices.firstOrNull { it.id == neighborId } ?: initialNeighbor
    var sentOn by rememberSaveable(draftKey) { mutableStateOf(initialRecord?.sentOn ?: todayGiftDateKey()) }
    var giftName by rememberSaveable(draftKey) { mutableStateOf(initialRecord?.giftName.orEmpty()) }
    var selectedRef by rememberSaveable(draftKey, stateSaver = GiftCatalogRefSaver) {
        mutableStateOf(initialRecord?.catalogRef?.copy())
    }
    var error by remember { mutableStateOf<String?>(null) }
    val operationId = rememberSaveable(draftKey) { UUID.randomUUID().toString() }
    val activeSave by actions.savingGift.state.collectAsStateWithLifecycle()
    val task = activeSave?.takeIf { it.owner == operationId }
    val saving = task != null
    var showDatePicker by rememberSaveable(draftKey) { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<GiftSearchCandidate>>(emptyList()) }
    var matchCount by remember { mutableIntStateOf(0) }
    var searched by remember { mutableStateOf(false) }
    val neighborListState = rememberLazyListState()
    val candidateListState = rememberLazyListState()

    LaunchedEffect(Unit) {
        if (initialRecord == null && selectableNeighbors != null) {
            val selectedIndex = choices.indexOfFirst { it.id == neighbor.id }
            if (selectedIndex >= 0) neighborListState.scrollToItem(selectedIndex)
        }
    }

    LaunchedEffect(searchIndex) {
        snapshotFlow { giftName }.collectLatest { currentName ->
            results = emptyList()
            matchCount = 0
            searched = false
            if (searchIndex == null || normalizeGiftSearch(currentName).isEmpty()) return@collectLatest
            val found = withContext(Dispatchers.Default) {
                searchIndex.search(normalizeGiftSearch(currentName))
            }
            results = found
            matchCount = found.size
            searched = true
        }
    }

    val today = LocalDate.now()
    val todayKey = todayGiftDateKey()
    val yesterdayKey = shiftGiftDateKey(todayKey, -1)
    val normalizedQuery = normalizeGiftSearch(giftName)
    val hasQuery = giftName.isNotBlank()
    val searchUnavailable = guides.failed || (guides.ready && searchIndex == null)
    val searchLoading = !guides.ready && !guides.failed

    LaunchedEffect(normalizedQuery) {
        candidateListState.scrollToItem(0)
    }

    val chooseQuick: (String) -> Unit = { name ->
        giftName = name
        error = null
        selectedRef = null
        val exact = searchIndex?.exactNameMatches(name).orEmpty()
        if (exact.size == 1) {
            selectedRef = GiftCatalogRef(exact.single().source, exact.single().id)
        }
    }

    val submit: () -> Unit = {
        if (!saving) {
            val problem = neighborGiftDraftError(sentOn, giftName)
            if (problem != null) {
                error = problem
            } else {
                error = null
                val refSnapshot = selectedRef?.copy()
                val recipient = neighbor.id
                val date = sentOn
                val name = giftName
                actions.savingGift.submit(operationId, initialRecord?.id ?: operationId) {
                    if (initialRecord == null) {
                        actions.addGift(recipient, date, name, refSnapshot, operationId)
                    } else {
                        actions.editGift(initialRecord.id, date, name, refSnapshot)
                    }
                }
            }
        }
    }

    DeliverGiftWrite(actions.savingGift, task) { outcome ->
        outcome.onSuccess { saved -> onSaved(saved) }
            .onFailure { error = "保存失败（${giftHistoryErrorMessage(it)}）" }
    }

    if (showDatePicker) {
        val todayString = today.toString()
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = giftDateToPickerMillis(sentOn),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    giftDateFromPickerMillis(utcTimeMillis) <= todayString

                override fun isSelectableYear(year: Int): Boolean = year <= today.year
            }
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { sentOn = giftDateFromPickerMillis(it) }
                    error = null
                    showDatePicker = false
                }) { Text("确定", color = p.primary.c) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("取消", color = p.textSecondary.c) }
            }
        ) {
            DatePicker(state = pickerState, showModeToggle = false)
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!saving) onDismiss() },
        sheetState = rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || !saving }
        ),
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = p.cardSurface.c,
        contentColor = p.textPrimary.c
    ) {
        Column(
            Modifier.fillMaxWidth().imePadding().navigationBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Label(
                        if (initialRecord == null) "记礼物" else "编辑记录",
                        20,
                        weight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Pill(
                        neighbor.name,
                        size = 12,
                        ink = p.onPrimaryContainer.c,
                        fill = p.primaryContainer.c
                    )
                }
                if (initialRecord == null && selectableNeighbors != null) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Label("友邻", 12, p.textSecondary.c, FontWeight.SemiBold)
                        LazyRow(
                            state = neighborListState,
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(choices, key = { it.id }) { person ->
                                val active = person.id == neighbor.id
                                Pill(
                                    person.name,
                                    selected = active,
                                    ink = if (active) p.onPrimary.c else p.onPrimaryContainer.c,
                                    fill = if (active) p.primary.c else p.primaryContainer.c,
                                    size = 12,
                                    bold = active
                                ) {
                                    if (saving) return@Pill
                                    neighborId = person.id
                                    error = null
                                }
                            }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Label("日期", 12, p.textSecondary.c, FontWeight.SemiBold)
                    Box(Modifier.weight(1f)) {
                        ChipStrip {
                            val dateText = formatGiftDateDisplay(sentOn).ifEmpty { "日期无效" }
                            Pill(
                                dateText,
                                ink = p.onPrimaryContainer.c,
                                fill = p.primaryContainer.c,
                                size = 12,
                                icon = Symbol.ExpandMore
                            ) { if (!saving) showDatePicker = true }
                            Pill("今天", selected = sentOn == todayKey, size = 12) { if (!saving) { sentOn = todayKey; error = null } }
                            Pill("昨天", selected = sentOn == yesterdayKey, size = 12) { if (!saving) { sentOn = yesterdayKey; error = null } }
                        }
                    }
                }
                OutlinedTextField(
                    value = giftName,
                    readOnly = saving,
                    onValueChange = {
                        giftName = it
                        selectedRef = null
                        error = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Label("礼物", 13) },
                    placeholder = { Label("输入礼物名称或搜索图鉴", 13, p.textSecondary.c) },
                    trailingIcon = if (giftName.isNotEmpty()) {
                        {
                            IconButton(enabled = !saving, onClick = {
                                giftName = ""
                                selectedRef = null
                                error = null
                            }) { M3Icon(Symbol.Close, p.textSecondary.c, Modifier.size(18.dp)) }
                        }
                    } else null,
                    singleLine = true,
                    maxLines = 1,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { keyboard?.hide() }),
                    shape = RoundedCornerShape(14.dp)
                )
                if (!hasQuery && neighbor.gifts.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Label("喜爱礼物", 12, p.textSecondary.c, FontWeight.SemiBold)
                        Box(Modifier.weight(1f)) {
                            ChipStrip {
                                neighbor.gifts.forEach { name ->
                                    Pill(name, size = 12) { if (!saving) chooseQuick(name) }
                                }
                            }
                        }
                    }
                }
            }

            Column(
                Modifier.fillMaxWidth().weight(1f, fill = hasQuery).padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (selectedRef != null || (hasQuery && searched)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val ref = selectedRef
                        if (ref != null) {
                            val (ink, fill) = p.giftSourceTone(ref.source)
                            Pill(
                                "已选 · ${giftSourceLabel(ref.source)}",
                                size = 11,
                                ink = ink.c,
                                fill = fill.c
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        if (hasQuery && searched && !searchUnavailable) {
                            Label("共 $matchCount 项", 12, p.textSecondary.c, FontWeight.Medium)
                        }
                    }
                }
                when {
                    searchLoading -> Box(
                        Modifier.fillMaxWidth().then(
                            if (hasQuery) Modifier.weight(1f) else Modifier.height(44.dp)
                        ),
                        contentAlignment = Alignment.Center
                    ) { Label("资料加载中", 14, p.textSecondary.c) }
                    searchUnavailable -> Box(
                        Modifier.fillMaxWidth().then(
                            if (hasQuery) Modifier.weight(1f) else Modifier.height(44.dp)
                        ),
                        contentAlignment = Alignment.Center
                    ) { Label("图鉴暂不可用", 14, p.textSecondary.c) }
                    normalizedQuery.isNotEmpty() && searched && matchCount == 0 -> Box(
                        Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.Center
                    ) { Label("无匹配条目", 14, p.textSecondary.c) }
                    normalizedQuery.isNotEmpty() && searched && searchIndex != null -> LazyColumn(
                        state = candidateListState,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        contentPadding = PaddingValues(bottom = 2.dp)
                    ) {
                        items(results, key = { "${it.source}:${it.id}" }) { candidate ->
                            val bound = selectedRef?.source == candidate.source && selectedRef?.id == candidate.id
                            GiftCandidateCard(candidate, bound) {
                                if (saving) return@GiftCandidateCard
                                giftName = candidate.name
                                selectedRef = GiftCatalogRef(candidate.source, candidate.id)
                                error = null
                                keyboard?.hide()
                            }
                        }
                    }
                }
            }

            if (error != null) {
                Label(
                    error.orEmpty(),
                    13,
                    p.danger.c,
                    FontWeight.Medium,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onDismiss,
                    enabled = !saving,
                    modifier = Modifier.height(48.dp)
                ) { Label("取消", 15) }
                Button(
                    onClick = submit,
                    enabled = !saving,
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = p.primary.c,
                        contentColor = p.onPrimary.c
                    )
                ) { Label(if (saving) "保存中" else "保存", 15, p.onPrimary.c, FontWeight.SemiBold) }
            }
        }
    }
}
