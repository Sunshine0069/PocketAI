package com.example.pocketai.data.network

import com.example.pocketai.domain.tools.OnlineQuery
import java.math.RoundingMode
import java.time.LocalDate
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

internal suspend fun OnlineClient.rate(query: OnlineQuery.Rate): String {
    val (base, quote, amount) = query
    if (base == quote) return "请提供两种不同的货币。"
    val url = "https://api.frankfurter.dev/v2/rate/$base/$quote"
    val data = request(Request.Builder().url(url).build())
    require(data.field("base") == base && data.field("quote") == quote)
    val date = LocalDate.parse(data.field("date"))
    val rate = requireNotNull(data.field("rate")).toBigDecimal()
    require(rate.signum() > 0)
    val value = (rate * amount).setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    return "${amount.toPlainString()} $base 约合 $value $quote。\n\n" +
        "$date 的参考汇率为 1 $base = ${rate.toPlainString()} $quote，实际成交价以银行为准。\n\n" +
        "**信息来源** · [Frankfurter]($url)"
}

internal suspend fun OnlineClient.weather(query: OnlineQuery.Weather): String {
    val geocode = "https://geocoding-api.open-meteo.com/v1/search".toHttpUrl().newBuilder()
        .addQueryParameter("name", query.city.removeSuffix("市").ifEmpty { query.city })
        .addQueryParameter("language", "zh")
        .addQueryParameter("count", "5").build()
    val places = request(Request.Builder().url(geocode).build())["results"]?.jsonArray.orEmpty()
    // Results are localized to Chinese. A lower-ranked Latin homonym may match the
    // spelling exactly even when the first result is the intended city (Beijing).
    val place = places.firstOrNull()?.jsonObject ?: lookupError("未找到这个城市，请换用完整城市名。")
    val name = requireNotNull(place.field("name"))
    val region = listOfNotNull(place.field("country"), place.field("admin1"), name)
        .distinctBy { it.removeSuffix("市") }.joinToString(" · ")
    val url = "https://api.open-meteo.com/v1/forecast".toHttpUrl().newBuilder()
        .addQueryParameter("latitude", requireNotNull(place.field("latitude")).toDouble().toString())
        .addQueryParameter("longitude", requireNotNull(place.field("longitude")).toDouble().toString())
        .addQueryParameter("timezone", "auto")
        .addQueryParameter("forecast_days", "3")
        .addQueryParameter("current", "temperature_2m,weather_code")
        .addQueryParameter("daily", "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max")
        .build()
    val forecast = request(Request.Builder().url(url).build())
    val daily = forecast.getValue("daily").jsonObject
    fun value(key: String) = daily[key]?.jsonArray?.getOrNull(query.day)?.jsonPrimitive?.contentOrNull
    val date = LocalDate.parse(value("time"))
    val low = requireNotNull(value("temperature_2m_min"))
    val high = requireNotNull(value("temperature_2m_max"))
    return buildString {
        append("$region，$date（当地时间）\n\n")
        if (query.day == 0) {
            val now = forecast["current"]?.jsonObject
            now?.field("temperature_2m")?.let {
                append("当前${condition(now.field("weather_code"))}，$it ℃。")
            }
        }
        append("全天${condition(value("weather_code"))}，$low 至 $high ℃。")
        value("precipitation_probability_max")?.let { append("最高降水概率 $it%。") }
        append("\n\n**信息来源** · [Open-Meteo](https://open-meteo.com/)")
    }
}

private fun condition(code: String?) = when (code?.toIntOrNull()) {
    0 -> "晴"
    1, 2 -> "多云"
    3 -> "阴"
    45, 48 -> "有雾"
    51, 53, 55 -> "毛毛雨"
    56, 57, 66, 67 -> "冻雨"
    61, 63, 65 -> "有雨"
    71, 73, 75, 77 -> "有雪"
    80, 81, 82 -> "阵雨"
    85, 86 -> "阵雪"
    95, 96, 99 -> "雷暴"
    else -> "天气状况未知"
}
