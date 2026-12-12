package com.lingion.flsurfing.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.net.URLEncoder
import com.lingion.flsurfing.util.awkVValue
import com.lingion.flsurfing.util.shellConfigEscape
import com.lingion.flsurfing.util.shellQuote

data class ProxyNode(
    val name: String,
    val type: String,
    val delayMs: Int?
)

data class ProxyGroup(
    val name: String,
    val type: String,
    val now: String,
    val all: List<String>
)

data class TrafficSample(
    val upBytesPerSec: Long = 0L,
    val downBytesPerSec: Long = 0L
)

data class ConnectionItem(
    val id: String,
    val host: String,
    val network: String,
    val rule: String,
    val chains: String,
    val uploadBytes: Long,
    val downloadBytes: Long
)

data class ConnectionsSnapshot(
    val uploadTotal: Long = 0L,
    val downloadTotal: Long = 0L,
    val connections: List<ConnectionItem> = emptyList()
)

data class RuleItem(
    val type: String,
    val payload: String,
    val proxy: String
)

data class AppFilterEntry(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
    val isBypassed: Boolean
)

data class BoxConfigState(
    val proxyMode: String = "blacklist",
    val proxyMethod: String = "TPROXY",
    val enableCellular: Boolean = true,
    val enableWifi: Boolean = true,
    val enableSsidFilter: Boolean = false,
    val wifiListMode: String = "blacklist",
    val blacklistSsids: String = "",
    val whitelistSsids: String = "",
    val bypassCountTotal: Int = 0,
    val rawEntries: List<String> = emptyList(),
    val bypassedUserPackages: Set<String> = emptySet(),
    val bypassedSystemOrDualEntries: List<String> = emptyList()
)

data class ConfigOverrideState(
    val enhancedMode: String = "fake-ip",
    val ipv6: Boolean = false,
    val intervalSec: Int = 60,
    val rejectQuic: Boolean = true
)

object SurfingBackend {
    private const val API_BASE = "http://127.0.0.1:9090"
    private const val BOX_CONFIG = "/data/adb/box_bll/scripts/box.config"
    private const val CONFIG_YAML = "/data/adb/box_bll/clash/config.yaml"
    private const val SUB_FILE = "/data/adb/box_bll/clash/proxies/subscribe_urls.txt"
    private const val CLASH_BIN = "/data/adb/box_bll/bin/clash"
    private const val CLASH_DIR = "/data/adb/box_bll/clash"
    private const val BOX_SERVICE = "/data/adb/box_bll/scripts/box.service"
    private const val BOX_IPTABLES = "/data/adb/box_bll/scripts/box.iptables"
    private const val MODULE_DISABLE = "/data/adb/modules/Surfing/disable"
    private const val TEST_URL = "https://cp.cloudflare.com/generate_204"

    suspend fun runRoot(cmd: String): Pair<Int, String> = withContext(Dispatchers.IO) {
        try {
            val proc = ProcessBuilder("su", "-c", cmd)
                .redirectErrorStream(true)
                .start()
            val out = proc.inputStream.bufferedReader().readText()
            val code = proc.waitFor()
            code to out.trim()
        } catch (e: Exception) {
            -1 to (e.message ?: "su error")
        }
    }

