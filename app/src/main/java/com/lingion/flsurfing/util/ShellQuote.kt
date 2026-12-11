package com.lingion.flsurfing.util

/**
 * 把任意字符串安全地作为 POSIX shell 单引号参数。
 * 单引号内除单引号本身外一切字符原样保留($、反引号、双引号、分号均失去语法意义),
 * 内部单引号用 '\'' 拼接。
 */
fun shellQuote(value: String): String =
    "'" + value.replace("'", "'\\''") + "'"

/**
 * awk -v 赋值会对值做一次反斜杠转义解释(\\ → \, \t → tab 等),
 * 把反斜杠加倍后 awk 解出的才是原文。其余字符(含双引号)在 -v 赋值中无特殊含义。
 */
fun awkVValue(value: String): String = value.replace("\\", "\\\\")

/**
 * box.config 是被 shell source 的变量文件, 值放在双引号内。
 * 写入前须转义反斜杠、双引号、$ 与反引号, 保证生成的文件仍可被 source 且值还原为原文。
 */
fun shellConfigEscape(value: String): String =
    value.replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("$", "\\$")
        .replace("`", "\\`")
