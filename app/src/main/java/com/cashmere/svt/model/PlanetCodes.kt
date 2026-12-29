package com.cashmere.svt.model

import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.util.Locale

private val codeTimeFormat = DateTimeFormatter.ofPattern("'至 'uuuu.MM.dd HH:mm'（北京时间）'", Locale.ROOT)
    .withResolverStyle(ResolverStyle.STRICT)

private fun beijingDeadline(text: String): Long? {
    if (text == "效期未确认") return null
    return try {
        LocalDateTime.parse(text, codeTimeFormat).toInstant(ZoneOffset.ofHours(8)).toEpochMilli()
    } catch (_: DateTimeParseException) {
        null
    }
}

data class PlanetCode(val code: String, val reward: String, val tag: String, val expiry: String, val region: String) {
    private val deadline = beijingDeadline(expiry)
    val hasDeadline get() = deadline != null
    fun isExpired(nowMs: Long) = deadline != null && nowMs >= deadline
    fun matches(term: String) = listOf(code, reward, tag, expiry, region).any { it.contains(term.trim(), true) }
}

fun filterCodes(region: String, filter: String, focus: String, used: Set<String>, nowMs: Long = System.currentTimeMillis()) =
    codes.filter { row ->
        (focus.isEmpty() || row.code == focus) && (region == ALL || row.region == region) &&
            row.isExpired(nowMs) == (filter == "已过期") &&
            when (filter) {
                "效期未确认" -> !row.hasDeadline
                "限时礼包" -> row.hasDeadline
                "未标记" -> row.code !in used
                else -> true
            }
    }

fun unusedCodeText(rows: List<PlanetCode>, used: Set<String>, nowMs: Long = System.currentTimeMillis()) =
    rows.filterNot { it.code in used || it.isExpired(nowMs) }.joinToString("\n") { it.code }

// 未能读到标记或没有可填入的码时，保留用户草稿。
fun unusedDomesticCodes(rows: List<PlanetCode>, used: Set<String>?, nowMs: Long = System.currentTimeMillis()): String? =
    used?.let { unusedCodeText(rows.filter { it.region == "国服" }, it, nowMs).ifEmpty { null } }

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
    PlanetCode("ABP43HSNWSGE", "露芽*60", "年末赠礼", "至 2026.12.31 23:59（北京时间）", "国服"),
    PlanetCode("PTPL1204", "奇物海哨*10", "公测前瞻", "至 2027.01.03 10:00（北京时间）", "国际服"),
    PlanetCode("EB6BZW2FK4YV", "小海哨*1、露芽*60", "国际服礼包", "至 2027.02.24 23:59（北京时间）", "国际服"),
    PlanetCode("PTPL1204COZY", "露芽*60", "国际服礼包", "至 2027.02.24 23:59（北京时间）", "国际服"),
    PlanetCode("PTPL1204MUFFIN", "碎钱*100、碎木*10", "国际服礼包", "效期未确认", "国际服"),
    PlanetCode("PTPL1204CHIITAN", "碎钱*100、石英*2", "国际服礼包", "效期未确认", "国际服"),
    PlanetCode("PTPL1204SMURFS", "碎钱*100、热木*10", "国际服礼包", "至 2027.02.24 23:59（北京时间）", "国际服"),
    PlanetCode("CUPTPL1204", "碎钱*100、石英*1、碎石*10", "国际服礼包", "至 2027.02.24 23:59（北京时间）", "国际服"),
    PlanetCode("QB6TGE3Q4R4V", "露芽*40", "友邻茶会", "至 2026.12.31 23:59（北京时间）", "国际服"),
    PlanetCode("PEPXMAS1225", "露芽*20、绿色仙女棒*2", "节日赠礼", "至 2026.12.31 23:59（北京时间）", "国际服"),
    PlanetCode("PTPLCOZYGIFT", "奇物海哨*5", "冬日赠礼", "至 2027.01.05 23:59（北京时间）", "国际服"),
    PlanetCode("9ANAGW395R5Z", "露芽*60", "新年赠礼", "至 2027.02.14 23:59（北京时间）", "国际服"),
    PlanetCode("PTPL1204MIRALA", "碎钱*100、碎木*10", "国际服礼包", "至 2027.02.24 23:59（北京时间）", "国际服"),
    PlanetCode("PTPL1204WINX", "碎钱*100、原木*10", "国际服礼包", "至 2027.02.24 23:59（北京时间）", "国际服"),
    PlanetCode("PTPL1204PLANET", "碎钱*100、碎贝壳*10", "国际服礼包", "效期未确认", "国际服"),
    PlanetCode("PTPL1204LOOPY", "碎钱*100、铁矿石*2", "国际服礼包", "效期未确认", "国际服"),
    PlanetCode("PTPL1204LIFESIM", "碎钱*100、碎木*10、碎石*8", "国际服礼包", "效期未确认", "国际服"),
    PlanetCode("PTPL1204GA", "碎钱*100、碎木*10、碎石*8", "国际服礼包", "效期未确认", "国际服"),
    PlanetCode("PTPL1204LIFE3", "石英*3", "国际服礼包", "效期未确认", "国际服"),
)

// 仅查找期限时忽略输入大小写。导出、发送和存储仍使用原码值。
private val codesByValue = codes.associateBy { it.code.uppercase() }

fun isExpiredCode(value: String, nowMs: Long) = codesByValue[value.trim().uppercase()]?.isExpired(nowMs) == true

fun eligibleBatchCodes(input: List<String>, nowMs: Long) = input.filterNot { isExpiredCode(it, nowMs) }
