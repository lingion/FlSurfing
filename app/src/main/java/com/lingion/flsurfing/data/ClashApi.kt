package com.lingion.flsurfing.data

import org.json.JSONObject

/**
 * 纯 JSON 解析层: 与 HTTP/Android 无关, 便于 JVM 单元测试。
 * 输入为 Mihomo(Clash.Meta) RESTful API 的原始响应体。
 */

internal val GROUP_TYPES = setOf("Selector", "URLTest", "Fallback", "LoadBalance")

internal val GROUP_PRIORITY = listOf(
    "节点选择", "自动选择", "故障转移", "漏网之鱼", "Google", "YouTube", "GPT",
    "Gemini", "Claude", "Telegram", "GitHub", "FCM", "Apple", "微软"
)

fun parseProxies(raw: String): Pair<List<ProxyGroup>, Map<String, ProxyNode>> {
    val proxiesObj = JSONObject(raw).optJSONObject("proxies")
        ?: return emptyList<ProxyGroup>() to emptyMap()

    val groups = mutableListOf<ProxyGroup>()
    val nodeMap = mutableMapOf<String, ProxyNode>()

    val keys = proxiesObj.keys()
    while (keys.hasNext()) {
        val name = keys.next()
        val item = proxiesObj.optJSONObject(name) ?: continue
        val type = item.optString("type")
        val history = item.optJSONArray("history")
        val lastDelay = if (history != null && history.length() > 0) {
            history.getJSONObject(history.length() - 1).optInt("delay", 0)
        } else null

        nodeMap[name] = ProxyNode(name = name, type = type, delayMs = lastDelay)

        if (type in GROUP_TYPES && name != "GLOBAL") {
            val allArr = item.optJSONArray("all")
            val allList = buildList {
                if (allArr != null) {
                    for (i in 0 until allArr.length()) {
                        add(allArr.getString(i))
                    }
                }
            }
            groups.add(
                ProxyGroup(
                    name = name,
                    type = type,
                    now = item.optString("now"),
                    all = allList
                )
            )
        }
    }

    val sorted = groups.sortedWith(compareBy<ProxyGroup> { g ->
        val idx = GROUP_PRIORITY.indexOf(g.name)
        if (idx >= 0) idx else 999
    }.thenBy { it.name })

    return sorted to nodeMap
}

fun parseConnections(raw: String): ConnectionsSnapshot {
    val obj = JSONObject(raw)
    val arr = obj.optJSONArray("connections")
    val list = buildList {
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val c = arr.getJSONObject(i)
                val meta = c.optJSONObject("metadata")
                val host = meta?.optString("host").takeUnless { it.isNullOrBlank() }
                    ?: meta?.optString("destinationIP").orEmpty()
                val port = meta?.optString("destinationPort").orEmpty()
                val chainsArr = c.optJSONArray("chains")
                val chains = buildList {
                    if (chainsArr != null) {
                        for (j in 0 until chainsArr.length()) add(chainsArr.getString(j))
                    }
                }.reversed().joinToString(" → ")
                add(
                    ConnectionItem(
                        id = c.optString("id"),
                        host = if (port.isNotBlank()) "$host:$port" else host,
                        network = meta?.optString("network")?.uppercase().orEmpty(),
                        rule = c.optString("rule"),
                        chains = chains,
                        uploadBytes = c.optLong("upload"),
                        downloadBytes = c.optLong("download")
                    )
                )
            }
        }
    }
    return ConnectionsSnapshot(
        uploadTotal = obj.optLong("uploadTotal"),
        downloadTotal = obj.optLong("downloadTotal"),
        connections = list
    )
}

fun parseRules(raw: String): List<RuleItem> {
    val arr = JSONObject(raw).optJSONArray("rules") ?: return emptyList()
    return buildList {
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            add(
                RuleItem(
                    type = o.optString("type"),
                    payload = o.optString("payload"),
                    proxy = o.optString("proxy")
                )
            )
        }
    }
}

/**
 * 单节点测速响应: 成功为 {"delay": N}; 超时/不可用为 {"message": "Timeout"} 等错误体。
 * 无正延迟一律返回 null(不可用), 避免把 -1 当成毫秒数显示。
 */
fun parseDelay(raw: String): Int? {
    val d = JSONObject(raw).optInt("delay", -1)
    return d.takeIf { it > 0 }
}

/**
 * 组测速响应为 {节点名: 延迟} 映射, 超时节点值为 0 或缺失。
 * 只保留正延迟, 供"可用节点数"统计; 错误体({"message":...})自然得到空映射。
 */
fun parseGroupDelay(raw: String): Map<String, Int> {
    val obj = JSONObject(raw)
    return buildMap {
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.optInt(k, -1)
            if (v > 0) put(k, v)
        }
    }
}
