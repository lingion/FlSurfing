package com.lingion.flsurfing.util

import org.junit.Assert.assertEquals
import org.junit.Test

class ShellQuoteTest {

    @Test
    fun `plain value wrapped in single quotes`() {
        assertEquals("'https://example.com/sub'", shellQuote("https://example.com/sub"))
    }

    @Test
    fun `dollar and backtick lose shell expansion meaning`() {
        // 单引号内 $ 与反引号原样保留
        assertEquals("'a\$b`c'", shellQuote("a\$b`c"))
    }

    @Test
    fun `embedded single quote spliced with escaped quote`() {
        assertEquals("'a'\\''b'", shellQuote("a'b"))
    }

    @Test
    fun `double quote and semicolon kept literal`() {
        assertEquals("'a\"b;c'", shellQuote("a\"b;c"))
    }

    @Test
    fun `empty string becomes empty quoted arg`() {
        assertEquals("''", shellQuote(""))
    }

    @Test
    fun `awk -v value doubles backslashes so awk keeps them literal`() {
        assertEquals("a\\\\b", awkVValue("a\\b"))
        assertEquals("plain", awkVValue("plain"))
    }

    @Test
    fun `config escape neutralizes shell-active characters inside double quotes`() {
        assertEquals("a\\\$b", shellConfigEscape("a\$b"))
        assertEquals("a\\\"b", shellConfigEscape("a\"b"))
        assertEquals("a\\\\b", shellConfigEscape("a\\b"))
        assertEquals("a\\`b", shellConfigEscape("a`b"))
        assertEquals("HomeWifi,Office", shellConfigEscape("HomeWifi,Office"))
    }
}
