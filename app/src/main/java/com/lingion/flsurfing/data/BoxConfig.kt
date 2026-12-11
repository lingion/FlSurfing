package com.lingion.flsurfing.data

/**
 * box.config(shell 变量文件)的纯文本解析, 与 root/Android 无关, 便于 JVM 单元测试。
 */

fun parseBoxProp(cfgText: String, key: String, def: String): String =
    Regex("""$key="([^"]*)"""").find(cfgText)?.groupValues?.get(1) ?: def

fun parseUserPackagesList(cfgText: String): List<String> {
    val listMatch = Regex("""user_packages_list=\(([^)]*)\)""").find(cfgText) ?: return emptyList()
    return Regex(""""([^"]+)"""").findAll(listMatch.groupValues[1]).map { it.groupValues[1] }.toList()
}
