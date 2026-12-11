package com.lingion.flsurfing.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClashApiTest {

    private val proxiesJson = """
        {
          "proxies": {
            "DIRECT": {"type": "Direct", "history": []},
            "漏网之鱼": {"type": "Selector", "now": "HK-01", "all": ["HK-01", "JP-02"], "history": []},
            "节点选择": {"type": "Selector", "now": "自动选择", "all": ["自动选择", "HK-01"], "history": []},
            "自动选择": {"type": "URLTest", "now": "HK-01", "all": ["HK-01", "JP-02"], "history": []},
            "GLOBAL": {"type": "Selector", "now": "DIRECT", "all": ["DIRECT"], "history": []},
            "HK-01": {"type": "Shadowsocks", "history": [{"time": "t1", "delay": 120}, {"time": "t2", "delay": 88}]},
            "JP-02": {"type": "Trojan", "history": [{"time": "t1", "delay": 0}]}
          }
        }
    """.trimIndent()

    @Test
    fun `groups sorted by priority list then name`() {
        val (groups, _) = parseProxies(proxiesJson)
        assertEquals(listOf("节点选择", "自动选择", "漏网之鱼"), groups.map { it.name })
    }

    @Test
    fun `GLOBAL and non-group types are excluded from groups`() {
        val (groups, _) = parseProxies(proxiesJson)
        assertTrue(groups.none { it.name == "GLOBAL" })
        assertTrue(groups.none { it.name == "HK-01" || it.name == "DIRECT" })
    }

    @Test
    fun `node delay comes from last history entry`() {
        val (_, nodes) = parseProxies(proxiesJson)
        assertEquals(88, nodes["HK-01"]?.delayMs)
        assertEquals(0, nodes["JP-02"]?.delayMs)
    }

    @Test
    fun `empty history yields null delay`() {
        val (_, nodes) = parseProxies(proxiesJson)
        assertNull(nodes["DIRECT"]?.delayMs)
    }

    @Test
    fun `group now and all preserved`() {
        val (groups, _) = parseProxies(proxiesJson)
        val sel = groups.first { it.name == "节点选择" }
        assertEquals("自动选择", sel.now)
        assertEquals(listOf("自动选择", "HK-01"), sel.all)
    }

    @Test
    fun `unknown group names sort after priority names alphabetically`() {
        val raw = """
            {"proxies": {
              "Zeta": {"type": "Selector", "now": "", "all": []},
              "Alpha": {"type": "Fallback", "now": "", "all": []},
              "漏网之鱼": {"type": "Selector", "now": "", "all": []}
            }}
        """.trimIndent()
        val (groups, _) = parseProxies(raw)
        assertEquals(listOf("漏网之鱼", "Alpha", "Zeta"), groups.map { it.name })
    }

    @Test
    fun `missing proxies key returns empty`() {
        val (groups, nodes) = parseProxies("{}")
        assertTrue(groups.isEmpty())
        assertTrue(nodes.isEmpty())
    }

    private val connectionsJson = """
        {
          "uploadTotal": 1024,
          "downloadTotal": 2048,
          "connections": [
            {
              "id": "c1",
              "upload": 10,
              "download": 20,
              "chains": ["HK-01", "节点选择"],
              "rule": "DomainSuffix",
              "metadata": {
                "network": "tcp",
                "host": "example.com",
                "destinationIP": "1.2.3.4",
                "destinationPort": "443"
              }
            },
            {
              "id": "c2",
              "upload": 1,
              "download": 2,
              "chains": [],
              "rule": "Match",
              "metadata": {
                "network": "udp",
                "host": "",
                "destinationIP": "5.6.7.8",
                "destinationPort": "53"
              }
            }
          ]
        }
    """.trimIndent()

    @Test
    fun `connection host prefers hostname and appends port`() {
        val snap = parseConnections(connectionsJson)
        assertEquals("example.com:443", snap.connections[0].host)
    }

    @Test
    fun `blank hostname falls back to destinationIP`() {
        val snap = parseConnections(connectionsJson)
        assertEquals("5.6.7.8:53", snap.connections[1].host)
    }

    @Test
    fun `chains reversed and joined with arrow`() {
        val snap = parseConnections(connectionsJson)
        assertEquals("节点选择 → HK-01", snap.connections[0].chains)
        assertEquals("", snap.connections[1].chains)
    }

    @Test
    fun `network uppercased and totals preserved`() {
        val snap = parseConnections(connectionsJson)
        assertEquals("TCP", snap.connections[0].network)
        assertEquals(1024L, snap.uploadTotal)
        assertEquals(2048L, snap.downloadTotal)
        assertEquals(10L, snap.connections[0].uploadBytes)
        assertEquals(20L, snap.connections[0].downloadBytes)
    }

    @Test
    fun `null connections array yields empty snapshot`() {
        val snap = parseConnections("""{"uploadTotal": 5, "downloadTotal": 6, "connections": null}""")
        assertTrue(snap.connections.isEmpty())
        assertEquals(5L, snap.uploadTotal)
    }

    @Test
    fun `rules parsed with type payload proxy`() {
        val raw = """{"rules": [{"type": "DomainSuffix", "payload": "google.com", "proxy": "节点选择"}]}"""
        val rules = parseRules(raw)
        assertEquals(1, rules.size)
        assertEquals(RuleItem("DomainSuffix", "google.com", "节点选择"), rules[0])
    }

    @Test
    fun `missing rules key returns empty list`() {
        assertTrue(parseRules("{}").isEmpty())
    }
}
