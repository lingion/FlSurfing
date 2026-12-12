package com.lingion.flsurfing.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class FormatTest {

    @Test
    fun `bytes below 1KB shown as B`() {
        assertEquals("0B", formatBytes(0))
        assertEquals("1023B", formatBytes(1023))
    }

    @Test
    fun `KB MB GB thresholds`() {
        assertEquals("1.0KB", formatBytes(1024))
        assertEquals("1.0MB", formatBytes(1024L * 1024))
        assertEquals("1.00GB", formatBytes(1024L * 1024 * 1024))
    }

    @Test
    fun `TB range no longer grows unbounded GB digits`() {
        assertEquals("1.00TB", formatBytes(1024L * 1024 * 1024 * 1024))
        assertEquals("2.50TB", formatBytes((2.5 * 1024 * 1024 * 1024 * 1024).toLong()))
    }

    @Test
    fun `decimal separator stable under comma-decimal locale`() {
        val old = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertEquals("1.5KB", formatBytes(1536))
            assertEquals("1.00GB", formatBytes(1024L * 1024 * 1024))
        } finally {
            Locale.setDefault(old)
        }
    }

    @Test
    fun `domestic prefixes matched`() {
        assertTrue(isLikelyDomesticApp("com.tencent.mm"))
        assertTrue(isLikelyDomesticApp("com.xunmeng.pinduoduo"))
        assertTrue(isLikelyDomesticApp("com.eg.android.AlipayGphone"))
    }

    @Test
    fun `non-domestic packages not matched`() {
        assertFalse(isLikelyDomesticApp("com.android.chrome"))
        assertFalse(isLikelyDomesticApp("org.telegram.messenger"))
    }
}
