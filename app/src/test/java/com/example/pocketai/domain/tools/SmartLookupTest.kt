package com.example.pocketai.domain.tools

import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.ChatRole
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SmartLookupTest {
    private fun user(text: String) = ChatMessage("u", ChatRole.USER, text)
    private fun answer(text: String) = ChatMessage("a", ChatRole.ASSISTANT, text)
    private val web = answer("回答\n\n**信息来源** · Tavily")

    @Test fun followsOnlyAdjacentLookups() {
        val history = listOf(user("介绍一下小米公司"), web, user("它的创始人是谁？"), web)
        val result = SmartLookup.resolve(history + user("那它去年的营收是多少？")) as OnlineQuery.Search
        assertTrue(result.keywords.contains("小米") && result.keywords.contains("营收"))
        assertNull(SmartLookup.resolve(history + listOf(user("你好"), answer("你好"), user("它呢"))))
        assertNull(SmartLookup.resolve(listOf(user("它呢"))))
    }

    @Test fun retainsCityAndChangesDay() {
        assertEquals(OnlineQuery.Weather("北京", 2), SmartLookup.resolve(listOf(
            user("北京天气"), answer("晴 **信息来源** · Open-Meteo"), user("那后天呢？")
        )))
    }

    @Test fun modelOnlyClassifiesCandidates() = runBlocking {
        assertNull(SmartLookup.decide("讲个笑话") { error("unexpected") })
        assertNull(SmartLookup.decide("最近心情不好") { "CHAT" })
        assertNull(SmartLookup.decide("不要联网查最新消息") { "SEARCH" })
        assertTrue(SmartLookup.decide("介绍一下华为") { "SEARCH" } is OnlineQuery.Search)
    }

    @Test fun summaryPreservesProviderLinksAndFailuresKeepRawAnswer() = runBlocking {
        val raw = "summary\n\n**信息来源** · Tavily\n\n[官网](https://example.org) · 今天"
        val query = OnlineQuery.Search("公司", false)
        val result = SmartLookup.summarize(raw, query, true) { "中文介绍" }
        assertEquals(raw.replace("summary", "中文介绍"), result)
        assertEquals(raw, SmartLookup.summarize(raw, query, false) { error("offline") })
    }
}
