package com.lingion.flsurfing.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SubscriptionUrlTest {

    @Test
    fun `su failure error text is not returned as url`() {
        // 无 root 设备实测: runRoot 捕获 IOException 返回 -1 与该错误文本
        val out = parseSubscriptionUrl(-1, "Cannot run program \"su\": error=13, Permission denied")
        assertEquals("", out)
    }

    @Test
    fun `nonzero exit code discards output`() {
        assertEquals("", parseSubscriptionUrl(1, "https://example.com/sub.yaml"))
        assertEquals("", parseSubscriptionUrl(127, "su: not found"))
    }

    @Test
    fun `valid url returned trimmed`() {
        assertEquals(
            "https://example.com/sub.yaml?token=abc\$def",
            parseSubscriptionUrl(0, "  https://example.com/sub.yaml?token=abc\$def  \n")
        )
        assertEquals("http://example.com/s", parseSubscriptionUrl(0, "http://example.com/s"))
    }

    @Test
    fun `empty output returns empty`() {
        assertEquals("", parseSubscriptionUrl(0, ""))
        assertEquals("", parseSubscriptionUrl(0, "   \n"))
    }

    @Test
    fun `non url garbage on success code is rejected`() {
        assertEquals("", parseSubscriptionUrl(0, "cat: /data/adb/box_bll/clash/proxies/subscribe_urls.txt: No such file"))
        assertEquals("", parseSubscriptionUrl(0, "some random text"))
    }

    @Test
    fun `only first line is used`() {
        assertEquals(
            "https://example.com/first",
            parseSubscriptionUrl(0, "https://example.com/first\nhttps://example.com/second")
        )
    }
}