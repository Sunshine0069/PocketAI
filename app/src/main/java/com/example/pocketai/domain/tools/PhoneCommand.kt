package com.example.pocketai.domain.tools

import java.util.Locale

internal sealed interface PhoneCommand {
    data class Open(val name: String) : PhoneCommand
    data class Dial(val number: String) : PhoneCommand
    data class Alarm(val hour: Int, val minute: Int) : PhoneCommand {
        val time: String get() = String.format(Locale.ROOT, "%02d:%02d", hour, minute)
    }
    enum class Help : PhoneCommand { NUMBER, TIME }
}

internal object PhoneCommands {
    private val prefix = Regex("""^(?:傻妞[，, ]*)?(?:请)?(?:帮我|给我|麻烦你)?""")
    private val dial = Regex("""^(?:拨打(?:电话)?|拨号|打电话给|打电话|打给|给(.+?)打(?:个)?电话)(.*)$""")
    private val open = Regex("""^(?:打开|启动)(.{1,30})$""")
    private val clock = Regex("""^(?:设定|设置|设|定|订|添加|创建)?(?:一?个)?(?:闹钟)?(凌晨|早上|上午|中午|下午|晚上)?([0-9零一二两三四五六七八九十]{1,3})(?:[:：]([0-9]{2})|[点时](半|[0-9零一二三四五六七八九十]{1,3}分?)?)(?:的)?(?:闹钟|叫我起床)?$""")
    private val digits = "零一二三四五六七八九"

    fun parse(input: String): PhoneCommand? {
        if (input.length > 180 || input.any { it.isISOControl() }) return null
        val text = input.trim().trimEnd('。', '！', '!', '？', '?').replaceFirst(prefix, "").trim()
        if (text.startsWith("打开") || text.startsWith("启动")) {
            return open.matchEntire(text)?.let { PhoneCommand.Open(it.groupValues[1].trim()) }
        }
        val compact = text.replace(" ", "")
        dial.matchEntire(compact)?.let {
            val (before, after) = it.destructured
            if (before.isNotEmpty() && after.isNotEmpty()) return PhoneCommand.Help.NUMBER
            val number = (before + after).replace("-", "").map { ch ->
                when (ch) {
                    '幺' -> '1'
                    '〇' -> '0'
                    in digits -> '0' + digits.indexOf(ch)
                    else -> ch
                }
            }.joinToString("")
            return if (Regex("""\+?[0-9]{3,15}""").matches(number)) PhoneCommand.Dial(number)
            else PhoneCommand.Help.NUMBER
        }
        if (compact.startsWith("打电话") || compact.startsWith("拨打")) return PhoneCommand.Help.NUMBER
        if (!compact.endsWith("闹钟") && !compact.endsWith("叫我起床") && !compact.startsWith("设置闹钟")) return null
        if (compact.startsWith("不要") || compact.startsWith("如何") || compact.startsWith("怎么")) return null
        val (period, h, colon, m) = clock.matchEntire(compact)?.destructured ?: return PhoneCommand.Help.TIME
        val hour = number(h) ?: return PhoneCommand.Help.TIME
        val minute = when {
            colon.isNotEmpty() -> colon.toInt()
            m == "半" -> 30
            m.isEmpty() -> 0
            else -> number(m.removeSuffix("分")) ?: return PhoneCommand.Help.TIME
        }
        if (minute !in 0..59 || hour !in 0..23 || (period.isNotEmpty() && hour !in 1..12)) {
            return PhoneCommand.Help.TIME
        }
        val normalized = when (period) {
            "下午" -> hour % 12 + 12
            "晚上" -> if (hour == 12) 0 else hour + 12
            "中午" -> if (hour in 1..2) hour + 12 else if (hour in 11..12) hour else return PhoneCommand.Help.TIME
            "凌晨" -> hour % 12
            else -> hour
        }
        return PhoneCommand.Alarm(normalized, minute)
    }

    private fun number(value: String): Int? {
        val s = value.replace('两', '二')
        s.toIntOrNull()?.let { return it }
        if ("十" in s) {
            if (!Regex("[一二三四五]?[十][一二三四五六七八九]?").matches(s)) return null
            val tens = if (s.startsWith("十")) 1 else digits.indexOf(s.first())
            return tens * 10 + if (s.endsWith("十")) 0 else digits.indexOf(s.last())
        }
        return s.map { digits.indexOf(it) }.joinToString("").toIntOrNull()
    }
}
