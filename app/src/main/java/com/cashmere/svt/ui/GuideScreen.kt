@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.cashmere.svt.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.cashmere.svt.store.GuidebookState
import com.cashmere.svt.Actions
import com.cashmere.svt.model.*
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.launch

private val recipeSuggestions=listOf(
    "热门食材" to listOf("海鲜","鱼类","虾类","龙虾","小麦","稻米","番茄","蘑菇","草莓","甜瓜","竹笋"),
    "特殊效果" to listOf("钓鱼之力","快速翻土","大力敲伐","大力播洒","轻盈潜行","快乐传递","神秘的味道"),
    "调味与风味" to listOf("甜味","咸味","禾夏风味","塔法风味","诺森风味"),
    "烹饪时间" to listOf("10秒","20秒","30秒")
)

private fun GuideFilter.categoriesFor(book: Guidebook,catalog: Boolean): List<String> {
    if (catalog) return book.catalog.asSequence().filter { (group==ALL || it.group==group) && (expanded || it.scope=="公测") }
        .map { it.category }.filter(String::isNotEmpty).distinct().toList()
    val available=buildSet {
        for (recipe in book.recipes) {
            if (group!=ALL && recipe.appliance!=group) continue
            add(recipe.category)
            if (recipe.birthday) add("生日限定")
        }
    }
    return categories.filter { it in available }
}

@Composable
fun GuideScreen(chrome: Chrome,guides: GuidebookState,appliance: String,initialId: String,material: Thickness,actions: Actions, retry: () -> Unit) {
    val book = guides.book
    val sheet = rememberGlassSheetState()
    val catalog=chrome.page==Page.CATALOG
    var filter by rememberSaveable { mutableStateOf(GuideFilter(group=appliance,
        expanded=catalog && book.catalog.any { it.id==initialId && it.scope!="公测" })) }
    var selected by rememberSaveable { mutableStateOf(initialId) }
    var searching by rememberSaveable { mutableStateOf(false) }
    val byId=remember(book,catalog) { (if (catalog) book.catalog else book.recipes).associateBy { it.id } }
    val detail=byId[selected]
    val scope=rememberCoroutineScope()
    fun update(next: GuideFilter) {
        filter=next
        scope.launch { chrome.state.scrollToItem(0) }
    }
    fun scopeFilter(next: GuideFilter) {
        update(if (next.category==ALL || next.category in next.categoriesFor(book,catalog)) next else next.copy(category=ALL))
    }
    fun lookupTag(tag: String) { selected=""; searching=false; update(GuideFilter(expanded=filter.expanded,tag=tag)) }
    fun results(f: GuideFilter): List<GuideEntry> = if (catalog) f.catalog(book.catalog) else f.recipes(book.recipes)
    val rows=remember(book,filter,catalog) { results(filter) }
    val categories=remember(book,filter.group,filter.expanded,catalog) { listOf(ALL)+filter.categoriesFor(book,catalog) }
    ScreenFrame(chrome,TabOptions(if (catalog) catalogGroups else appliances,filter.group) { scopeFilter(filter.copy(group=it)) },
        search={ searching=true },covered=searching || detail!=null,sheet=sheet,overlay={ source ->
            SearchContainer(searching) { SearchOverlay(if (catalog) "搜索图鉴" else "搜索菜谱",if (catalog) "名称、分类、属性或编号" else "菜名、食材、特效或风味",
                filter.keyword,suggestions=if (catalog) listOf("分类" to catalogGroups.drop(1)) else recipeSuggestions,
                close={ searching=false },results={ q,_ ->
                    if (q.isBlank()) emptyList() else {
                        val matches = if (q == filter.keyword && filter.ingredient.isEmpty()) rows
                            else results(filter.copy(keyword=q,ingredient=""))
                        matches.map { Hit(chrome.page,it.name,it.id,it.category) }
                    }
                },pick={ searching=false; selected=it.key },apply={ searching=false; update(filter.copy(keyword=it,ingredient="")) },
                reset={ update(GuideFilter()) },debounce=true,onQueryChange={ update(filter.copy(keyword=it,ingredient="")) },
                renderHit={ hit, current ->
                    byId[hit.key]?.let { entry ->
                        GuideCard(entry,{ if (current) { searching=false; selected=entry.id } },{ if (current) lookupTag(it) })
                    }
                }) }
            MaterialGlassDetailSheet(source,sheet,detail,book,filter.expanded,material,actions,
                close={ selected="" },pick={ selected=it.id },tag=::lookupTag,
                ingredient={ selected=""; update(GuideFilter(ingredient=it,keyword=it)) })
        }) {
        if (!guides.ready) {
            item {
                Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                    if (guides.failed) Pill("资料读取失败，重试", onClick = retry)
                    else CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
            return@ScreenFrame
        }
        item { Choices(categories,filter.category) { update(filter.copy(category=it)) } }
        if (catalog) item { Choices(listOf("仅公测","含三测与扩展"),if (filter.expanded) "含三测与扩展" else "仅公测") {
            scopeFilter(filter.copy(expanded=it=="含三测与扩展"))
        } }
        item { ChipStrip {
            val activeQuality=if (catalog) filter.quality else filter.recipeQuality
            listOf("全部品质","普通","蓝品","紫品","金品","奇迹").forEach {
                Pill(it,activeQuality==it) {
                    update(
                        if (!catalog && it == "奇迹") filter.copy(quality = it, tier = "全部档位")
                        else filter.copy(quality = it)
                    )
                }
            }
            Pill(if (catalog) "仅看套装" else "仅看特效",filter.special) { update(filter.copy(special=!filter.special)) }
        } }
        if (!catalog) item { Choices(listOf("全部档位")+tiers,filter.tier) {
            val nextQuality = if (filter.recipeQuality == "奇迹" && it != "全部档位" && it != "奇迹盛宴") "全部品质" else filter.quality
            update(filter.copy(quality = nextQuality, tier = it))
        } }
        item {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                Label("共 ${rows.size} 条",13,palette.textSecondary.c)
                if (filter.tag.isNotEmpty()) Pill(filter.tag, icon = Symbol.Close) { update(filter.copy(tag="")) }
                if (filter.keyword.isNotEmpty()) Pill(filter.keyword, icon = Symbol.Close) { update(filter.copy(ingredient="",keyword="")) }
                Spacer(Modifier.weight(1f))
                if (filter!=GuideFilter()) Pill("重置",ink=palette.primary.c) { update(GuideFilter()) }
            }
        }
        if (rows.isEmpty()) item { Label("没有匹配结果",14,palette.textSecondary.c) }
        items(rows,key={ it.id }) { GuideCard(it,{ selected=it.id },::lookupTag, animatedRow()) }
    }
}

