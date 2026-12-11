package com.lingion.flsurfing.util

import java.util.Locale

/** 字节量人性化显示, 固定 ROOT locale 保证任何系统语言下格式一致。 */
fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "${bytes}B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.ROOT, "%.1fKB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.ROOT, "%.1fMB", mb)
    val gb = mb / 1024.0
    if (gb < 1024) return String.format(Locale.ROOT, "%.2fGB", gb)
    return String.format(Locale.ROOT, "%.2fTB", gb / 1024.0)
}

private val DOMESTIC_PREFIXES = listOf(
    "com.tencent.", "com.ss.android.", "com.alibaba.", "com.taobao.",
    "com.tmall.", "com.eg.android.AlipayGphone", "com.jingdong.", "com.jd.",
    "com.xunmeng.pinduoduo", "com.baidu.", "com.sina.", "com.netease.",
    "tv.danmaku.", "com.xingin.xhs", "com.zhihu.", "com.autonavi.",
    "com.sankuai.", "me.ele", "com.didiglobal.", "com.ctrip.",
    "com.smile.gifmaker", "com.kuaishou.", "com.dragon.read",
    "com.unionpay", "com.icbc", "com.chinamworld.", "com.cmbchina.",
    "com.ccb.", "cn.gov.", "com.mihoyo.", "com.hypergryph."
)

fun isLikelyDomesticApp(pkg: String): Boolean = DOMESTIC_PREFIXES.any { pkg.startsWith(it) }
