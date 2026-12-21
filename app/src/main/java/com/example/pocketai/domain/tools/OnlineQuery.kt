package com.example.pocketai.domain.tools

import java.math.BigDecimal

internal sealed interface OnlineQuery {
    data class Search(val keywords: String, val news: Boolean) : OnlineQuery
    data class Weather(val city: String, val day: Int) : OnlineQuery
    data class Rate(val base: String, val quote: String, val amount: BigDecimal) : OnlineQuery
    data class Hint(val message: String) : OnlineQuery
}

internal object OnlineRouter {
    private val search = Regex("""^(?:/search\s+|(?:请)?(?:帮我)?(?:联网搜索|联网查一下|搜索一下|搜一下|搜索(?!引擎|框|功能|栏|算法|结果)|搜一搜)[：: ]*)(.+)$""")
    private val news = Regex("""^(?:/news(?:\s+|$)|(?:请)?(?:帮我)?(?:查一下|看看)?(?:今天|今日|最新|最近)(?:有什么|有哪些)?.{0,18}新闻(?:有哪些|有什么|吗)?$)""")
    private const val NAME = """[\p{IsHan}A-Za-z0-9·&（）() .-]{2,80}?"""
    private val company = Regex(
        """^(?:请)?(?:帮我|给我|为我)?(?:介绍一下|介绍下|介绍|查询一下|查询|查一下|查查|了解一下)\s*""" +
            """($NAME(?:公司|集团|企业))(?:的)?(?:简介|介绍|信息|资料|背景|基本信息|主营业务|是做什么的|怎么样|情况|吗)?$"""
    )
    private val companyProfile = Regex(
        """^(?:请)?(?:帮我|给我)?(?:查一下|查询|介绍一下|介绍)?\s*($NAME)(?:的)?(?:(?:公司|集团|企业)(?:简介|信息|介绍|资料|背景|基本信息|主营业务|是做什么的|怎么样|情况)|是什么公司|是做什么的公司)$"""
    )

    private val weather = Regex("""^(?:请)?(?:帮我)?(?:查一下|查询|看看)?(今天|明天|后天)?([\p{IsHan}]{0,10}?)(今天|明天|后天)?的?(天气|气温|会下雨|下雨)(?:预报|怎么样|如何|是多少|多少度|吗|呢|情况)?$""")
    private val city = Regex("""[\p{IsHan}a-zA-Z ·-]{1,40}""")
    private val nonCity = Regex("不要|别查|怎么|什么|为什么|喜欢|解释|搜索|联网|昨天|下周|今天|明天|后天|周末|介绍|告诉|我想|帮我|有关|描写|讨厌|如何|查询|讲讲")
    private val currencies = mapOf(
        "美元" to "USD", "美金" to "USD", "人民币" to "CNY", "欧元" to "EUR",
        "日元" to "JPY", "英镑" to "GBP", "港币" to "HKD", "港元" to "HKD",
        "澳元" to "AUD", "加元" to "CAD", "韩元" to "KRW", "新加坡元" to "SGD",
    )
    private val currency = "(?:[A-Za-z]{3}|" + currencies.keys.joinToString("|") + ")"
    private val rate = Regex("""^(?:今天|今日|最新)?(?:汇率)?(\d{1,12}(?:\.\d{1,6})?)?($currency)(?:兑换|兑|对|换|等于|/)(?:多少)?($currency)(?:的?汇率)?(?:是多少)?$""")

    fun parse(input: String): OnlineQuery? {
        val text = input.trim().trimEnd('？', '?', '。', '！', '!').trim()
        if (text.length !in 1..500 || text.any { it.isISOControl() }) return null
        if (text.startsWith("今天不") || text.startsWith("今日不")) return null
        search.matchEntire(text)?.let {
            val keywords = it.groupValues[1].trim()
            return OnlineQuery.Search(keywords, keywords.contains("新闻"))
        }
        if (news.containsMatchIn(text)) {
            val keywords = text.removePrefix("/news").trim().ifEmpty { "今日新闻" }
            return OnlineQuery.Search(keywords, true)
        }
        if (!text.startsWith("不") && !text.startsWith("别") && !text.startsWith("请别") &&
            listOf("不要", "不用", "无需", "别联网", "别查", "写一", "帮我写", "怎么写", "翻译", "虚构").none { it in text }
        ) {
            val match = companyProfile.matchEntire(text) ?: company.matchEntire(text)
            val name = match?.groupValues?.get(1)?.trim()
            if (name != null && name !in setOf("我的", "我们", "这个", "这家", "那家", "一家", "什么", "介绍", "如何介绍", "介绍一下", "查询", "怎么介绍")) {
                return OnlineQuery.Search("$name 公司简介 主营业务", false)
            }
        }
        rate.matchEntire(text.replace(" ", ""))?.let {
            val (amount, from, to) = it.destructured
            val base = currencies[from] ?: from.uppercase()
            val quote = currencies[to] ?: to.uppercase()
            // Avoid treating arbitrary paths like src/app as currency pairs.
            if (base !in currencies.values && quote !in currencies.values && !text.contains("汇率")) return null
            return OnlineQuery.Rate(
                base, quote,
                amount.toBigDecimalOrNull() ?: BigDecimal.ONE,
            )
        }
        val match = weather.matchEntire(text)
        val location = when {
            text.startsWith("/weather ") || text.startsWith("天气 ") -> text.substringAfter(' ').trim()
            match != null -> match.groupValues[2]
            else -> return null
        }
        if (location in listOf("", "这里", "当地", "本地", "现在", "我这边", "当前", "附近")) {
            return OnlineQuery.Hint("请带上城市名再问一次，例如“北京明天天气怎么样”。")
        }
        if (!city.matches(location) || nonCity.containsMatchIn(location)) return null
        val day = when (match?.let { it.groupValues[1] + it.groupValues[3] }.orEmpty()) {
            "今天", "" -> 0
            "明天" -> 1
            "后天" -> 2
            else -> return null
        }
        return OnlineQuery.Weather(location, day)
    }
}
