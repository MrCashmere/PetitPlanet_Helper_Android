package com.cashmere.svt.model

data class PlanetCode(val code: String, val reward: String, val tag: String, val expiry: String, val region: String) {
    val hasDeadline get() = expiry != "效期未确认"
    fun matches(term: String) = listOf(code, reward, tag, expiry, region).any { it.contains(term.trim(), true) }
}

fun filterCodes(region: String, filter: String, focus: String, used: Set<String>) =
    codes.filter { row ->
        (focus.isEmpty() || row.code == focus) && (region == ALL || row.region == region) &&
            when (filter) {
                "效期未确认" -> !row.hasDeadline
                "限时礼包" -> row.hasDeadline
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
    PlanetCode("XBGDGOGO", "奇物海哨*5", "冬日赠礼", "至 2027.01.05 23:59（北京时间）", "国服"),
    PlanetCode("XBGD1204", "奇物海哨*10", "公测前瞻", "至 2027.01.03 10:00（北京时间）", "国服"),
    PlanetCode("XBGD1204CC", "碎钱*100、石英*1、碎石*10", "官号掉落", "效期未确认", "国服"),
    PlanetCode("HANVT5WDAL86", "碎钱*300、足迹*200", "社区活动", "效期未确认", "国服"),
    PlanetCode("XBGDhykbFX", "好游快爆专属头像", "专属头像", "效期未确认", "国服"),
    PlanetCode("XBGDtapHP", "TapTap专属头像", "专属头像", "效期未确认", "国服"),
    PlanetCode("XBGDbzYY", "哔哩哔哩专属头像", "专属头像", "效期未确认", "国服"),
    PlanetCode("XBGD4399ICON", "4399游戏盒专属头像", "专属头像", "效期未确认", "国服"),
    PlanetCode("XBGDmysGZ", "米游社专属头像", "专属头像", "效期未确认", "国服"),
    PlanetCode("XBGDKLxhs", "小红书专属头像", "专属头像", "效期未确认", "国服"),
    PlanetCode("XBGDwbTT", "微博专属头像", "专属头像", "效期未确认", "国服"),
    PlanetCode("XBGDdyHAO", "抖音专属头像", "专属头像", "效期未确认", "国服"),
    PlanetCode("MWDX1204", "小海哨*1、露芽*60", "萌物登星", "效期未确认", "国服"),
    PlanetCode("XBGDYYDS", "碎钱*50、碎石*3", "其余小礼物", "效期未确认", "国服"),
    PlanetCode("XBGD666", "碎钱*50、碎木*3", "其余小礼物", "效期未确认", "国服"),
    PlanetCode("PTPL1204", "奇物海哨*10", "公测前瞻", "至 2027.01.03 10:00（北京时间）", "国际服"),
    PlanetCode("EB6BZW2FK4YV", "小海哨*1、露芽*60", "国际服礼包", "至 2027.02.24 23:59（北京时间）", "国际服"),
    PlanetCode("PTPL1204COZY", "露芽*60", "国际服礼包", "至 2027.02.24 23:59（北京时间）", "国际服"),
    PlanetCode("PTPL1204MUFFIN", "碎钱*100、碎木*10", "国际服礼包", "效期未确认", "国际服"),
    PlanetCode("PTPL1204CHIITAN", "碎钱*100、石英*2", "国际服礼包", "效期未确认", "国际服"),
    PlanetCode("PTPL1204SMURFS", "碎钱*100、热木*10", "国际服礼包", "至 2027.02.24 23:59（北京时间）", "国际服"),
    PlanetCode("CUPTPL1204", "碎钱*100、石英*1、碎石*10", "国际服礼包", "至 2027.02.24 23:59（北京时间）", "国际服"),
)
