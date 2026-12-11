package com.cashmere.svt.model

data class FlowerParents(val first: String, val second: String)
class FlowerCross(first: String, second: String, val result: String, val quality: String, alternatives: List<FlowerParents> = emptyList()) {
    val parents = listOf(FlowerParents(first, second)) + alternatives
}

data class PlanetFlower(val name: String, val region: String, val source: String, val crosses: List<FlowerCross>) {
    fun fullName(color: String) = if (name == "紫罗兰" && color == "紫") name else color + name

    fun recipesFor(query: String): List<FlowerCross> {
        var term = query.trim().replace("黑绒紫罗兰", "雾绒紫罗兰").replace("浅粉雏菊", "淡粉雏菊")
            .replace("香槟雏菊", "淡粉雏菊").replace("摇篮百子莲", "摇蓝百子莲").replace("松叶牡丹", "大花马齿苋")
        if ("大花马齿苋" !in term) term = term.replace("马齿苋", "大花马齿苋")
        term = term.replace("炽霞大花马齿苋", "绮霞大花马齿苋")
        if (term in name) return crosses
        val exact = crosses.filter { fullName(it.result) == term }
        return exact.ifEmpty { crosses.filter { cross ->
            term in fullName(cross.result) || cross.parents.any { term in fullName(it.first) || term in fullName(it.second) }
        } }
    }
}

val FLOWER_SWATCHES = mapOf(
    "淡粉" to "#EB9FBA",
    "青夏" to "#A8C851",
    "堇紫" to "#8060B5",
    "灿黄" to "#E5A336",
    "紫霞" to "#AB71C9",
    "黑绒" to "#753E61",
    "奶黄" to "#E6C960",
    "浅粉" to "#F4A995",
    "淡蓝" to "#8CBFE4",
    "绯粉" to "#DA7098",
    "星漫" to "#6853BA",
    "奶桃" to "#F1B4AE",
    "嫣紫" to "#A374D6",
    "嫣红" to "#CB607C",
    "鹅黄" to "#E9C153",
    "嫣夜" to "#9753AB",
    "星什" to "#3656A7",
    "雾绒" to "#563A7A",
    "炽橙" to "#E68A46",
    "瑰茶" to "#CF898E",
    "炽霞" to "#E99554",
    "雀黄" to "#E7B148",
    "蓝白" to "#9CD1DD",
    "摇蓝" to "#92AFC6",
    "炽金" to "#ECB650",
    "玉金" to "#E1CC74",
    "香槟" to "#E6B898",
    "霞粉" to "#EC8CAA",
    "浅蓝" to "#71C4D9",
    "寒霜" to "#A0D5E8",
    "绮霞" to "#E99554",
    "朝颜" to "#EBA5BE",
    "浅紫" to "#C3A4E6",
)

