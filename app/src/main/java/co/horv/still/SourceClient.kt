package co.horv.still

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import okhttp3.Dns
import java.io.IOException
import kotlin.coroutines.resume
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

internal fun publicAddress(ip: InetAddress): Boolean {
    if (ip.isAnyLocalAddress || ip.isLoopbackAddress || ip.isLinkLocalAddress || ip.isSiteLocalAddress || ip.isMulticastAddress) return false
    val bytes = ip.address.map { it.toInt() and 255 }
    if (bytes.size == 16) return bytes[0] in 0x20..0x3f && bytes.take(2) != listOf(0x20, 0x02)
    return bytes[0] in 1..223 && !(bytes[0] == 100 && bytes[1] in 64..127) &&
        !(bytes[0] == 198 && bytes[1] in 18..19) && !(bytes[0] == 192 && bytes[1] == 0)
}

// Filter the addresses used by the connection itself, not a separate DNS preflight.
private val client by lazy {
    OkHttpClient.Builder().dns(object : Dns {
        override fun lookup(hostname: String): List<InetAddress> = Dns.SYSTEM.lookup(hostname)
            .filter(::publicAddress).ifEmpty { throw UnknownHostException("No public address") }
    }).followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .callTimeout(10, TimeUnit.SECONDS).build()
}

internal data class FeedResponse(val text: String?, val error: String = "", val retryable: Boolean = false)

// A group adds several teams at once. Avoid sending a burst of requests to sprts.
private val scheduleQueue = Semaphore(1)

internal suspend fun Source.fetch(hideOffseason: Boolean, use24: Boolean = true): FeedResponse {
    val endpoint = requireNotNull(url)
    val response = if (endpoint.startsWith("https://sprts.horv.co/")) {
        val first = scheduleQueue.withPermit { requestJson(endpoint) }
        if (first.retryable) {
            delay(1200)
            scheduleQueue.withPermit { requestJson(endpoint) }
        } else first
    } else requestJson(endpoint)
    val body = response.text ?: return response
    return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        val text = runCatching {
            if (isTeam || nextGame) teamReading(body, hideOffseason, use24 = use24, nextOnly = nextGame)
            else render(body, use24 = use24)
        }.getOrNull()
        FeedResponse(text?.take(128), if (text == null) "No data" else "")
    }
}

internal suspend fun fetchPublicJson(url: String): String? = requestJson(url).text

private suspend fun requestJson(url: String): FeedResponse {
    val request = Request.Builder().url(url).header("Accept", "application/json").build()
    require(request.isHttps && request.url.port == 443 && request.url.username.isEmpty() && request.url.password.isEmpty())
    return suspendCancellableCoroutine { result ->
        val call = client.newCall(request)
        result.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = result.resume(FeedResponse(null, "Check network"))

            override fun onResponse(call: Call, response: Response) {
                val text = runCatching {
                    response.use {
                        if (!it.isSuccessful) return@use FeedResponse(null, "Server ${it.code}", it.code in 500..504)
                        val input = requireNotNull(it.body).source()
                        require(!input.request(512 * 1024L + 1))
                        FeedResponse(input.readUtf8())
                    }
                }.getOrElse { FeedResponse(null, "No data") }
                result.resume(text)
            }
        })
    }
}
