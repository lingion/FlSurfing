package com.lingion.flsurfing.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoxConfigTest {

    private val cfg = """
        #!/system/bin/sh
        proxy_mode="blacklist"
        proxy_method="TPROXY"
        enable_cellular_proxy="true"
        enable_wifi_proxy="false"
        enable_ssid_filter="false"
        use_wifi_list_mode="blacklist"
        blacklist_wifi_ssids="HomeWifi,Office"
        whitelist_wifi_ssids=""
        user_packages_list=("0:com.tencent.mm" "0:com.taobao.taobao" "999:com.tencent.mm" "0:com.android.vending")
    """.trimIndent()

    @Test
    fun `props parsed with quoted values`() {
        assertEquals("blacklist", parseBoxProp(cfg, "proxy_mode", "x"))
        assertEquals("TPROXY", parseBoxProp(cfg, "proxy_method", "x"))
        assertEquals("false", parseBoxProp(cfg, "enable_wifi_proxy", "true"))
        assertEquals("HomeWifi,Office", parseBoxProp(cfg, "blacklist_wifi_ssids", ""))
    }

    @Test
    fun `missing prop falls back to default`() {
        assertEquals("def", parseBoxProp(cfg, "not_there", "def"))
        assertEquals("", parseBoxProp("proxy_mode=\"\"", "missing", ""))
    }

    @Test
    fun `empty quoted value parsed as empty string`() {
        assertEquals("", parseBoxProp(cfg, "whitelist_wifi_ssids", "fallback"))
    }

    @Test
    fun `user packages list keeps all uid-prefixed entries`() {
        assertEquals(
            listOf("0:com.tencent.mm", "0:com.taobao.taobao", "999:com.tencent.mm", "0:com.android.vending"),
            parseUserPackagesList(cfg)
        )
    }

    @Test
    fun `empty list yields empty entries`() {
        assertTrue(parseUserPackagesList("user_packages_list=()").isEmpty())
    }

    @Test
    fun `missing list yields empty entries`() {
        assertTrue(parseUserPackagesList("proxy_mode=\"blacklist\"").isEmpty())
    }
}
