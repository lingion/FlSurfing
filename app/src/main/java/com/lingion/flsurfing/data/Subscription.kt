package com.lingion.flsurfing.data

/**
 * subscribe_urls.txt 读取结果到订阅 URL 的纯解析层, 与 root/Android 无关, 便于 JVM 单元测试。
 * runRoot 失败(如无 root 设备上 su 不存在)时返回 -1 与错误文本,
 * 该文本绝不能被当成订阅 URL 回显到输入框; 成功输出也只取首行且必须是 http/https URL。
 */
fun parseSubscriptionUrl(code: Int, output: String): String {
    if (code != 0) return ""
    val first = output.trim().lineSequence().firstOrNull()?.trim() ?: return ""
    return if (first.startsWith("http://") || first.startsWith("https://")) first else ""
}