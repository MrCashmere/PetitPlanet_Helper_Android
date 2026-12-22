package com.cashmere.svt.model

enum class Page(val title: String,val domain: String) {
    HOME("星谷小帮手","谷地"), RECIPES("菜谱图鉴","菜谱"), FLOWERS("花卉 & 杂交","花卉"),
    NEIGHBORS("友邻喜好","友邻"), CODES("已知兑换码","兑换码"), CATALOG("星谷图鉴","图鉴"),
    ME("我","我"), ABOUT("关于","关于"), LOGIN("米游社账号","账号"), RECORD("星谷战绩","战绩")
}
data class Hit(val page: Page,val name: String,val key: String,val detail: String = "")

val totalGifts=neighbors.sumOf { it.markable.size }
val totalCrosses=flowers.sumOf { it.crosses.size }
fun globalHits(book: Guidebook,query: String,domain: String): List<Hit> {
    val q=query.trim()
    if (q.isEmpty()) return emptyList()
    fun includes(page: Page) = domain==ALL || domain==page.domain
    return buildList {
        if (includes(Page.RECIPES)) GuideFilter(keyword=q).recipes(book.recipes).forEach { add(Hit(Page.RECIPES,it.name,it.id,it.tier.ifEmpty { it.category })) }
        if (includes(Page.CATALOG)) GuideFilter(keyword=q,expanded=true).catalog(book.catalog).forEach { add(Hit(Page.CATALOG,it.name,it.id,book.searchDetail(it))) }
        if (includes(Page.FLOWERS)) flowers.forEach { f ->
            if (q in f.name || q in f.region) add(Hit(Page.FLOWERS,f.name,f.name))
            else f.recipesFor(q).forEach { cross -> val name=f.fullName(cross.result); add(Hit(Page.FLOWERS,name,name)) }
        }
        if (includes(Page.NEIGHBORS)) neighbors.filter { it.matches(q) }.forEach { add(Hit(Page.NEIGHBORS,it.name,it.name)) }
        if (includes(Page.CODES)) codes.filter { it.matches(q) }.forEach { add(Hit(Page.CODES,it.code,it.code)) }
    }
}
