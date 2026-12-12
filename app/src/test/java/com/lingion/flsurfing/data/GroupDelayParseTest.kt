package com.lingion.flsurfing.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupDelayParseTest {

    @Test
    fun `only positive delays counted as available`() {
        val raw = """{"HK-01": 120, "JP-02": 0, "US-03": -1, "SG-04": 88}"""
        val delays = parseGroupDelay(raw)
        assertEquals(mapOf("HK-01" to 120, "SG-04" to 88), delays)
    }

    @Test
    fun `error body yields empty map`() {
        assertTrue(parseGroupDelay("""{"message": "Timeout"}""").isEmpty())
    }

    @Test
    fun `empty object yields empty map`() {
        assertTrue(parseGroupDelay("{}").isEmpty())
    }
}