private const val shop = "格连商店 · 露卡树 13 级解锁高山区域"
val flowers = listOf(
PlanetFlower("雏菊", "禾夏", shop + "的青雏菊", listOf(
    FlowerCross("白", "黄", "淡粉", "优质"), FlowerCross("青", "青", "青夏", "优质"),
    FlowerCross("淡粉", "青夏", "堇紫", "珍稀")
    )),
    PlanetFlower("百合", "禾夏", shop + "的青百合", listOf(
    FlowerCross("白", "黄", "灿黄", "优质"), FlowerCross("青", "青", "紫霞", "优质"),
    FlowerCross("紫霞", "紫霞", "黑绒", "珍稀")
    )),
    PlanetFlower("月季", "禾夏", shop + "的青月季", listOf(
    FlowerCross("粉", "蓝", "紫霞", "优质"), FlowerCross("青", "青", "奶黄", "优质"),
    FlowerCross("紫霞", "紫霞", "黑绒", "珍稀")
    )),
    PlanetFlower("风铃草", "禾夏", "禾夏星屿采集", listOf(
    FlowerCross("白", "白", "浅粉", "优质"), FlowerCross("青", "黄", "淡蓝", "优质"),
    FlowerCross("黄", "浅粉", "绯粉", "珍稀"),
    FlowerCross("淡蓝", "绯粉", "星漫", "特等", listOf(FlowerParents("绯粉", "绯粉")))
    )),
    PlanetFlower("小丽花", "禾夏", "禾夏星屿采集", listOf(
    FlowerCross("黄", "青", "奶黄", "优质"), FlowerCross("黄", "橙", "淡粉", "优质"),
    FlowerCross("奶黄", "淡粉", "奶桃", "珍稀"), FlowerCross("淡粉", "淡粉", "嫣紫", "珍稀")
    )),
    PlanetFlower("紫罗兰", "禾夏", "禾夏星屿采集", listOf(
    FlowerCross("紫", "粉", "嫣红", "优质"), FlowerCross("粉", "青", "鹅黄", "优质"),
    FlowerCross("紫", "嫣红", "嫣夜", "珍稀"), FlowerCross("鹅黄", "嫣夜", "星什", "特等"),
    FlowerCross("嫣夜", "嫣夜", "雾绒", "特等")
    )),
    PlanetFlower("向日葵", "塔法", shop + "的绿向日葵", listOf(
    FlowerCross("红", "黄", "炽橙", "优质"), FlowerCross("绿", "绿", "奶黄", "优质"),
    FlowerCross("炽橙", "奶黄", "淡粉", "珍稀")
    )),
    PlanetFlower("帝王花", "塔法", shop + "的红帝王花", listOf(
    FlowerCross("紫", "白", "奶桃", "优质"), FlowerCross("红", "红", "瑰茶", "优质"),
    FlowerCross("瑰茶", "瑰茶", "炽霞", "珍稀")
    )),
    PlanetFlower("朱顶红", "塔法", shop + "的橘朱顶红", listOf(
    FlowerCross("白", "红", "奶桃", "优质"), FlowerCross("橘", "橘", "雀黄", "优质"),
    FlowerCross("雀黄", "雀黄", "青夏", "珍稀")
    )),
    PlanetFlower("百子莲", "塔法", "塔法星屿采集", listOf(
    FlowerCross("白", "紫", "奶桃", "优质"), FlowerCross("白", "蓝", "蓝白", "优质"),
    FlowerCross("白", "蓝白", "摇蓝", "珍稀"), FlowerCross("紫", "奶桃", "黑绒", "珍稀")
    )),
    PlanetFlower("美人蕉", "塔法", "塔法星屿采集", listOf(
    FlowerCross("红", "橙", "奶桃", "优质"), FlowerCross("黄", "黄", "炽金", "优质"),
    FlowerCross("炽金", "炽金", "玉金", "珍稀"), FlowerCross("奶桃", "玉金", "香槟", "特等")
    )),
    PlanetFlower("大花马齿苋", "塔法", "塔法星屿采集", listOf(
    FlowerCross("白", "紫", "嫣红", "优质"), FlowerCross("黄", "紫", "炽橙", "优质"),
    FlowerCross("白", "嫣红", "奶桃", "珍稀"), FlowerCross("黄", "奶桃", "绮霞", "特等"),
    FlowerCross("奶桃", "奶桃", "霞粉", "特等")
    )),
    PlanetFlower("冰凌花", "沐雪季", "沐雪季 · 禾夏 H84 区星屿采集", listOf(
    FlowerCross("白", "红", "奶桃", "优质"), FlowerCross("白", "橙", "奶黄", "优质"),
    FlowerCross("白", "奶黄", "浅蓝", "珍稀"), FlowerCross("白", "浅蓝", "寒霜", "特等")
    )),

    PlanetFlower("矮牵牛", "其他", "", listOf(
    FlowerCross("白", "红", "朝颜", "优质"), FlowerCross("紫", "紫", "浅紫", "优质"),
    FlowerCross("朝颜", "浅紫", "浅蓝", "珍稀")
    ))
)