    suspend fun fetchVersion(): String? = withContext(Dispatchers.IO) {
        runCatching {
            val json = JSONObject(httpGet("$API_BASE/version"))
            json.optString("version").takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    suspend fun fetchMode(): String = withContext(Dispatchers.IO) {
        runCatching {
            JSONObject(httpGet("$API_BASE/configs")).optString("mode", "rule")
        }.getOrDefault("rule")
    }

    suspend fun setMode(mode: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            httpPatch("$API_BASE/configs", JSONObject().put("mode", mode).toString())
            true
        }.getOrDefault(false)
    }

    suspend fun startService(): Pair<Boolean, String> {
        val (code, out) = runRoot(
            "rm -f $MODULE_DISABLE /data/adb/box_bll/manual && " +
                "$BOX_SERVICE start >> /data/adb/box_bll/run/run.log 2>> /data/adb/box_bll/run/run_error.log && " +
                "$BOX_IPTABLES enable >> /data/adb/box_bll/run/run.log 2>> /data/adb/box_bll/run/run_error.log"
        )
        return (code == 0) to out
    }

    suspend fun stopService(): Pair<Boolean, String> {
        val (code, out) = runRoot(
            "$BOX_IPTABLES disable >/dev/null 2>&1 || true; " +
                "$BOX_SERVICE stop >/dev/null 2>&1 || true; " +
                "touch $MODULE_DISABLE"
        )
        return (code == 0) to out
    }

    suspend fun restartService(): Pair<Boolean, String> {
        val (code, out) = runRoot(
            "rm -f $MODULE_DISABLE /data/adb/box_bll/manual && " +
                "$BOX_IPTABLES disable >/dev/null 2>&1 || true; " +
                "$BOX_SERVICE stop >/dev/null 2>&1 || true; " +
                "sleep 1 && " +
                "$BOX_SERVICE start >> /data/adb/box_bll/run/run.log 2>> /data/adb/box_bll/run/run_error.log && " +
                "$BOX_IPTABLES enable >> /data/adb/box_bll/run/run.log 2>> /data/adb/box_bll/run/run_error.log"
        )
        return (code == 0) to out
    }

    suspend fun reloadCore(): Boolean = withContext(Dispatchers.IO) {
        val ok = runCatching {
            val body = JSONObject().put("path", CONFIG_YAML).toString()
            httpPut("$API_BASE/configs?force=true", body)
            true
        }.getOrDefault(false)
        if (ok) {
            runRoot("$BOX_IPTABLES renew >/dev/null 2>&1 || true")
        }
        ok
    }

    suspend fun probeSiteLatency(targetUrl: String): Int = withContext(Dispatchers.IO) {
        runCatching {
            val start = System.currentTimeMillis()
            val proxy = Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", 7890))
            val conn = (URL(targetUrl).openConnection(proxy) as HttpURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = 4000
                readTimeout = 4000
                instanceFollowRedirects = false
            }
            val code = conn.responseCode
            conn.disconnect()
            if (code in 200..399) (System.currentTimeMillis() - start).toInt() else -1
        }.getOrDefault(-1)
    }

    suspend fun fetchProxies(): Pair<List<ProxyGroup>, Map<String, ProxyNode>> = withContext(Dispatchers.IO) {
        val raw = runCatching { httpGet("$API_BASE/proxies") }.getOrNull()
            ?: return@withContext emptyList<ProxyGroup>() to emptyMap()
        runCatching { parseProxies(raw) }.getOrDefault(emptyList<ProxyGroup>() to emptyMap())
    }

    suspend fun selectProxy(group: String, node: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val encGroup = URLEncoder.encode(group, "UTF-8").replace("+", "%20")
            httpPut("$API_BASE/proxies/$encGroup", JSONObject().put("name", node).toString())
            true
        }.getOrDefault(false)
    }

    suspend fun testProxyDelay(name: String): Int? = withContext(Dispatchers.IO) {
        runCatching {
            val encName = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
            val encUrl = URLEncoder.encode(TEST_URL, "UTF-8")
            val res = httpGet("$API_BASE/proxies/$encName/delay?timeout=5000&url=$encUrl", readTimeoutMs = 8000)
            parseDelay(res)
        }.getOrNull()
    }

    suspend fun testGroupDelay(group: String): Map<String, Int> = withContext(Dispatchers.IO) {
        runCatching {
            val encGroup = URLEncoder.encode(group, "UTF-8").replace("+", "%20")
            val encUrl = URLEncoder.encode(TEST_URL, "UTF-8")
            val res = httpGet("$API_BASE/group/$encGroup/delay?timeout=5000&url=$encUrl", readTimeoutMs = 8000)
            parseGroupDelay(res)
        }.getOrDefault(emptyMap())
    }

    suspend fun fetchConnections(): ConnectionsSnapshot = withContext(Dispatchers.IO) {
        runCatching { parseConnections(httpGet("$API_BASE/connections")) }.getOrDefault(ConnectionsSnapshot())
    }

