package com.lingion.flsurfing

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lingion.flsurfing.data.*
import com.lingion.flsurfing.ui.component.*
import com.lingion.flsurfing.ui.theme.FlSurfingTheme
import com.lingion.flsurfing.ui.theme.SleepyShapes
import com.lingion.flsurfing.ui.theme.SleepyTheme
import com.lingion.flsurfing.ui.theme.noRippleClickable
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
    val pillBarState = remember { PillBarState() }

    var currentTab by remember { mutableStateOf(MainTab.Dashboard) }
    var coreVersion by remember { mutableStateOf<String?>(null) }
    var mode by remember { mutableStateOf("rule") }
    var isBusy by remember { mutableStateOf(false) }

    var groups by remember { mutableStateOf<List<ProxyGroup>>(emptyList()) }
    var nodeMap by remember { mutableStateOf<Map<String, ProxyNode>>(emptyMap()) }
    var selectedGroupName by remember { mutableStateOf("节点选择") }

    var traffic by remember { mutableStateOf(TrafficSample()) }
    var trafficHistory by remember { mutableStateOf<List<TrafficSample>>(List(28) { TrafficSample() }) }
    var connections by remember { mutableStateOf(ConnectionsSnapshot()) }
    var rules by remember { mutableStateOf<List<RuleItem>>(emptyList()) }
    var logs by remember { mutableStateOf<List<String>>(emptyList()) }

    var boxConfigState by remember { mutableStateOf(BoxConfigState()) }
    var allApps by remember { mutableStateOf<List<AppFilterEntry>>(emptyList()) }
    var selectedUserPkgs by remember { mutableStateOf<Set<String>>(emptySet()) }

    var overrideState by remember { mutableStateOf(ConfigOverrideState()) }
    var subUrl by remember { mutableStateOf("") }
    var siteLatencies by remember {
        mutableStateOf<Map<String, Int?>>(
            mapOf("Google" to null, "Cloudflare" to null, "GitHub" to null, "Instagram" to null)
        )
    }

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

    fun selectTab(tab: MainTab) {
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
    }

    LaunchedEffect(Unit) {
        refreshCore()
        refreshApps()
        refreshConfigScreen()
        launch {
            SurfingBackend.streamTraffic().collect { sample ->
                traffic = sample
                trafficHistory = (trafficHistory + sample).takeLast(28)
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

    val dockExtraBottom = NavDockSpec.capsuleHeight + NavDockSpec.bottomFloat + 20.dp
    val navItems = remember { MainTab.entries.map { PillNavItemSpec(it.icon, it.label) } }

    CompositionLocalProvider(LocalNavExtraBottomPadding provides dockExtraBottom) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars)
            ) {
                FlClashTopBar(
                    coreVersion = coreVersion,
                    proxyMethod = boxConfigState.proxyMethod,
                    isBusy = isBusy,
                    onToggleStartStop = {
                        scope.launch {
                            isBusy = true
                            val wasRunning = coreVersion != null
                            val (ok, msg) = if (wasRunning) SurfingBackend.stopService() else SurfingBackend.startService()
                            delay(if (wasRunning) 400 else 1500)
                            refreshCore()
                            isBusy = false
                            snackbarHostState.showSnackbar(
                                if (ok) (if (wasRunning) "已停止代理服务" else "已启动代理服务") else msg
                            )
                        }
                    }
                )

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (currentTab) {
                        MainTab.Dashboard -> DashboardScreen(
                            coreVersion = coreVersion,
                            mode = mode,
                            proxyMethod = boxConfigState.proxyMethod,
                            isBusy = isBusy,
                            traffic = traffic,
                            trafficHistory = trafficHistory,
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
                                    val wasRunning = coreVersion != null
                                    val (ok, msg) = if (wasRunning) SurfingBackend.stopService() else SurfingBackend.startService()
                                    delay(if (wasRunning) 400 else 1500)
                                    refreshCore()
                                    isBusy = false
                                    snackbarHostState.showSnackbar(
                                        if (ok) (if (wasRunning) "已停止代理服务" else "已启动代理服务") else msg
                                    )
                                }
                            },
                            onReload = {
                                scope.launch {
                                    isBusy = true
                                    val ok = SurfingBackend.reloadCore()
                                    refreshCore()
                                    isBusy = false
                                    snackbarHostState.showSnackbar(if (ok) "配置已热重载" else "热重载失败")
                                }
                            },
                            onModeChange = { newMode ->
                                scope.launch {
                                    if (SurfingBackend.setMode(newMode)) {
                                        mode = newMode
                                    }
                                }
                            },
                            onNavigateTab = ::selectTab
                        )

                        MainTab.Proxies -> ProxiesScreen(
                            groups = groups,
                            nodeMap = nodeMap,
                            selectedGroupName = selectedGroupName,
                            onSelectGroup = { selectedGroupName = it },
                            onSelectNode = { grp, node ->
                                scope.launch {
                                    if (SurfingBackend.selectProxy(grp, node)) {
                                        refreshCore()
                                    }
                                }
                            },
                            onTestGroup = { grp ->
                                scope.launch {
                                    snackbarHostState.showSnackbar("正在并发测速 $grp …")
                                    val delays = SurfingBackend.testGroupDelay(grp)
                                    refreshCore()
                                    snackbarHostState.showSnackbar("测速完成：${delays.size} 个可用节点")
                                }
                            },
                            onTestSingle = { node ->
                                scope.launch {
                                    val d = SurfingBackend.testProxyDelay(node)
                                    refreshCore()
                                    snackbarHostState.showSnackbar(
                                        if (d != null) "$node: ${d}ms" else "$node: 超时"
                                    )
                                }
                            }
                        )

                        MainTab.AppFilter -> AppFilterScreen(
                            apps = allApps,
                            selectedUserPkgs = selectedUserPkgs,
                            dualEntries = boxConfigState.bypassedSystemOrDualEntries,
                            proxyMode = boxConfigState.proxyMode,
                            bypassTotal = boxConfigState.bypassCountTotal,
                            isBusy = isBusy,
                            onTogglePkg = { pkg ->
                                selectedUserPkgs = if (pkg in selectedUserPkgs) {
                                    selectedUserPkgs - pkg
                                } else {
                                    selectedUserPkgs + pkg
                                }
                            },
                            onSelectDomesticPreset = {
                                val domestic = allApps.filter { !it.isSystem && isLikelyDomesticApp(it.packageName) }
                                    .map { it.packageName }
                                    .toSet()
                                selectedUserPkgs = selectedUserPkgs + domestic
                                scope.launch { snackbarHostState.showSnackbar("已勾选 ${domestic.size} 个常见国内应用") }
                            },
                            onSave = { newMode ->
                                scope.launch {
                                    isBusy = true
                                    val (ok, total) = SurfingBackend.saveAppFilter(
                                        selectedUserPkgs,
                                        boxConfigState.bypassedSystemOrDualEntries,
                                        newMode
                                    )
                                    refreshApps()
                                    isBusy = false
                                    snackbarHostState.showSnackbar(if (ok) "已保存 $total 条绕过规则并刷新 iptables" else "保存失败")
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
                                    connections = SurfingBackend.fetchConnections()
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
                                    val (_, msg) = SurfingBackend.updateSubscription(url)
                                    refreshCore()
                                    refreshConfigScreen()
                                    isBusy = false
                                    snackbarHostState.showSnackbar(msg)
                                }
                            },
                            onSaveOverrides = { enhMode, interval ->
                                scope.launch {
                                    isBusy = true
                                    val (_, msg) = SurfingBackend.applyConfigOverrides(enhMode, interval)
                                    refreshCore()
                                    refreshConfigScreen()
                                    isBusy = false
                                    snackbarHostState.showSnackbar(msg)
                                }
                            },
                            onSaveNetwork = { pm, cell, wifi, ssidFilter, wifiMode, bl, wl ->
                                scope.launch {
                                    isBusy = true
                                    val ok = SurfingBackend.saveNetworkSettings(
                                        pm, cell, wifi, ssidFilter, wifiMode, bl, wl
                                    )
                                    delay(1000)
                                    refreshCore()
                                    refreshApps()
                                    isBusy = false
                                    snackbarHostState.showSnackbar(if (ok) "网络设置已保存并重启服务" else "网络设置保存失败")
                                }
                            }
                        )
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = dockExtraBottom)
                    .padding(horizontal = 16.dp)
            )

            // Sleepy 原版悬浮液态玻璃胶囊底栏
            PillNavigationBar(
                items = navItems,
                selectedIndex = currentTab.ordinal,
                onSelect = { idx -> selectTab(MainTab.entries[idx]) },
                dock = true,
                state = pillBarState,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}

