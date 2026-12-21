package com.cashmere.svt.model

data class PlanetNeighbor(
    val id: String, val name: String, val region: String, val gifts: List<String>, val tags: List<String>,
    val rejected: List<String>, val alias: String = ""
) {
    val markable = gifts + tags
    fun matches(term: String) = (listOf(name, region, alias) + markable + rejected).any { term.trim() in it }
    fun validMarks(saved: Set<String>): Set<String> {
        val migrated = if (name == "伊佐奇" && "户外装饰" in saved) saved + "街道装饰" else saved
        return markable.filterTo(mutableSetOf()) { it in migrated }
    }
}

val neighbors = listOf(
PlanetNeighbor("yunguo", "云果", "初始", listOf("外婆菜饭", "竹子", "竹香苹果冰", "苹果"),
    listOf("红色", "绿色", "农牧装饰", "肥料", "竹制", "神秘菜肴"), listOf("黑色", "塑料")),
    PlanetNeighbor("duojielang", "多杰朗", "禾夏", listOf("牧流云制帽箱", "冬虫夏草煲"),
    listOf("红色", "橙色", "藤草", "烧烤", "头部饰品", "含海鲜", "浪漫"), listOf("甲虫", "金属")),
    PlanetNeighbor("yizuoqi", "伊佐奇", "禾夏", listOf("黄金大兜丸雕像", "野趣犬屋", "独角仙米面包", "独角仙"),
    listOf("黄色", "甲虫", "木制", "街道装饰", "运动"), listOf("水生生物", "古典")),
    PlanetNeighbor("manman", "蛮蛮", "禾夏", listOf("桃林侠风木人桩", "桃林侠风梅花桩", "专业放映机"),
    listOf("白色", "黑色", "含水果", "拖鞋"), listOf("辣椒", "浅黄循环回收箱"), "蜜蜜"),
    PlanetNeighbor("safeili", "萨飞里", "塔法", listOf("落日原风滚草", "手作虎斑猫玩偶", "黄花仙人球盆栽", "拾穗麦草垛", "骄阳橙运动鞋"),
    listOf("棕色", "藤草", "烧烤"), listOf("浴缸", "饮品", "果蔬沙拉")),
    PlanetNeighbor("tika", "缇卡", "塔法", listOf("果果乐实验箱", "时尚黑猫眼墨镜", "百果甜甜圈", "牛油果"),
    listOf("绿色", "毛线", "木制", "树生水果", "农牧装饰", "含水果"), listOf("杂草", "学术用品"), "提卡"),
    PlanetNeighbor("hapeinuo", "哈佩诺", "塔法", listOf("泊光启航氛围灯", "泊光充能书柜", "有电充电桩", "卡拉红汁炖肉"),
    listOf("彩色", "炖菜", "木制", "眼镜"), listOf("玻璃", "笔记本电脑")),
    PlanetNeighbor("rebeier", "热贝尔", "沐雪季", listOf("流金石", "轰炸大菇肉"),
    listOf("青色", "绿色", "石制", "荤菜", "冰箱"), listOf("塑料", "素菜", "古典")),
    PlanetNeighbor("mianduoli", "绵朵莉", "沐雪季", listOf("毛绒天空玩偶", "眠月睡袍", "云朵小饼干", "杂草"),
    listOf("白色", "蓝色", "玩偶", "鲜花", "连衣裙", "含番茄"), listOf("金属", "海岸生物", "含海鲜")),
    PlanetNeighbor("heyu", "鹤玉", "沐雪季", listOf("鹤长生书法组", "得闲茶炉", "地三鲜", "迎客松种子"),
    listOf("白色", "黑色", "甜点", "浴缸", "水景"), listOf("荤菜"))
)