@Composable
private fun GuideCard(entry: GuideEntry,pick: () -> Unit,tag: (String) -> Unit, modifier: Modifier = Modifier) {
    SolidCard(modifier.fillMaxWidth(),onClick=pick) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)) {
            Label(entry.name,16,weight=FontWeight.SemiBold,modifier=Modifier.weight(1f))
            when (entry) {
                is Recipe -> {
                    Rarity(entry.quality)
                    if (entry.tier.isNotBlank()) Pill(entry.tierLabel,size=11)
                    if (entry.stamina>0) Pill("${entry.stamina} 力气",size=11)
                }
                is CatalogItem -> {
                    if (entry.quality.isNotEmpty()) Rarity(entry.quality)
                    if (entry.number.isNotEmpty()) Pill("#${entry.number}",size=11)
                }
            }
        }
        FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(5.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            when (entry) {
                is CatalogItem -> entry.tags.forEach { Pill(it,size=12) { tag(it) } }
                is Recipe -> {
                    entry.ingredients.forEach { Rarity(if (it.rarity=="普通") it.name else "${it.name} · ${it.rarity}",it.rarity) }
                    if (entry.ingredients.isEmpty() && entry.obtainSource.isNotBlank()) Pill(entry.obtainSource,size=12)
                }
            }
        }
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            Label(entry.meta,12,palette.textSecondary.c,modifier=Modifier.weight(1f))
            val highlight=when (entry) { is Recipe -> entry.effect; is CatalogItem -> entry.sets.joinToString(" · ") }
            if (highlight.isNotEmpty()) Pill(highlight,ink=palette.primary.c,fill=palette.primary.c.copy(alpha=.12f),size=12)
        }
    }
}

