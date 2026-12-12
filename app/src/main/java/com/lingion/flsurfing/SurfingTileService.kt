package com.lingion.flsurfing

import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.lingion.flsurfing.data.SurfingBackend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SurfingTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onStartListening() {
        super.onStartListening()
        scope.launch { refreshTile() }
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            val running = SurfingBackend.fetchVersion() != null
            qsTile?.apply {
                icon = Icon.createWithResource(this@SurfingTileService, R.drawable.ic_tile)
                state = Tile.STATE_UNAVAILABLE
                // Tile.subtitle 是 API 29 才有的方法, minSdk 26 设备上调用会 NoSuchMethodError
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    subtitle = if (running) "正在停止…" else "正在启动…"
                }
                updateTile()
            }
            if (running) {
                SurfingBackend.stopService()
                delay(500)
            } else {
                SurfingBackend.startService()
                delay(1500)
            }
            refreshTile()
        }
    }

    private suspend fun refreshTile() {
        val ver = SurfingBackend.fetchVersion()
        qsTile?.apply {
            icon = Icon.createWithResource(this@SurfingTileService, R.drawable.ic_tile)
            state = if (ver != null) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = "FlSurfing"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = if (ver != null) "运行中" else "已停止"
            }
            updateTile()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
