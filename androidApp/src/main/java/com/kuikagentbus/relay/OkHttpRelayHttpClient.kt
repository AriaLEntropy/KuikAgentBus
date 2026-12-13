package com.kuikagentbus.relay

import com.kuikagentbus.protocol.RelayHttpClient
import com.kuikagentbus.protocol.RelayHttpResponse
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** 协议升级用的最小 Relay HTTP：只发 JSON POST */
object OkHttpRelayHttpClient : RelayHttpClient {
    private val json = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    override suspend fun post(
        url: String,
        headers: Map<String, String>,
        body: String,
    ): RelayHttpResponse = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .apply { headers.forEach { (key, value) -> header(key, value) } }
            .post(body.toRequestBody(json))
            .build()
        client.newCall(request).execute().use { response ->
            RelayHttpResponse(response.code, response.body?.string().orEmpty())
        }
    }
}
