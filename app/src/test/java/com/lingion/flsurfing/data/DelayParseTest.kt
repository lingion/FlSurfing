package com.lingion.flsurfing.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DelayParseTest {

    @Test
    fun `positive delay returned as-is`() {
        assertEquals(120, parseDelay("""{"delay": 120}"""))
    }

    @Test
    fun `timeout error body yields null not minus one`() {
        // clash 超时返回 {"message":"Timeout"}, 旧实现 optInt 兜底 -1 会被 UI 显示成 "-1ms"
        assertNull(parseDelay("""{"message": "Timeout"}"""))
    }

    @Test
    fun `zero delay treated as unavailable`() {
        assertNull(parseDelay("""{"delay": 0}"""))
    }

    @Test
    fun `negative delay treated as unavailable`() {
        assertNull(parseDelay("""{"delay": -5}"""))
    }
}