@Composable
private fun FlClashTopBar(
    coreVersion: String?,
    proxyMethod: String,
    isBusy: Boolean,
    onToggleStartStop: () -> Unit
) {
    val running = coreVersion != null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = SleepyShapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.size(38.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_launcher_foreground),
                    contentDescription = "FlSurfing",
                    modifier = Modifier.fillMaxSize().padding(2.dp)
                )
            }
            Column {
                Text(
                    "FlSurfing",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .background(
                                if (running) Color(0xFF2E7D32) else MaterialTheme.colorScheme.outline,
                                CircleShape
                            )
                    )
                    Text(
                        text = if (running) "Mihomo $coreVersion • $proxyMethod" else "核心未运行",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        FilledTonalButton(
            onClick = onToggleStartStop,
            enabled = !isBusy,
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
            modifier = Modifier.height(36.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = if (running) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHigh
            )
        ) {
            Icon(
                imageVector = if (running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = if (running) "停止" else "启动",
                style = MaterialTheme.typography.labelLarge
            )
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
    trafficHistory: List<TrafficSample>,
    connections: ConnectionsSnapshot,
    bypassTotalCount: Int,
    bypassUserCount: Int,
    activeNode: String,
    siteLatencies: Map<String, Int?>,
    onProbeSites: () -> Unit,
    onToggleStartStop: () -> Unit,
    onReload: () -> Unit,
    onModeChange: (String) -> Unit,
    onNavigateTab: (MainTab) -> Unit
) {
    val running = coreVersion != null
    val extraBottom = LocalNavExtraBottomPadding.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = extraBottom),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // FlClash Hero Status Card
        item {
            Card(
                shape = SleepyShapes.extraLarge,
                colors = CardDefaults.cardColors(
                    containerColor = if (running) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh
                )
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (running) "代理运行中" else "代理已停止",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "当前出口：$activeNode",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.noRippleClickable { onNavigateTab(MainTab.Proxies) }
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                            modifier = Modifier.size(44.dp).noRippleClickable { onNavigateTab(MainTab.Proxies) }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Public, contentDescription = "节点", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onToggleStartStop,
                            enabled = !isBusy,
                            shape = SleepyTheme.Buttons.shape,
                            modifier = Modifier.weight(1f).height(SleepyTheme.Buttons.regularHeight)
                        ) {
                            Icon(if (running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (running) "停止服务" else "启动服务")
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

        // 出站模式 — 使用 Sleepy 原版 SettingsFlatCard + SegmentedSwitcher
        item {
            val modeOptions = listOf("规则", "全局", "直连")
            val modeKeys = listOf("rule", "global", "direct")
            val selectedIdx = modeKeys.indexOf(mode).coerceAtLeast(0)
            SettingsFlatCard(
                title = "出站模式",
                subtitle = if (running) "切换后立即生效 ($proxyMethod)" else "启动服务后可切换",
                options = modeOptions,
                selectedKey = selectedIdx,
                onSelect = { idx -> if (running) onModeChange(modeKeys[idx]) }
            )
        }

        // FlClash 风格网络速度折线图 + 流量统计卡
        item {
            Card(
                shape = SleepyShapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("网络速度", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "↑ ${formatBytes(traffic.upBytesPerSec)}/s  •  ↓ ${formatBytes(traffic.downBytesPerSec)}/s",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    TrafficSparkline(
                        samples = trafficHistory,
                        upColor = MaterialTheme.colorScheme.tertiary,
                        downColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp)
                            .clip(SleepyShapes.medium)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 6.dp, vertical = 8.dp)
                    )

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatTile("上传总计", formatBytes(connections.uploadTotal), "实时 ${formatBytes(traffic.upBytesPerSec)}/s", Modifier.weight(1f))
                        StatTile("下载总计", formatBytes(connections.downloadTotal), "实时 ${formatBytes(traffic.downBytesPerSec)}/s", Modifier.weight(1f))
                    }
                }
            }
        }

        // 活跃连接 & 绕过名单 Bento 双卡
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Card(
                    shape = SleepyShapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.weight(1f).noRippleClickable { onNavigateTab(MainTab.Inspect) }
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("活跃连接", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${connections.connections.size}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                        Text("127.0.0.1:9090", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Card(
                    shape = SleepyShapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.weight(1f).noRippleClickable { onNavigateTab(MainTab.AppFilter) }
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("绕过名单", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("$bypassTotalCount 条", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                        Text("用户 $bypassUserCount + 系统/分身", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // 出口连通性测速卡
        item {
            Card(shape = SleepyShapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("出口连通性测速", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        FilledTonalButton(
                            onClick = onProbeSites,
                            enabled = running,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier.height(32.dp)
                        ) { Text("一键测速", style = MaterialTheme.typography.labelMedium) }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        siteLatencies.entries.forEach { (site, ms) ->
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = SleepyShapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(site, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = when {
                                            ms == null -> "—"
                                            ms <= 0 -> "超时"
                                            else -> "${ms}ms"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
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
    }
}

@Composable
private fun TrafficSparkline(
    samples: List<TrafficSample>,
    upColor: Color,
    downColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (samples.size < 2) return@Canvas
        val maxVal = samples.maxOf { maxOf(it.upBytesPerSec, it.downBytesPerSec) }.coerceAtLeast(1024L).toFloat()
        val w = size.width
        val h = size.height
        val step = w / (samples.size - 1).coerceAtLeast(1)

        fun buildPath(selector: (TrafficSample) -> Long): Path {
            val path = Path()
            samples.forEachIndexed { i, s ->
                val x = i * step
                val ratio = (selector(s).toFloat() / maxVal).coerceIn(0f, 1f)
                val y = h - ratio * (h * 0.88f) - h * 0.06f
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            return path
        }

        val downPath = buildPath { it.downBytesPerSec }
        val fillPath = Path().apply {
            addPath(downPath)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(listOf(downColor.copy(alpha = 0.24f), Color.Transparent))
        )
        drawPath(path = downPath, color = downColor, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
        drawPath(path = buildPath { it.upBytesPerSec }, color = upColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
private fun StatTile(label: String, value: String, sub: String, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = SleepyShapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

enum class ProxySortMode(val label: String) { Default("默认"), Delay("延迟"), Name("名称") }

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
    var sortMode by remember { mutableStateOf(ProxySortMode.Default) }
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val extraBottom = LocalNavExtraBottomPadding.current

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SegmentedSwitcher(
                options = ProxySortMode.entries.map { it to it.label },
                selected = sortMode,
                onSelect = { sortMode = it },
                modifier = Modifier.width(196.dp).height(38.dp)
            )
            if (activeGroup != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        val idx = activeGroup.all.indexOf(activeGroup.now)
                        if (idx >= 0) scope.launch { gridState.animateScrollToItem(idx) }
                    }) {
                        Icon(Icons.Rounded.MyLocation, contentDescription = "定位当前节点")
                    }
                    FilledTonalButton(
                        onClick = { onTestGroup(activeGroup.name) },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.height(38.dp)
                    ) {
                        Icon(Icons.Rounded.Speed, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("测速")
                    }
                }
            }
        }

        if (groups.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Surfing 核心未运行", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(groups, key = { it.name }) { g ->
                val selected = g.name == activeGroup?.name
                Surface(
                    shape = CircleShape,
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.noRippleClickable { onSelectGroup(g.name) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            g.name,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (g.now.isNotBlank()) {
                            Text(
                                g.now,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 84.dp)
                            )
                        }
                    }
                }
            }
        }

        if (activeGroup != null) {
            val sortedNodes = remember(activeGroup, nodeMap, sortMode) {
                when (sortMode) {
                    ProxySortMode.Default -> activeGroup.all
                    ProxySortMode.Name -> activeGroup.all.sorted()
                    ProxySortMode.Delay -> activeGroup.all.sortedBy { name ->
                        val d = nodeMap[name]?.delayMs
                        when {
                            d == null -> Int.MAX_VALUE - 1
                            d <= 0 -> Int.MAX_VALUE
                            else -> d
                        }
                    }
                }
            }

            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = extraBottom),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(sortedNodes, key = { "${activeGroup.name}:$it" }) { nodeName ->
                    val node = nodeMap[nodeName]
                    val isSelected = activeGroup.now == nodeName
                    val delay = node?.delayMs
                    Card(
                        shape = SleepyShapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainer
                        ),
                        border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .noRippleClickable { onSelectNode(activeGroup.name, nodeName) }
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                nodeName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 2,
                                minLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    node?.type ?: "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = when {
                                        delay == null -> "测速"
                                        delay <= 0 -> "超时"
                                        else -> "${delay}ms"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = when {
                                        delay == null -> MaterialTheme.colorScheme.onSurfaceVariant
                                        delay <= 0 -> MaterialTheme.colorScheme.error
                                        delay < 180 -> Color(0xFF2E7D32)
                                        else -> Color(0xFFED6C02)
                                    },
                                    modifier = Modifier.noRippleClickable { onTestSingle(nodeName) }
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
    dualEntries: List<String>,
    proxyMode: String,
    bypassTotal: Int,
    isBusy: Boolean,
    onTogglePkg: (String) -> Unit,
    onSelectDomesticPreset: () -> Unit,
    onSave: (String) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var showSystem by remember { mutableStateOf(false) }
    var mode by remember(proxyMode) { mutableStateOf(proxyMode) }
    val extraBottom = LocalNavExtraBottomPadding.current

    val filtered = remember(apps, search, showSystem, selectedUserPkgs) {
        apps.filter { entry ->
            (showSystem || !entry.isSystem) &&
                (search.isBlank() || entry.label.contains(search, true) || entry.packageName.contains(search, true))
        }.sortedWith(
            compareByDescending<AppFilterEntry> { it.packageName in selectedUserPkgs }
                .thenBy { it.label.lowercase() }
        )
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("应用分流", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "已选 ${selectedUserPkgs.size} • 总规则 $bypassTotal (自动保留系统/分身)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FilledTonalButton(
                onClick = { onSave(mode) },
                enabled = !isBusy,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                modifier = Modifier.height(38.dp)
            ) {
                Icon(Icons.Rounded.Check, null, Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("保存生效")
            }
        }

        TextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("搜索应用名或包名") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            singleLine = true,
            shape = SleepyTheme.fieldShape,
            colors = SleepyTheme.fieldColors(),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SegmentedSwitcher(
                options = listOf("blacklist" to "黑名单绕过", "whitelist" to "白名单代理"),
                selected = mode,
                onSelect = { mode = it },
                modifier = Modifier.weight(1f).height(38.dp)
            )
            FilterChip(
                selected = showSystem,
                onClick = { showSystem = !showSystem },
                label = { Text("系统", maxLines = 1) }
            )
            FilledTonalButton(
                onClick = onSelectDomesticPreset,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                modifier = Modifier.height(38.dp)
            ) { Text("国内预设", style = MaterialTheme.typography.labelMedium) }
        }
        Spacer(Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = extraBottom),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filtered, key = { it.packageName }) { entry ->
                val checked = entry.packageName in selectedUserPkgs
                Surface(
                    shape = SleepyShapes.large,
                    color = if (checked) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth().noRippleClickable { onTogglePkg(entry.packageName) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(entry.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (dualEntries.any { it == "999:${entry.packageName}" }) {
                                    Surface(shape = SleepyShapes.extraSmall, color = MaterialTheme.colorScheme.tertiaryContainer) {
                                        Text(
                                            "999分身",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                            Text(entry.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Switch(checked = checked, onCheckedChange = { onTogglePkg(entry.packageName) })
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
    val extraBottom = LocalNavExtraBottomPadding.current

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SegmentedSwitcher(
                options = listOf(
                    0 to "连接 ${snapshot.connections.size}",
                    1 to "规则 ${rules.size}",
                    2 to "日志"
                ),
                selected = subTab,
                onSelect = { subTab = it },
                modifier = Modifier.weight(1f).height(40.dp)
            )
            IconButton(onClick = onRefreshAll) { Icon(Icons.Rounded.Refresh, "刷新") }
            if (subTab == 0) {
                FilledTonalButton(
                    onClick = onCloseAll,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.height(36.dp)
                ) { Text("全断", style = MaterialTheme.typography.labelMedium) }
            }
        }

        TextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("过滤域名、规则或日志…") },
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
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = extraBottom)) {
                    items(list, key = { it.id }) { item ->
                        Surface(shape = SleepyShapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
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
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = extraBottom)) {
                    items(list) { r ->
                        Surface(shape = SleepyShapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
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
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(bottom = extraBottom)) {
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
    var subExpanded by remember { mutableStateOf(true) }
    val extraBottom = LocalNavExtraBottomPadding.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = extraBottom),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { SectionHeader("配置订阅", "使用 clash -t 校验并热重载至 Surfing 核心") }
        item {
            SettingsCard("订阅管理", expanded = subExpanded, onToggle = { subExpanded = !subExpanded }) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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

        item { SectionHeader("FlClash 核心覆写", "保持 DNS 增强与自动测速参数一致") }
        item {
            val dnsOptions = listOf("fake-ip", "redir-host")
            SettingsFlatCard(
                title = "DNS 增强模式",
                subtitle = "推荐 fake-ip，响应更快",
                options = dnsOptions,
                selectedKey = dnsOptions.indexOf(enhancedMode).coerceAtLeast(0),
                onSelect = { enhancedMode = dnsOptions[it] }
            )
        }
        item {
            val intervals = listOf(60, 180, 300)
            SettingsFlatCard(
                title = "测速间隔",
                subtitle = "应用覆写后自动重载配置",
                options = intervals.map { "${it}s" },
                selectedKey = intervals.indexOf(intervalSec).coerceAtLeast(0),
                onSelect = { intervalSec = intervals[it] }
            ) {
                Spacer(Modifier.height(8.dp))
                FilledTonalButton(
                    onClick = { onSaveOverrides(enhancedMode, intervalSec) },
                    enabled = !isBusy,
                    shape = SleepyTheme.Buttons.shape,
                    modifier = Modifier.fillMaxWidth().height(SleepyTheme.Buttons.regularHeight)
                ) { Text("应用覆写并重载") }
            }
        }

        item { SectionHeader("Surfing Root 网络与分流", "对齐 SurfingTile 全部入站与网络过滤能力") }
        item {
            val methods = listOf("TPROXY", "TUN", "MIXED", "REDIRECT")
            SettingsFlatCard(
                title = "入站代理模式",
                subtitle = "当前：$proxyMethod",
                content = {
                    Spacer(Modifier.height(6.dp))
                    SegmentedSwitcher(
                        options = methods.map { it to it },
                        selected = proxyMethod,
                        onSelect = { proxyMethod = it },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxWidth().height(38.dp)
                    )
                }
            )
        }
        item {
            SettingsFlatCard(title = "网络开关与 Wi-Fi 过滤") {
                SettingToggleRow("蜂窝网络代理", enableCell, { enableCell = it })
                SettingToggleRow("Wi-Fi 网络代理", enableWifi, { enableWifi = it })
                SettingToggleRow("Wi-Fi SSID 过滤", enableSsid, { enableSsid = it })
                AnimatedVisibility(
                    visible = enableSsid,
                    enter = sleepyExpandTransition(),
                    exit = sleepyCollapseTransition()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                        SegmentedSwitcher(
                            options = listOf("blacklist" to "SSID 黑名单", "whitelist" to "SSID 白名单"),
                            selected = wifiListMode,
                            onSelect = { wifiListMode = it },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.fillMaxWidth().height(38.dp)
                        )
                        TextField(
                            value = if (wifiListMode == "blacklist") blSsids else wlSsids,
                            onValueChange = { if (wifiListMode == "blacklist") blSsids = it else wlSsids = it },
                            label = { Text(if (wifiListMode == "blacklist") "黑名单 SSID（逗号分隔）" else "白名单 SSID（逗号分隔）") },
                            shape = SleepyTheme.fieldShape,
                            colors = SleepyTheme.fieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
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

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "${bytes}B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format("%.1fKB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format("%.1fMB", mb)
    return String.format("%.2fGB", mb / 1024.0)
}

fun isLikelyDomesticApp(pkg: String): Boolean {
    val prefixes = listOf(
        "com.tencent.", "com.ss.android.", "com.alibaba.", "com.taobao.",
        "com.tmall.", "com.eg.android.AlipayGphone", "com.jingdong.", "com.jd.",
        "com.xunmeng.pinduoduo", "com.baidu.", "com.sina.", "com.netease.",
        "tv.danmaku.", "com.xingin.xhs", "com.zhihu.", "com.autonavi.",
        "com.sankuai.", "me.ele", "com.didiglobal.", "com.ctrip.",
        "com.smile.gifmaker", "com.kuaishou.", "com.dragon.read",
        "com.unionpay", "com.icbc", "com.chinamworld.", "com.cmbchina.",
        "com.ccb.", "cn.gov.", "com.mihoyo.", "com.hypergryph."
    )
    return prefixes.any { pkg.startsWith(it) }
}
