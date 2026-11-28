package com.lingion.flsurfing

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lingion.flsurfing.data.*
import com.lingion.flsurfing.ui.theme.FlSurfingTheme
import com.lingion.flsurfing.ui.theme.SleepyShapes
import com.lingion.flsurfing.ui.theme.SleepyTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val dark = isSystemInDarkTheme()
            FlSurfingTheme(darkTheme = dark) {
                FlSurfingApp()
            }
        }
    }
}

enum class MainTab(val label: String, val icon: ImageVector) {
    Dashboard("概览", Icons.Rounded.Dashboard),
    Proxies("代理", Icons.Rounded.Public),
    AppFilter("过滤", Icons.Rounded.FilterAlt),
    Inspect("监控", Icons.Rounded.SwapVert),
    Config("配置", Icons.Rounded.Tune)
}

@Composable
fun FlSurfingApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var currentTab by remember { mutableStateOf(MainTab.Dashboard) }
    var coreVersion by remember { mutableStateOf<String?>(null) }
    var mode by remember { mutableStateOf("rule") }
    var isBusy by remember { mutableStateOf(false) }

    var groups by remember { mutableStateOf<List<ProxyGroup>>(emptyList()) }
    var nodeMap by remember { mutableStateOf<Map<String, ProxyNode>>(emptyMap()) }
    var selectedGroupName by remember { mutableStateOf("节点选择") }

    var traffic by remember { mutableStateOf(TrafficSample()) }
    var connections by remember { mutableStateOf(ConnectionsSnapshot()) }
    var rules by remember { mutableStateOf<List<RuleItem>>(emptyList()) }
    var logs by remember { mutableStateOf<List<String>>(emptyList()) }

    var boxConfigState by remember { mutableStateOf(BoxConfigState()) }
    var allApps by remember { mutableStateOf<List<AppFilterEntry>>(emptyList()) }
    var selectedUserPkgs by remember { mutableStateOf<Set<String>>(emptySet()) }

    var overrideState by remember { mutableStateOf(ConfigOverrideState()) }
    var subUrl by remember { mutableStateOf("") }
    var siteLatencies by remember { mutableStateOf<Map<String, Int?>>(mapOf("Google" to null, "Cloudflare" to null, "GitHub" to null, "Instagram" to null)) }

    suspend fun refreshCore() {
        val ver = SurfingBackend.fetchVersion()
        coreVersion = ver
        if (ver != null) {
            mode = SurfingBackend.fetchMode()
            val (g, m) = SurfingBackend.fetchProxies()
            groups = g
            nodeMap = m
            if (g.isNotEmpty() && g.none { it.name == selectedGroupName }) {
                selectedGroupName = g.first().name
            }
            connections = SurfingBackend.fetchConnections()
        } else {
            groups = emptyList()
            nodeMap = emptyMap()
            connections = ConnectionsSnapshot()
        }
    }

    suspend fun refreshApps() {
        val (cfg, apps) = SurfingBackend.loadAppFilter(context)
        boxConfigState = cfg
        allApps = apps
        selectedUserPkgs = cfg.bypassedUserPackages
    }

    suspend fun refreshConfigScreen() {
        overrideState = SurfingBackend.loadConfigOverrides()
        subUrl = SurfingBackend.loadSubscriptionUrl()
    }

    LaunchedEffect(Unit) {
        refreshCore()
        refreshApps()
        refreshConfigScreen()
        launch {
            SurfingBackend.streamTraffic().collect { sample ->
                traffic = sample
            }
        }
        while (true) {
            delay(2500)
            coreVersion = SurfingBackend.fetchVersion()
            if (coreVersion != null && (currentTab == MainTab.Inspect || currentTab == MainTab.Dashboard)) {
                connections = SurfingBackend.fetchConnections()
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                MainTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = currentTab == tab,
                        onClick = {
                            currentTab = tab
                            scope.launch {
                                when (tab) {
                                    MainTab.Proxies -> refreshCore()
                                    MainTab.AppFilter -> if (allApps.isEmpty()) refreshApps()
                                    MainTab.Inspect -> {
                                        refreshCore()
                                        if (rules.isEmpty()) rules = SurfingBackend.fetchRules()
                                        logs = SurfingBackend.fetchLogs()
                                    }
                                    MainTab.Config -> {
                                        refreshApps()
                                        refreshConfigScreen()
                                    }
                                    else -> Unit
                                }
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label, style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (currentTab) {
                MainTab.Dashboard -> DashboardScreen(
                    coreVersion = coreVersion,
                    mode = mode,
                    proxyMethod = boxConfigState.proxyMethod,
                    isBusy = isBusy,
                    traffic = traffic,
                    connections = connections,
                    bypassTotalCount = boxConfigState.bypassCountTotal,
                    bypassUserCount = selectedUserPkgs.size,
                    activeNode = groups.firstOrNull { it.name == "漏网之鱼" }?.now
                        ?: groups.firstOrNull { it.name == "节点选择" }?.now
                        ?: "—",
                    siteLatencies = siteLatencies,
                    onProbeSites = {
                        scope.launch {
                            val targets = listOf(
                                "Google" to "https://www.google.com/generate_204",
                                "Cloudflare" to "https://cp.cloudflare.com/generate_204",
                                "GitHub" to "https://github.com",
                                "Instagram" to "https://www.instagram.com/"
                            )
                            val res = targets.map { (name, url) ->
                                name to async { SurfingBackend.probeSiteLatency(url) }
                            }.associate { (name, def) -> name to def.await() }
                            siteLatencies = res
                        }
                    },
                    onToggleStartStop = {
                        scope.launch {
                            isBusy = true
                            val running = coreVersion != null
                            if (running) {
                                SurfingBackend.stopService()
                                delay(600)
                                snackbarHostState.showSnackbar("Surfing 已停止")
                            } else {
                                val (ok, _) = SurfingBackend.startService()
                                delay(1500)
                                snackbarHostState.showSnackbar(if (ok) "Surfing 已启动" else "启动失败，请检查 Root 权限")
                            }
                            refreshCore()
                            isBusy = false
                        }
                    },
                    onReload = {
                        scope.launch {
                            isBusy = true
                            val ok = SurfingBackend.reloadCore()
                            refreshCore()
                            snackbarHostState.showSnackbar(if (ok) "配置与防火墙已重载" else "重载失败")
                            isBusy = false
                        }
                    },
                    onModeChange = { newMode ->
                        scope.launch {
                            if (SurfingBackend.setMode(newMode)) mode = newMode
                        }
                    }
                )

                MainTab.Proxies -> ProxiesScreen(
                    groups = groups,
                    nodeMap = nodeMap,
                    selectedGroupName = selectedGroupName,
                    onSelectGroup = { selectedGroupName = it },
                    onSelectNode = { group, node ->
                        scope.launch {
                            if (SurfingBackend.selectProxy(group, node)) refreshCore()
                        }
                    },
                    onTestGroup = { group ->
                        scope.launch {
                            isBusy = true
                            SurfingBackend.testGroupDelay(group)
                            refreshCore()
                            isBusy = false
                        }
                    },
                    onTestSingle = { node ->
                        scope.launch {
                            SurfingBackend.testProxyDelay(node)
                            refreshCore()
                        }
                    }
                )

                MainTab.AppFilter -> AppFilterScreen(
                    apps = allApps,
                    selectedUserPkgs = selectedUserPkgs,
                    proxyMode = boxConfigState.proxyMode,
                    totalSavedWithSystem = boxConfigState.bypassCountTotal,
                    isBusy = isBusy,
                    onProxyModeChange = { newPm ->
                        boxConfigState = boxConfigState.copy(proxyMode = newPm)
                    },
                    onToggleUserPkg = { pkg ->
                        selectedUserPkgs = if (pkg in selectedUserPkgs) selectedUserPkgs - pkg else selectedUserPkgs + pkg
                    },
                    onSelectAllDomestic = {
                        val domesticMatches = allApps.filter { !it.isSystem && isLikelyDomesticApp(it.packageName) }
                            .map { it.packageName }
                        selectedUserPkgs = selectedUserPkgs + domesticMatches
                    },
                    onSave = {
                        scope.launch {
                            isBusy = true
                            val (ok, total) = SurfingBackend.saveAppFilter(
                                selectedUserPackages = selectedUserPkgs,
                                preservedSystemAndDual = boxConfigState.bypassedSystemOrDualEntries,
                                proxyMode = boxConfigState.proxyMode
                            )
                            refreshApps()
                            snackbarHostState.showSnackbar(
                                if (ok) "已保存并刷新防火墙（用户 ${selectedUserPkgs.size} + 系统/分身共 $total 条）"
                                else "保存失败，请检查 Root 权限"
                            )
                            isBusy = false
                        }
                    }
                )

                MainTab.Inspect -> InspectScreen(
                    snapshot = connections,
                    rules = rules,
                    logs = logs,
                    onCloseOne = { id ->
                        scope.launch {
                            SurfingBackend.closeConnection(id)
                            connections = SurfingBackend.fetchConnections()
                        }
                    },
                    onCloseAll = {
                        scope.launch {
                            SurfingBackend.closeAllConnections()
                            delay(250)
                            connections = SurfingBackend.fetchConnections()
                            snackbarHostState.showSnackbar("已断开全部连接")
                        }
                    },
                    onRefreshAll = {
                        scope.launch {
                            connections = SurfingBackend.fetchConnections()
                            rules = SurfingBackend.fetchRules()
                            logs = SurfingBackend.fetchLogs()
                        }
                    }
                )

                MainTab.Config -> ConfigNetworkScreen(
                    boxState = boxConfigState,
                    overrideState = overrideState,
                    initialSubUrl = subUrl,
                    isBusy = isBusy,
                    onUpdateSub = { url ->
                        scope.launch {
                            isBusy = true
                            val (ok, msg) = SurfingBackend.updateSubscription(url)
                            if (ok) refreshCore()
                            snackbarHostState.showSnackbar(msg)
                            isBusy = false
                        }
                    },
                    onSaveOverrides = { enhanced, interval ->
                        scope.launch {
                            isBusy = true
                            val (ok, msg) = SurfingBackend.applyConfigOverrides(enhanced, interval)
                            if (ok) {
                                refreshConfigScreen()
                                refreshCore()
                            }
                            snackbarHostState.showSnackbar(msg)
                            isBusy = false
                        }
                    },
                    onSaveNetwork = { method, cell, wifi, ssidFilter, listMode, bl, wl ->
                        scope.launch {
                            isBusy = true
                            val ok = SurfingBackend.saveNetworkSettings(method, cell, wifi, ssidFilter, listMode, bl, wl)
                            delay(1200)
                            refreshApps()
                            refreshCore()
                            snackbarHostState.showSnackbar(if (ok) "网络设置已保存并重启生效" else "保存失败")
                            isBusy = false
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun DashboardScreen(
    coreVersion: String?,
    mode: String,
    proxyMethod: String,
    isBusy: Boolean,
    traffic: TrafficSample,
    connections: ConnectionsSnapshot,
    bypassTotalCount: Int,
    bypassUserCount: Int,
    activeNode: String,
    siteLatencies: Map<String, Int?>,
    onProbeSites: () -> Unit,
    onToggleStartStop: () -> Unit,
    onReload: () -> Unit,
    onModeChange: (String) -> Unit
) {
    val running = coreVersion != null
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text("FlSurfing", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        }

        item {
            Card(
                shape = SleepyShapes.extraLarge,
                colors = CardDefaults.cardColors(
                    containerColor = if (running) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh
                )
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (running) Icons.Rounded.CheckCircle else Icons.Rounded.PauseCircle,
                            contentDescription = null,
                            modifier = Modifier.size(32.dp),
                            tint = if (running) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column {
                            Text(
                                text = if (running) "代理运行中" else "代理已停止",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (running) "Mihomo $coreVersion • $proxyMethod" else "Surfing 后端未启动",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Text("当前出口：$activeNode", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = onToggleStartStop,
                            enabled = !isBusy,
                            shape = SleepyTheme.Buttons.shape,
                            modifier = Modifier.weight(1f).height(SleepyTheme.Buttons.regularHeight)
                        ) {
                            Icon(if (running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (running) "停止" else "启动")
                        }
                        FilledTonalButton(
                            onClick = onReload,
                            enabled = !isBusy && running,
                            shape = SleepyTheme.Buttons.shape,
                            modifier = Modifier.height(SleepyTheme.Buttons.regularHeight)
                        ) {
                            Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("重载")
                        }
                    }
                }
            }
        }

        item {
            Card(shape = SleepyShapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("出站模式", style = MaterialTheme.typography.titleMedium)
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        val modes = listOf("rule" to "规则", "global" to "全局", "direct" to "直连")
                        modes.forEachIndexed { idx, (key, label) ->
                            SegmentedButton(
                                selected = mode == key,
                                onClick = { onModeChange(key) },
                                shape = SegmentedButtonDefaults.itemShape(idx, modes.size),
                                enabled = running
                            ) { Text(label) }
                        }
                    }
                }
            }
        }

        item {
            Card(shape = SleepyShapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("出口连通性测速", style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = onProbeSites, enabled = running) { Text("测速") }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        siteLatencies.entries.forEach { (site, ms) ->
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = SleepyShapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(site, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = when {
                                            ms == null -> "—"
                                            ms <= 0 -> "超时"
                                            else -> "${ms}ms"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = when {
                                            ms == null -> MaterialTheme.colorScheme.onSurfaceVariant
                                            ms <= 0 -> MaterialTheme.colorScheme.error
                                            else -> Color(0xFF2E7D32)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(shape = SleepyShapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("实时流量与统计", style = MaterialTheme.typography.titleMedium)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        StatTile("上传速率", "${formatBytes(traffic.upBytesPerSec)}/s", "总计 ${formatBytes(connections.uploadTotal)}", Modifier.weight(1f))
                        StatTile("下载速率", "${formatBytes(traffic.downBytesPerSec)}/s", "总计 ${formatBytes(connections.downloadTotal)}", Modifier.weight(1f))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        StatTile("活跃连接", "${connections.connections.size}", "127.0.0.1:9090", Modifier.weight(1f))
                        StatTile("绕过名单", "$bypassTotalCount 条", "用户 $bypassUserCount + 系统/分身", Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, sub: String, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = SleepyShapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ProxiesScreen(
    groups: List<ProxyGroup>,
    nodeMap: Map<String, ProxyNode>,
    selectedGroupName: String,
    onSelectGroup: (String) -> Unit,
    onSelectNode: (String, String) -> Unit,
    onTestGroup: (String) -> Unit,
    onTestSingle: (String) -> Unit
) {
    val activeGroup = groups.firstOrNull { it.name == selectedGroupName } ?: groups.firstOrNull()

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("代理节点", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            if (activeGroup != null) {
                FilledTonalButton(onClick = { onTestGroup(activeGroup.name) }, shape = SleepyTheme.Buttons.shape) {
                    Icon(Icons.Rounded.Speed, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("一键测速")
                }
            }
        }

        if (groups.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Surfing 核心未运行", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return
        }

        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(groups, key = { it.name }) { g ->
                FilterChip(selected = g.name == activeGroup?.name, onClick = { onSelectGroup(g.name) }, label = { Text(g.name) })
            }
        }

        Spacer(Modifier.height(8.dp))

        if (activeGroup != null) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(activeGroup.all, key = { "${activeGroup.name}:$it" }) { nodeName ->
                    val node = nodeMap[nodeName]
                    val isSelected = activeGroup.now == nodeName
                    val delay = node?.delayMs
                    Card(
                        shape = SleepyShapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
                        ),
                        border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                        modifier = Modifier.fillMaxWidth().clickable { onSelectNode(activeGroup.name, nodeName) }
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(nodeName, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(node?.type ?: "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = when {
                                        delay == null -> "测速"
                                        delay <= 0 -> "超时"
                                        else -> "${delay}ms"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = when {
                                        delay == null -> MaterialTheme.colorScheme.onSurfaceVariant
                                        delay <= 0 -> MaterialTheme.colorScheme.error
                                        delay < 180 -> Color(0xFF2E7D32)
                                        else -> Color(0xFFED6C02)
                                    },
                                    modifier = Modifier.clickable { onTestSingle(nodeName) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AppFilterScreen(
    apps: List<AppFilterEntry>,
    selectedUserPkgs: Set<String>,
    proxyMode: String,
    totalSavedWithSystem: Int,
    isBusy: Boolean,
    onProxyModeChange: (String) -> Unit,
    onToggleUserPkg: (String) -> Unit,
    onSelectAllDomestic: () -> Unit,
    onSave: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var showSystem by remember { mutableStateOf(false) }

    val filtered = remember(apps, query, showSystem, selectedUserPkgs) {
        apps.filter { app ->
            (showSystem || !app.isSystem) &&
                (query.isBlank() || app.label.contains(query, ignoreCase = true) || app.packageName.contains(query, ignoreCase = true))
        }.sortedWith(
            compareBy<AppFilterEntry> {
                val checked = if (it.isSystem) it.isBypassed else (it.packageName in selectedUserPkgs)
                !checked
            }.thenBy { it.label.lowercase() }
        )
    }

    Scaffold(
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { if (!isBusy) onSave() },
                icon = { Icon(Icons.Rounded.Save, null) },
                text = { Text("保存 (${selectedUserPkgs.size})") }
            )
        }
    ) { pad ->
        Column(modifier = Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(12.dp))
            Text("应用过滤 (${if (proxyMode == "blacklist") "黑名单绕过" else "白名单仅代理"})", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(
                text = "已选用户 ${selectedUserPkgs.size} 个 • 防火墙总规则 $totalSavedWithSystem 条（自动保留系统/分身）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))

            TextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("搜索应用名或包名") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                singleLine = true,
                shape = SleepyTheme.fieldShape,
                colors = SleepyTheme.fieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(selected = !showSystem, onClick = { showSystem = false }, label = { Text("用户应用") }) }
                item { FilterChip(selected = showSystem, onClick = { showSystem = true }, label = { Text("包含系统") }) }
                item {
                    FilterChip(
                        selected = proxyMode == "blacklist",
                        onClick = { onProxyModeChange(if (proxyMode == "blacklist") "whitelist" else "blacklist") },
                        label = { Text(if (proxyMode == "blacklist") "模式: 黑名单" else "模式: 白名单") }
                    )
                }
                item { AssistChip(onClick = onSelectAllDomestic, label = { Text("一键勾选国内") }) }
            }
            Spacer(Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filtered, key = { it.packageName }) { app ->
                    val checked = if (app.isSystem) app.isBypassed else (app.packageName in selectedUserPkgs)
                    Surface(
                        shape = SleepyShapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth().clickable(enabled = !app.isSystem) { onToggleUserPkg(app.packageName) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = if (app.isSystem) "${app.packageName} • 系统保留" else app.packageName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Switch(
                                checked = checked,
                                onCheckedChange = if (!app.isSystem) { _ -> onToggleUserPkg(app.packageName) } else null,
                                enabled = !app.isSystem
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun InspectScreen(
    snapshot: ConnectionsSnapshot,
    rules: List<RuleItem>,
    logs: List<String>,
    onCloseOne: (String) -> Unit,
    onCloseAll: () -> Unit,
    onRefreshAll: () -> Unit
) {
    var subTab by remember { mutableStateOf(0) }
    var search by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("监控与诊断", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = onRefreshAll) { Icon(Icons.Rounded.Refresh, "刷新") }
                if (subTab == 0) {
                    FilledTonalButton(onClick = onCloseAll, shape = SleepyTheme.Buttons.shape) { Text("全断") }
                }
            }
        }

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            val labels = listOf("连接 (${snapshot.connections.size})", "规则 (${rules.size})", "日志")
            labels.forEachIndexed { idx, label ->
                SegmentedButton(
                    selected = subTab == idx,
                    onClick = { subTab = idx },
                    shape = SegmentedButtonDefaults.itemShape(idx, labels.size)
                ) { Text(label, maxLines = 1) }
            }
        }
        Spacer(Modifier.height(8.dp))

        TextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("过滤关键词…") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            singleLine = true,
            shape = SleepyTheme.fieldShape,
            colors = SleepyTheme.fieldColors(),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))

        when (subTab) {
            0 -> {
                val list = snapshot.connections.filter {
                    search.isBlank() || it.host.contains(search, true) || it.rule.contains(search, true) || it.chains.contains(search, true)
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                    items(list, key = { it.id }) { item ->
                        Surface(shape = SleepyShapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(item.host, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${item.network} • ${item.rule} • ${item.chains}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("↑ ${formatBytes(item.uploadBytes)}  ↓ ${formatBytes(item.downloadBytes)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(onClick = { onCloseOne(item.id) }) {
                                    Icon(Icons.Rounded.Close, "断开", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
            1 -> {
                val list = rules.filter {
                    search.isBlank() || it.payload.contains(search, true) || it.proxy.contains(search, true) || it.type.contains(search, true)
                }.take(300)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                    items(list) { r ->
                        Surface(shape = SleepyShapes.small, color = MaterialTheme.colorScheme.surfaceContainer) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${r.type}: ${r.payload}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.width(8.dp))
                                Text(r.proxy, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
            else -> {
                val list = logs.filter { search.isBlank() || it.contains(search, true) }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                    items(list) { line ->
                        Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun ConfigNetworkScreen(
    boxState: BoxConfigState,
    overrideState: ConfigOverrideState,
    initialSubUrl: String,
    isBusy: Boolean,
    onUpdateSub: (String) -> Unit,
    onSaveOverrides: (String, Int) -> Unit,
    onSaveNetwork: (String, Boolean, Boolean, Boolean, String, String, String) -> Unit
) {
    var subUrl by remember(initialSubUrl) { mutableStateOf(initialSubUrl) }
    var enhancedMode by remember(overrideState) { mutableStateOf(overrideState.enhancedMode) }
    var intervalSec by remember(overrideState) { mutableStateOf(overrideState.intervalSec) }

    var proxyMethod by remember(boxState) { mutableStateOf(boxState.proxyMethod) }
    var enableCell by remember(boxState) { mutableStateOf(boxState.enableCellular) }
    var enableWifi by remember(boxState) { mutableStateOf(boxState.enableWifi) }
    var enableSsid by remember(boxState) { mutableStateOf(boxState.enableSsidFilter) }
    var wifiListMode by remember(boxState) { mutableStateOf(boxState.wifiListMode) }
    var blSsids by remember(boxState) { mutableStateOf(boxState.blacklistSsids) }
    var wlSsids by remember(boxState) { mutableStateOf(boxState.whitelistSsids) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text("配置与网络", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        }

        // Subscription
        item {
            Card(shape = SleepyShapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("订阅更新", style = MaterialTheme.typography.titleMedium)
                    TextField(
                        value = subUrl,
                        onValueChange = { subUrl = it },
                        placeholder = { Text("输入订阅链接 (https://...)") },
                        singleLine = true,
                        shape = SleepyTheme.fieldShape,
                        colors = SleepyTheme.fieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { onUpdateSub(subUrl) },
                        enabled = !isBusy && subUrl.isNotBlank(),
                        shape = SleepyTheme.Buttons.shape,
                        modifier = Modifier.fillMaxWidth().height(SleepyTheme.Buttons.regularHeight)
                    ) {
                        Text("拉取订阅并热重载")
                    }
                }
            }
        }

        // Core Overrides
        item {
            Card(shape = SleepyShapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("核心覆写（FlClash 参数）", style = MaterialTheme.typography.titleMedium)
                    Text("DNS 模式", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        listOf("fake-ip", "redir-host").forEachIndexed { idx, m ->
                            SegmentedButton(
                                selected = enhancedMode == m,
                                onClick = { enhancedMode = m },
                                shape = SegmentedButtonDefaults.itemShape(idx, 2)
                            ) { Text(m) }
                        }
                    }
                    Text("自动测速间隔", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        listOf(60, 180, 300).forEachIndexed { idx, sec ->
                            SegmentedButton(
                                selected = intervalSec == sec,
                                onClick = { intervalSec = sec },
                                shape = SegmentedButtonDefaults.itemShape(idx, 3)
                            ) { Text("${sec}s") }
                        }
                    }
                    FilledTonalButton(
                        onClick = { onSaveOverrides(enhancedMode, intervalSec) },
                        enabled = !isBusy,
                        shape = SleepyTheme.Buttons.shape,
                        modifier = Modifier.fillMaxWidth().height(SleepyTheme.Buttons.regularHeight)
                    ) { Text("应用覆写并重载") }
                }
            }
        }

        // Network & SurfingTile Parity
        item {
            Card(shape = SleepyShapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("网络模式与过滤", style = MaterialTheme.typography.titleMedium)
                    Text("入站代理方式", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        val methods = listOf("TPROXY", "TUN", "MIXED", "REDIRECT")
                        methods.forEachIndexed { idx, m ->
                            SegmentedButton(
                                selected = proxyMethod == m,
                                onClick = { proxyMethod = m },
                                shape = SegmentedButtonDefaults.itemShape(idx, methods.size)
                            ) { Text(m, maxLines = 1) }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("蜂窝网络代理")
                        Switch(checked = enableCell, onCheckedChange = { enableCell = it })
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Wi-Fi 网络代理")
                        Switch(checked = enableWifi, onCheckedChange = { enableWifi = it })
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Wi-Fi SSID 过滤")
                        Switch(checked = enableSsid, onCheckedChange = { enableSsid = it })
                    }
                    if (enableSsid) {
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            listOf("blacklist" to "SSID 黑名单", "whitelist" to "SSID 白名单").forEachIndexed { idx, (k, l) ->
                                SegmentedButton(
                                    selected = wifiListMode == k,
                                    onClick = { wifiListMode = k },
                                    shape = SegmentedButtonDefaults.itemShape(idx, 2)
                                ) { Text(l) }
                            }
                        }
                        TextField(
                            value = if (wifiListMode == "blacklist") blSsids else wlSsids,
                            onValueChange = { if (wifiListMode == "blacklist") blSsids = it else wlSsids = it },
                            label = { Text(if (wifiListMode == "blacklist") "黑名单 SSID（逗号分隔）" else "白名单 SSID（逗号分隔）") },
                            shape = SleepyTheme.fieldShape,
                            colors = SleepyTheme.fieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Button(
                        onClick = { onSaveNetwork(proxyMethod, enableCell, enableWifi, enableSsid, wifiListMode, blSsids, wlSsids) },
                        enabled = !isBusy,
                        shape = SleepyTheme.Buttons.shape,
                        modifier = Modifier.fillMaxWidth().height(SleepyTheme.Buttons.regularHeight)
                    ) { Text("保存网络设置并重启服务") }
                }
            }
        }
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "${bytes}B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format("%.1fKB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format("%.1fMB", mb)
    return String.format("%.2fGB", mb / 1024.0)
}

fun isLikelyDomesticApp(pkg: String): Boolean {
    val exact = setOf(
        "com.taobao.taobao", "com.tencent.mobileqq", "com.tencent.mm",
        "com.eg.android.AlipayGphone", "com.autonavi.minimap", "com.baidu.netdisk",
        "com.bilibili.app.in", "com.bytedance.android.doubaoime", "com.chinamworld.bocmbci",
        "com.coolapk.market", "com.deepseek.chat", "ai.qwenlm.chat.android",
        "com.greenpoint.android.mc10086.activity", "com.huawei.health", "com.hupu.shihuo",
        "com.intsig.camscanner", "com.lantu.MobileCampus.hrbeu", "com.MobileTicket",
        "com.rytong.ceair", "com.sdu.didi.psnger", "com.ss.android.lark",
        "com.ss.android.ugc.aweme", "com.taobao.idlefish", "com.tencent.wemeet.app",
        "com.topsec.topsap", "com.umetrip.android.msky.app", "com.unionpay.tsmservice",
        "com.xuetangx.ykt", "com.xunmeng.pinduoduo", "ctrip.android.view",
        "cn.com.bmac.nfc", "cn.cyberIdentity.certification", "cn.gov.tax.its",
        "bin.mt.plus", "com.able.wisdomtree", "com.clover.daysmatter",
        "com.coderstory.toolkit", "com.owo233.tcqt", "com.rosan.installer.x.revived",
        "org.lsposed.manager", "ru.zdevs.zarchiver", "me.neko.fckvip",
        "com.wengui.hook", "popup.toast", "com.oneplus.note",
        "com.oneplus.soundrecorder", "com.oneplus.deskclock", "com.finshell.wallet",
        "com.oplus.account", "com.oplus.consumerIRApp", "com.oplus.riderMode",
        "com.coloros.translate", "com.color.otaassistant", "andes.oplus.documentsreader",
        "com.github.tianma8023.xposed.smscode", "net.oneplus.widget"
    )
    return pkg in exact
}
