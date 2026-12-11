package com.lingion.flsurfing.data

/**
 * config.yaml 覆写的纯文本变换, 与 root/Android 无关, 便于 JVM 单元测试。
 * 在 Kotlin 侧完成变换后再交给 clash -t 校验, 替代设备端 sed(无法安全增删规则行)。
 */

private const val REJECT_QUIC_RULE = "AND,((NETWORK,udp),(DST-PORT,443)),REJECT"

fun applyOverridesToYaml(
    yaml: String,
    enhancedMode: String,
    intervalSec: Int,
    ipv6: Boolean,
    rejectQuic: Boolean
): String {
    val lines = yaml.lines().toMutableList()

    // enhanced-mode / interval: 与原 sed 语义一致, 替换行内已有值
    for (i in lines.indices) {
        lines[i] = lines[i]
            .replace(Regex("""enhanced-mode:\s*\S+"""), "enhanced-mode: $enhancedMode")
            .replace(Regex("""interval:\s*\d+"""), "interval: $intervalSec")
    }

    // ipv6: 仅匹配顶层键; 缺失时追加到文件末尾(顶层)
    val ipv6Idx = lines.indexOfFirst { Regex("""^ipv6:\s*(true|false)\s*$""").matches(it) }
    if (ipv6Idx >= 0) {
        lines[ipv6Idx] = "ipv6: $ipv6"
    } else {
        lines.add("ipv6: $ipv6")
    }

    // REJECT QUIC 规则: 关闭时删除, 开启时插到 rules: 后第一条(保持既有缩进)
    val quicIdx = lines.indexOfFirst { it.contains(REJECT_QUIC_RULE) }
    if (!rejectQuic) {
        if (quicIdx >= 0) lines.removeAt(quicIdx)
    } else if (quicIdx < 0) {
        val rulesIdx = lines.indexOfFirst { Regex("""^rules:\s*$""").matches(it) }
        if (rulesIdx >= 0) {
            val indent = lines.getOrNull(rulesIdx + 1)
                ?.takeWhile { it == ' ' }
                ?.takeIf { it.isNotEmpty() } ?: "  "
            lines.add(rulesIdx + 1, "$indent- $REJECT_QUIC_RULE")
        }
    }

    return lines.joinToString("\n")
}
