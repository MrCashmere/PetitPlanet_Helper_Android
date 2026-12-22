package com.cashmere.svt.model

data class PlanetCode(val code: String, val reward: String, val tag: String, val expiry: String, val region: String) {
    val permanent get() = expiry == "长期有效"
    fun matches(term: String) = listOf(code, reward, tag, expiry, region).any { it.contains(term.trim(), true) }
}

fun filterCodes(region: String, filter: String, focus: String, used: Set<String>) =
    codes.filter { row ->
        (focus.isEmpty() || row.code == focus) && (region == ALL || row.region == region) &&
            when (filter) {
                "长期有效" -> row.permanent
                "限时礼包" -> !row.permanent
                "未标记" -> row.code !in used
                else -> true
            }
    }

fun unusedCodeText(rows: List<PlanetCode>,used: Set<String>) =
    rows.filterNot { it.code in used }.joinToString("\n") { it.code }

// 未能读到标记或没有可填入的码时，保留用户草稿。
fun unusedDomesticCodes(rows: List<PlanetCode>, used: Set<String>?): String? =
    used?.let { unusedCodeText(rows.filter { it.region == "国服" }, it).ifEmpty { null } }

val codes = listOf(
    PlanetCode("XBGDGOGO", "奇物海哨*5", "冬日赠礼", "至 2027.01.05", "国服"),
    PlanetCode("XBGD1204", "奇物海哨*10", "公测前瞻", "约至 2027.02", "国服"),
    PlanetCode("XBGD1204CC", "倒计时三天官号惊喜掉落", "官号掉落", "约至 2027.02", "国服"),
    PlanetCode("HANVT5WDAL86", "米游社盖楼赠送", "社区活动", "约至 2027.02", "国服"),
    PlanetCode("XBGDhykbFX", "好游快爆专属头像", "专属头像", "长期有效", "国服"),
    PlanetCode("XBGDtapHP", "tap专属头像", "专属头像", "长期有效", "国服"),
    PlanetCode("XBGDbzYY", "哔哩专属头像", "专属头像", "长期有效", "国服"),
    PlanetCode("XBGD4399ICON", "4399专属头像", "专属头像", "长期有效", "国服"),
    PlanetCode("XBGDmysGZ", "米游社专属头像", "专属头像", "长期有效", "国服"),
    PlanetCode("XBGDKLxhs", "小红书专属头像", "专属头像", "长期有效", "国服"),
    PlanetCode("XBGDwbTT", "微博专属头像", "专属头像", "长期有效", "国服"),
    PlanetCode("XBGDdyHAO", "抖音专属头像", "专属头像", "长期有效", "国服"),
    PlanetCode("MWDX1204", "小海哨1、露芽60", "其余小礼物", "约至 2027.02", "国服"),
    PlanetCode("XBGDYYDS", "碎钱50、碎石3", "其余小礼物", "约至 2027.02", "国服"),
    PlanetCode("XBGD666", "碎钱50、碎木3", "其余小礼物", "约至 2027.02", "国服"),
    PlanetCode("PTPL1204", "奇物海哨*10", "国际服礼包", "可能限时", "国际服"),
    PlanetCode("EB6BZW2FK4YV", "小海哨1、露芽60", "国际服礼包", "可能限时", "国际服"),
    PlanetCode("PTPL1204COZY", "露芽*60", "国际服礼包", "可能限时", "国际服"),
    PlanetCode("PTPL1204MUFFIN", "碎钱100、碎木10", "国际服礼包", "可能限时", "国际服"),
    PlanetCode("PTPL1204CHIITAN", "碎钱100、石英2", "国际服礼包", "可能限时", "国际服"),
    PlanetCode("PTPL1204SMURFS", "碎钱100、热木10", "国际服礼包", "可能限时", "国际服"),
    PlanetCode("CUPTPL1204", "碎钱100、石英1、碎石*10", "国际服礼包", "可能限时", "国际服"),
)