@Composable
fun MaterialGlassDetailSheet(source: Backdrop,sheet: GlassSheetState,target: GuideEntry?,book: Guidebook,expanded: Boolean,
                             thickness: Thickness,actions: Actions,close: () -> Unit,pick: (GuideEntry) -> Unit,
                             tag: (String) -> Unit,ingredient: (String) -> Unit) {
    val copy=rememberCopy()
    AnimatedGlassSheet(target, sheet, source, thickness, close, header = { entry ->
        var menu by rememberSaveable { mutableStateOf(false) }
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            Label(entry.name,24,weight=FontWeight.Bold,modifier=Modifier.weight(1f))
            Box {
                RoundAction(Symbol.GlassLayers,"材质厚度") { menu=true }
                DropdownMenu(expanded=menu,onDismissRequest={ menu=false }) {
                    Thickness.entries.forEach { value ->
                        DropdownMenuItem(text={ Label(value.label) },trailingIcon={ if (value==thickness) M3Icon(Symbol.Check) },
                            onClick={ actions.thickness(value); menu=false })
                    }
                }
            }
            RoundAction(Symbol.Close,"关闭",onClick=close)
        }
    }) { entry ->
        key(entry.id) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                when (entry) {
                    is Recipe -> {
                        if (entry.aliases.isNotEmpty()) Label("别名：" + entry.aliases.joinToString("、"),13,palette.textSecondary.c)
                        FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(5.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                            Rarity(entry.quality)
                            listOf(entry.tierLabel,entry.category.takeUnless { it==entry.tier }.orEmpty(),
                                entry.appliance.takeUnless { it=="无" }.orEmpty(),"Lv.${entry.unlockLevel}".takeIf { entry.unlockLevel>0 }.orEmpty())
                                .filter(String::isNotEmpty).forEach { Pill(it,size=12) }
                        }
                        if (entry.ingredients.isNotEmpty()) {
                            Label("食材",15,weight=FontWeight.SemiBold)
                            FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                                entry.ingredients.forEach { i ->
                                    val (ink,fill)=palette.rarity(i.rarity)
                                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                                        i.choices.forEachIndexed { index, name ->
                                            if (index > 0) Label("或",12,palette.textSecondary.c)
                                            Pill(i.label(name),ink=ink.c,fill=fill.c) { ingredient(name) }
                                        }
                                    }
                                }
                            }
                        }
                        DetailGroup {
                            InfoRow("恢复力气",if (entry.stamina>0) entry.stamina.toString() else "未标注")
                            InfoRow("特殊效果",entry.effectLabel.ifEmpty { "无" })
                            if (entry.cookingSeconds>0) InfoRow("烹饪时间","${entry.cookingSeconds}秒")
                            if (entry.seasoning.isNotEmpty()) InfoRow("调味",entry.seasoning)
                            if (entry.flavor.isNotEmpty()) InfoRow("星系风味",entry.flavor)
                            if (entry.sellPrice>0) InfoRow("售价",entry.sellPrice.toString())
                            if (entry.obtainSource.isNotEmpty()) InfoRow("获取途径",entry.sourceLabel)
                        }
                        Related("相关菜谱",remember(book,entry) { book.related(entry) },pick)
                    }
                    is CatalogItem -> {
                        DetailGroup {
                            entry.info.forEach { (name,value) -> InfoRow(name,value) }
                            if (entry.description.isNotEmpty()) {
                                Label("描述",13,palette.textSecondary.c)
                                Label(entry.description,14)
                            }
                            FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(5.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                                entry.tags.forEach { Pill(it) { tag(it) } }
                            }
                        }
                        Related("同套装",remember(book,entry,expanded) { book.related(entry,true,expanded) },pick)
                        Related("同分组",remember(book,entry,expanded) { book.related(entry,false,expanded) },pick)
                    }
                }
            }
        }
        val action=if (entry is Recipe) "复制配方" else "复制条目"
        key(entry.id) {
            MorphingCopyButton(action, Modifier.fillMaxWidth().heightIn(min = 48.dp), prominent = true) {
                copy(entry.copyText, if (entry is Recipe) "已复制配方" else "已复制条目")
            }
        }
    }
}

@Composable
private fun DetailGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(palette.subtlePillFill.c,RoundedCornerShape(14.dp)).padding(12.dp),
        verticalArrangement=Arrangement.spacedBy(7.dp),content=content)
}
@Composable
private fun Related(title: String,items: List<GuideEntry>,pick: (GuideEntry) -> Unit) {
    if (items.isEmpty()) return
    Label(title,15,weight=FontWeight.SemiBold)
    FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
        items.forEach { Pill(it.name,ink=palette.primary.c) { pick(it) } }
    }
}