    suspend fun closeConnection(id: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            httpDelete("$API_BASE/connections/$id")
            true
        }.getOrDefault(false)
    }

    suspend fun closeAllConnections(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            httpDelete("$API_BASE/connections")
            true
        }.getOrDefault(false)
    }

    suspend fun fetchRules(): List<RuleItem> = withContext(Dispatchers.IO) {
        runCatching { parseRules(httpGet("$API_BASE/rules")) }.getOrDefault(emptyList())
    }

    suspend fun fetchLogs(): List<String> {
        val (_, out) = runRoot(
            "echo '=== run.log ==='; tail -n 25 /data/adb/box_bll/run/run.log 2>/dev/null; " +
                "echo '=== clash.log ==='; ls -t $CLASH_DIR/log/clash_*.log 2>/dev/null | head -n 1 | xargs tail -n 60 2>/dev/null"
        )
        return out.lines().filter { it.isNotBlank() }
    }

    fun streamTraffic(): Flow<TrafficSample> = flow {
        while (currentCoroutineContext().isActive) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL("$API_BASE/traffic").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 2000
                    readTimeout = 5000
                }
                if (conn.responseCode == 200) {
                    BufferedReader(InputStreamReader(conn.inputStream)).use { reader ->
                        while (currentCoroutineContext().isActive) {
                            val line = reader.readLine() ?: break
                            if (line.isNotBlank()) {
                                val obj = JSONObject(line)
                                emit(TrafficSample(obj.optLong("up"), obj.optLong("down")))
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                emit(TrafficSample())
            } finally {
                conn?.disconnect()
            }
            kotlinx.coroutines.delay(1500)
        }
    }.flowOn(Dispatchers.IO)

    suspend fun loadAppFilter(context: Context): Pair<BoxConfigState, List<AppFilterEntry>> = withContext(Dispatchers.IO) {
        val (_, cfgText) = runRoot("cat $BOX_CONFIG")
        val rawEntries = parseUserPackagesList(cfgText)

        val pm = context.packageManager
        val installed = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        val userPkgSet = installed.filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
            .map { it.packageName }
            .toSet()

        val bypassedUserPackages = mutableSetOf<String>()
        val preservedOthers = mutableListOf<String>()
        for (entry in rawEntries) {
            if (entry.startsWith("0:")) {
                val pkg = entry.removePrefix("0:")
                if (pkg in userPkgSet) {
                    bypassedUserPackages.add(pkg)
                } else {
                    preservedOthers.add(entry)
                }
            } else {
                preservedOthers.add(entry)
            }
        }

        val appEntries = installed
            .filter { it.packageName != context.packageName }
            .map { info ->
                val isSys = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val isBypassed = if (isSys) {
                    "0:${info.packageName}" in rawEntries
                } else {
                    info.packageName in bypassedUserPackages
                }
                AppFilterEntry(
                    packageName = info.packageName,
                    label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(info.packageName),
                    isSystem = isSys,
                    isBypassed = isBypassed
                )
            }
            .sortedWith(compareBy<AppFilterEntry> { !it.isBypassed }.thenBy { it.isSystem }.thenBy { it.label.lowercase() })

        BoxConfigState(
            proxyMode = parseBoxProp(cfgText, "proxy_mode", "blacklist"),
            proxyMethod = parseBoxProp(cfgText, "proxy_method", "TPROXY"),
            enableCellular = parseBoxProp(cfgText, "enable_cellular_proxy", "true") == "true",
            enableWifi = parseBoxProp(cfgText, "enable_wifi_proxy", "true") == "true",
            enableSsidFilter = parseBoxProp(cfgText, "enable_ssid_filter", "false") == "true",
            wifiListMode = parseBoxProp(cfgText, "use_wifi_list_mode", "blacklist"),
            blacklistSsids = parseBoxProp(cfgText, "blacklist_wifi_ssids", ""),
            whitelistSsids = parseBoxProp(cfgText, "whitelist_wifi_ssids", ""),
            bypassCountTotal = rawEntries.size,
            rawEntries = rawEntries,
            bypassedUserPackages = bypassedUserPackages,
            bypassedSystemOrDualEntries = preservedOthers
        ) to appEntries
    }

    suspend fun saveAppFilter(
        selectedUserPackages: Set<String>,
        preservedSystemAndDual: List<String>,
        proxyMode: String
    ): Pair<Boolean, Int> = withContext(Dispatchers.IO) {
        val merged = (selectedUserPackages.sorted().map { "0:$it" } + preservedSystemAndDual).distinct()
        // box.config 会被 shell source, 值内 $ ` " \ 必须转义, 否则 source 时被展开或截断
        val formatted = merged.joinToString(" ") { "\"${shellConfigEscape(it)}\"" }
        // ul 走 awk -v 赋值, 反斜杠先加倍, awk 解释转义后还原为 shellConfigEscape 的结果
        val listArg = shellQuote(awkVValue(formatted))
        val modeArg = shellQuote(proxyMode)
        val cmd = """
            awk -v pm=$modeArg '/^proxy_mode=/{print "proxy_mode=\"" pm "\""; next} /^user_packages_list=\(/{print "user_packages_list=(" ul ")"; next} {print}' ul=$listArg $BOX_CONFIG > /data/local/tmp/box.config.tmp && \
            cp /data/local/tmp/box.config.tmp $BOX_CONFIG && \
            chown root:net_admin $BOX_CONFIG && \
            chmod 755 $BOX_CONFIG && \
            rm -f /data/local/tmp/box.config.tmp && \
            $BOX_IPTABLES renew >/dev/null 2>&1 || true
        """.trimIndent()
        val (code, _) = runRoot(cmd)
        (code == 0) to merged.size
    }

    suspend fun saveNetworkSettings(
        proxyMethod: String,
        enableCellular: Boolean,
        enableWifi: Boolean,
        enableSsidFilter: Boolean,
        wifiListMode: String,
        blacklistSsids: String,
        whitelistSsids: String
    ): Boolean = withContext(Dispatchers.IO) {
        // 写入文件的双引号值须先 shellConfigEscape($ ` \ 转义), 再经 awkVValue 加倍反斜杠
        // 抵消 awk -v 的转义解释, 最后 shellQuote 单引号传参防外层 shell 展开
        val bl = awkVValue(shellConfigEscape(blacklistSsids.replace("\"", "")))
        val wl = awkVValue(shellConfigEscape(whitelistSsids.replace("\"", "")))
        val pmArg = shellQuote(awkVValue(proxyMethod))
        val ecArg = shellQuote(enableCellular.toString())
        val ewArg = shellQuote(enableWifi.toString())
        val esArg = shellQuote(enableSsidFilter.toString())
        val wmArg = shellQuote(awkVValue(wifiListMode))
        val blArg = shellQuote(bl)
        val wlArg = shellQuote(wl)
        val cmd = """
            awk -v pm=$pmArg -v ec=$ecArg -v ew=$ewArg -v es=$esArg -v wm=$wmArg -v bl=$blArg -v wl=$wlArg '
            /^proxy_method=/{print "proxy_method=\"" pm "\""; next}
            /^enable_cellular_proxy=/{print "enable_cellular_proxy=\"" ec "\""; next}
            /^enable_wifi_proxy=/{print "enable_wifi_proxy=\"" ew "\""; next}
            /^enable_ssid_filter=/{print "enable_ssid_filter=\"" es "\""; next}
            /^use_wifi_list_mode=/{print "use_wifi_list_mode=\"" wm "\""; next}
            /^blacklist_wifi_ssids=/{print "blacklist_wifi_ssids=\"" bl "\""; next}
            /^whitelist_wifi_ssids=/{print "whitelist_wifi_ssids=\"" wl "\""; next}
            {print}' $BOX_CONFIG > /data/local/tmp/box.config.tmp && \
            cp /data/local/tmp/box.config.tmp $BOX_CONFIG && \
            chown root:net_admin $BOX_CONFIG && \
            chmod 755 $BOX_CONFIG && \
            rm -f /data/local/tmp/box.config.tmp
        """.trimIndent()
        val (code, _) = runRoot(cmd)
        if (code == 0) {
            restartService().first
        } else false
    }

    suspend fun loadConfigOverrides(): ConfigOverrideState = withContext(Dispatchers.IO) {
        // 旧实现 head -n 120 截断: 订阅配置节点列表在前时 dns/enhanced-mode 常在 120 行之后,
        // 会误读成默认值; 改为全文 targeted grep, 各取首个匹配
        val (_, head) = runRoot(
            "grep -m1 'enhanced-mode:' $CONFIG_YAML; grep -m1 '^ipv6:' $CONFIG_YAML; grep -m1 'interval:' $CONFIG_YAML"
        )
        val enhanced = Regex("""enhanced-mode:\s*(\S+)""").find(head)?.groupValues?.get(1) ?: "fake-ip"
        val ipv6 = Regex("""^ipv6:\s*(true|false)""", RegexOption.MULTILINE).find(head)?.groupValues?.get(1) == "true"
        val interval = Regex("""interval:\s*(\d+)""").find(head)?.groupValues?.get(1)?.toIntOrNull() ?: 60
        val (_, rulesHead) = runRoot("grep -A 12 '^rules:' $CONFIG_YAML")
        val rejectQuic = rulesHead.contains("AND,((NETWORK,udp),(DST-PORT,443)),REJECT")
        ConfigOverrideState(enhanced, ipv6, interval, rejectQuic)
    }

    suspend fun applyConfigOverrides(
        enhancedMode: String,
        intervalSec: Int,
        ipv6: Boolean,
        rejectQuic: Boolean
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        // 变换在 Kotlin 侧完成(可单测), 设备端只做 备份→写入→clash -t 校验→落盘
        val (catCode, yaml) = runRoot("cat $CONFIG_YAML")
        if (catCode != 0 || yaml.isBlank()) {
            return@withContext false to "读取 config.yaml 失败"
        }
        val transformed = applyOverridesToYaml(yaml, enhancedMode, intervalSec, ipv6, rejectQuic)
        val b64 = android.util.Base64.encodeToString(transformed.toByteArray(), android.util.Base64.NO_WRAP)
        val cmd = """
            cp $CONFIG_YAML /data/local/tmp/cfg.bak && \
            echo ${shellQuote(b64)} | base64 -d > /data/local/tmp/cfg.new && \
            $CLASH_BIN -t -d $CLASH_DIR -f /data/local/tmp/cfg.new && \
            cp /data/local/tmp/cfg.new $CONFIG_YAML && \
            chown root:net_admin $CONFIG_YAML && chmod 644 $CONFIG_YAML && \
            rm -f /data/local/tmp/cfg.new
        """.trimIndent()
        val (code, out) = runRoot(cmd)
        if (code == 0) {
            reloadCore()
            true to "配置已校验并热重载"
        } else {
            false to out.takeLast(200)
        }
    }

    suspend fun loadSubscriptionUrl(): String = withContext(Dispatchers.IO) {
        // 旧实现丢弃退出码直接回显输出: 无 root 设备上 su 的错误文本会被当成订阅 URL 填进输入框
        val (code, out) = runRoot("cat $SUB_FILE 2>/dev/null | head -n 1")
        parseSubscriptionUrl(code, out)
    }

    suspend fun updateSubscription(url: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return@withContext false to "请输入有效的 http/https 订阅链接"
        }
        // 订阅 URL 常含 $ & 等字符, 必须单引号传参防 shell 展开;
        // 订阅文件在拉取并校验成功后才写入, 失败时保持旧 URL 不被覆盖
        val urlArg = shellQuote(url)
        val cmd = """
            mkdir -p $CLASH_DIR/proxies && \
            curl -fsSL --connect-timeout 15 -A "FlClash/v0.9.5 clash-verge Platform/android" $urlArg -o /data/local/tmp/sub_new.yaml && \
            $CLASH_BIN -t -d $CLASH_DIR -f /data/local/tmp/sub_new.yaml && \
            cp $CONFIG_YAML $CONFIG_YAML.bak_sub && \
            cp /data/local/tmp/sub_new.yaml $CONFIG_YAML && \
            chown root:net_admin $CONFIG_YAML && chmod 644 $CONFIG_YAML && \
            printf '%s\n' $urlArg > $SUB_FILE && \
            rm -f /data/local/tmp/sub_new.yaml
        """.trimIndent()
        val (code, out) = runRoot(cmd)
        if (code == 0) {
            reloadCore()
            true to "订阅更新并重载成功"
        } else {
            false to out.takeLast(240)
        }
    }

    private fun httpGet(urlStr: String, readTimeoutMs: Int = 4000): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 2000
            readTimeout = readTimeoutMs
        }
        try {
            // 4xx/5xx 时 inputStream 会抛 IOException, 错误体在 errorStream
            // (如测速超时的 {"message":"Timeout"}), 需要读出来交给解析层
            val stream = if (conn.responseCode in 200..299) conn.inputStream
            else conn.errorStream ?: conn.inputStream
            return stream.bufferedReader().readText()
        } finally {
            conn.disconnect()
        }
    }

    private fun httpPut(urlStr: String, body: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            connectTimeout = 2000
            readTimeout = 4000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray()) }
            return conn.inputStream.bufferedReader().readText()
        } finally {
            conn.disconnect()
        }
    }

    private fun httpPatch(urlStr: String, body: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "PATCH"
            connectTimeout = 2000
            readTimeout = 4000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray()) }
            return conn.inputStream.bufferedReader().readText()
        } finally {
            conn.disconnect()
        }
    }

    private fun httpDelete(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "DELETE"
            connectTimeout = 2000
            readTimeout = 4000
        }
        try {
            return conn.inputStream.bufferedReader().readText()
        } finally {
            conn.disconnect()
        }
    }
}
