package com.example.pocketai.data.network

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.pocketai.data.repository.OnlineRepository
import com.example.pocketai.data.security.SecureApiKeyStore
import com.example.pocketai.domain.tools.OnlineQuery
import com.example.pocketai.domain.tools.OnlineRouter
import com.example.pocketai.model.AiException
import kotlinx.coroutines.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class OnlineClientTest {
    private val calls = mutableListOf<Request>()
    private fun client(vararg bodies: String, status: Int = 200) = OnlineClient(
        OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            calls.add(request)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(status).message("test").body(bodies[calls.lastIndex].toResponseBody()).build()
        }.build()
    )

    @get:Rule val directory = TemporaryFolder()

    @Test fun repeatedRateUsesCacheAndDisablingClearsIt() = runBlocking {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val preferences = PreferenceDataStoreFactory.create(scope = scope) {
                directory.root.resolve("cache.preferences_pb")
            }
            val data = """{"date":"2026-12-18","base":"USD","quote":"CNY","rate":6.7001}"""
            val repository = OnlineRepository(preferences, SecureApiKeyStore(preferences), client(data, data))
            repository.setEnabled(true)
            repeat(2) { repository.reply("美元兑人民币") }
            assertEquals(1, calls.size)
            repository.setEnabled(false)
            repository.setEnabled(true)
            repository.reply("美元兑人民币")
            assertEquals(2, calls.size)
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
        }
    }

    @Test fun timeoutRetriesOnlyReadOnlyGet() = runBlocking {
        val service = OnlineClient(OkHttpClient.Builder().addInterceptor {
            calls.add(it.request())
            throw java.net.SocketTimeoutException()
        }.build())
        runCatching { service.lookup(OnlineRouter.parse("美元兑人民币")!!) { null } }
        runCatching { service.lookup(OnlineQuery.Search("news", false)) { "test-only" } }
        assertEquals(listOf("GET", "GET", "POST"), calls.map { it.method })
    }

    @Test fun optInRequiredBeforeEveryLookup() = runBlocking {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val preferences = PreferenceDataStoreFactory.create(scope = scope) {
                directory.root.resolve("online.preferences_pb")
            }
            val repository = OnlineRepository(preferences, SecureApiKeyStore(preferences), client())
            assertNull(repository.reply("你好"))
            assertTrue(runCatching { repository.reply("北京天气") }.exceptionOrNull() is AiException)
            repository.setEnabled(true)
            assertNull(repository.reply("你好"))
            repository.setEnabled(false)
            assertTrue(runCatching { repository.reply("美元兑人民币") }.exceptionOrNull() is AiException)
            assertTrue(calls.isEmpty())
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
        }
    }

    @Test fun stopCancelsPendingRequest() = runBlocking {
        val started = CompletableDeferred<okhttp3.Call>()
        val release = CountDownLatch(1)
        val service = OnlineClient(OkHttpClient.Builder().addInterceptor {
            started.complete(it.call())
            release.await(5, TimeUnit.SECONDS)
            throw java.io.IOException("cancelled")
        }.build())
        val job = launch { service.lookup(OnlineQuery.Weather("北京", 0)) { null } }
        try {
            val call = withTimeout(5000) { started.await() }
            job.cancelAndJoin()
            assertTrue(call.isCanceled())
        } finally {
            release.countDown()
        }
    }

    @Test fun companyRequestsUseGeneralSearchOnlyForExplicitIntent() {
        listOf("介绍一下小米公司。", "请帮我查一下小米公司的基本信息", "小米公司简介", "小米是什么公司？").forEach {
            val query = OnlineRouter.parse(it) as OnlineQuery.Search
            assertTrue(it, query.keywords.startsWith("小米"))
            assertFalse(query.news)
        }
        listOf("我在公司", "不要查询小米公司信息", "帮我写一份公司简介", "如何介绍公司", "我想开一家公司").forEach {
            assertNull(it, OnlineRouter.parse(it))
        }
    }

    @Test fun validSourceAfterFourInvalidCandidatesIsIncluded() = runBlocking {
        val response = """{"results":[{},{},{},{},{"title":"公司官网","url":"https://example.org/about","content":"主营业务介绍"}]}"""
        val reply = client(response).lookup(OnlineRouter.parse("介绍一下小米公司")!!) { "test-only" }
        assertTrue(reply.contains("公司官网") && reply.contains("主营业务介绍"))
        val buffer = okio.Buffer()
        calls.single().body!!.writeTo(buffer)
        assertTrue(buffer.readUtf8().contains("小米公司"))
    }

    @Test fun routesOnlyIntendedQueries() {
        listOf("你好", "不要搜索新闻", "搜索引擎是什么", "今天不要看新闻", "src/app", "解释天气", "怎么做一个搜索框", "搜索猫\n第二段", "请不要联网查北京天气").forEach {
            assertNull(it, OnlineRouter.parse(it))
        }
        assertTrue(OnlineRouter.parse("明天天气怎么样") is OnlineQuery.Hint)
        assertEquals(OnlineQuery.Weather("北京", 1), OnlineRouter.parse("北京明天天气怎么样？"))
        assertEquals(OnlineQuery.Weather("上海", 2), OnlineRouter.parse("后天上海会下雨吗"))
        assertEquals(OnlineQuery.Search("今日科技新闻", true), OnlineRouter.parse("今日科技新闻"))
        assertEquals(OnlineQuery.Search("安卓", false), OnlineRouter.parse("联网搜索 安卓"))
    }

    @Test fun weatherUsesRequestedLocalDayAndNoKey() = runBlocking {
        val service = client(
            """{"results":[{"name":"北京","latitude":39.9,"longitude":116.4},{"name":"Beijing","latitude":35,"longitude":112}]}""",
            """{"current":{"temperature_2m":99},"daily":{"time":["2026-12-21","2026-12-22"],"weather_code":[0,63],"temperature_2m_min":[2,3],"temperature_2m_max":[8,9],"precipitation_probability_max":[0,80]}}"""
        )
        val reply = service.lookup(OnlineQuery.Weather("Beijing", 1)) { error("unexpected key access") }
        assertTrue(reply.contains("2026-12-22") && reply.contains("3 至 9") && reply.contains("80%"))
        assertEquals("39.9", calls.last().url.queryParameter("latitude"))
        assertFalse(reply.contains("99"))
        assertTrue(calls.all { it.header("Authorization") == null })
    }

    @Test fun currencyAmountStaysOnDevice() = runBlocking {
        val reply = client("""{"date":"2026-12-18","base":"USD","quote":"CNY","rate":6.7001}""")
            .lookup(OnlineRouter.parse("100 美元兑人民币")!!) { null }
        assertEquals("/v2/rate/USD/CNY", calls.single().url.encodedPath)
        assertTrue(reply.contains("670.01") && reply.contains("2026-12-18"))
    }

    @Test fun searchShowsOnlyValidSources() = runBlocking {
        val response = """{"answer":"摘要","results":[{"title":"原文","url":"https://example.org/a(b)","published_date":"2026-12-21"},{"title":"隐藏","url":"javascript:bad()"}]}"""
        val reply = client(response).lookup(OnlineQuery.Search("今日新闻", true)) { "test-only" }
        assertEquals("Bearer test-only", calls.single().header("Authorization"))
        assertTrue(reply.contains("2026-12-21") && reply.contains("a%28b%29"))
        assertFalse(reply.contains("隐藏"))
    }

    @Test fun missingKeyAndErrorsNeverExposeResponse() = runBlocking {
        val query = OnlineQuery.Search("新闻", true)
        val service = client("private response", status = 401)
        assertTrue(runCatching { service.lookup(query) { null } }.exceptionOrNull() is AiException)
        assertTrue(calls.isEmpty())
        val failure = runCatching { service.lookup(query) { "test-only" } }.exceptionOrNull() as AiException
        assertFalse(failure.error.detail!!.contains("private"))
        assertEquals(1, calls.size)
    }
}
