package com.lingion.flsurfing.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigOverrideTest {

    private val yaml = """
        mixed-port: 7890
        ipv6: false
        dns:
          enable: true
          enhanced-mode: redir-host
        proxy-groups:
          - name: 自动选择
            type: url-test
            interval: 300
        rules:
          - AND,((NETWORK,udp),(DST-PORT,443)),REJECT
          - DOMAIN-SUFFIX,google.com,节点选择
          - MATCH,漏网之鱼
    """.trimIndent()

    @Test
    fun `enhanced mode and interval replaced`() {
        val out = applyOverridesToYaml(yaml, "fake-ip", 60, ipv6 = false, rejectQuic = true)
        assertTrue(out.contains("enhanced-mode: fake-ip"))
        assertFalse(out.contains("enhanced-mode: redir-host"))
        assertTrue(out.contains("interval: 60"))
        assertFalse(out.contains("interval: 300"))
    }

    @Test
    fun `ipv6 toggled in place`() {
        val out = applyOverridesToYaml(yaml, "fake-ip", 60, ipv6 = true, rejectQuic = true)
        assertTrue(out.contains("ipv6: true"))
        assertFalse(out.contains("ipv6: false"))
    }

    @Test
    fun `missing ipv6 key appended at top level`() {
        val noIpv6 = yaml.replace("ipv6: false\n", "")
        val out = applyOverridesToYaml(noIpv6, "fake-ip", 60, ipv6 = true, rejectQuic = true)
        assertTrue(out.lines().any { it == "ipv6: true" })
    }

    @Test
    fun `reject quic rule removed when disabled`() {
        val out = applyOverridesToYaml(yaml, "fake-ip", 60, ipv6 = false, rejectQuic = false)
        assertFalse(out.contains("AND,((NETWORK,udp),(DST-PORT,443)),REJECT"))
        // 其余规则保持原顺序
        assertTrue(out.contains("- DOMAIN-SUFFIX,google.com,节点选择"))
        assertTrue(out.contains("- MATCH,漏网之鱼"))
    }

    @Test
    fun `reject quic rule inserted first when enabled and absent`() {
        val noQuic = yaml.replace("  - AND,((NETWORK,udp),(DST-PORT,443)),REJECT\n", "")
        val out = applyOverridesToYaml(noQuic, "fake-ip", 60, ipv6 = false, rejectQuic = true)
        val lines = out.lines()
        val rulesIdx = lines.indexOfFirst { it.trim() == "rules:" }
        assertTrue(rulesIdx >= 0)
        assertEquals("- AND,((NETWORK,udp),(DST-PORT,443)),REJECT", lines[rulesIdx + 1].trim())
    }

    @Test
    fun `enabled reject quic is idempotent no duplicate rule`() {
        val out = applyOverridesToYaml(yaml, "fake-ip", 60, ipv6 = false, rejectQuic = true)
        assertEquals(1, out.lines().count { it.contains("AND,((NETWORK,udp),(DST-PORT,443)),REJECT") })
    }

    @Test
    fun `inserted rule keeps indentation of existing rules`() {
        val noQuic = yaml.replace("  - AND,((NETWORK,udp),(DST-PORT,443)),REJECT\n", "")
        val out = applyOverridesToYaml(noQuic, "fake-ip", 60, ipv6 = false, rejectQuic = true)
        val quicLine = out.lines().first { it.contains("AND,((NETWORK,udp),(DST-PORT,443)),REJECT") }
        val otherRule = out.lines().first { it.contains("DOMAIN-SUFFIX,google.com") }
        assertEquals(
            otherRule.takeWhile { it == ' ' }.length,
            quicLine.takeWhile { it == ' ' }.length
        )
    }
}
