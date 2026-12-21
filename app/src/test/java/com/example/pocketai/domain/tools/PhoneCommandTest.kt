package com.example.pocketai.domain.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneCommandTest {
    @Test fun openOnlyOnDirectInstructions() {
        assertEquals(PhoneCommand.Open("微信"), PhoneCommands.parse("傻妞，帮我打开微信。"))
        assertEquals(PhoneCommand.Open("闹钟"), PhoneCommands.parse("打开闹钟"))
        listOf("不要打开微信", "怎么打开微信", "讲个笑话", "搜索打开微信", "打开微信\n拨打10086").forEach {
            assertNull(PhoneCommands.parse(it))
        }
    }

    @Test fun dialHandlesSpokenDigitsAndRejectsServiceCodes() {
        assertEquals(PhoneCommand.Dial("10086"), PhoneCommands.parse("给幺零零八六打电话"))
        assertEquals(PhoneCommand.Dial("+8610086"), PhoneCommands.parse("拨打 +86 10086"))
        listOf("拨打*123#", "给小明打电话", "拨打123,456", "拨打12").forEach {
            assertEquals(it, PhoneCommand.Help.NUMBER, PhoneCommands.parse(it))
        }
    }

    @Test fun alarmConvertsSpokenTimes() {
        assertEquals(PhoneCommand.Alarm(7, 30), PhoneCommands.parse("帮我设置一个早上七点半的闹钟"))
        assertEquals(PhoneCommand.Alarm(15, 25), PhoneCommands.parse("下午三点二十五分的闹钟"))
        assertEquals(PhoneCommand.Alarm(0, 5), PhoneCommands.parse("设置闹钟00:05"))
        assertEquals("07:05", PhoneCommand.Alarm(7, 5).time)
    }

    @Test fun invalidTimesAndUnsupportedDatesNeverCreateAnAlarm() {
        listOf("设置24:01的闹钟", "设置08:60的闹钟", "明天七点的闹钟", "每天八点闹钟").forEach {
            assertEquals(it, PhoneCommand.Help.TIME, PhoneCommands.parse(it))
        }
    }
}
