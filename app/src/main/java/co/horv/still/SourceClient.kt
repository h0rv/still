package co.horv.still

import okhttp3.Dns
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

internal fun Source.fetch(): String {
    val request = Request.Builder().url(requireNotNull(url)).header("Accept", "application/json").build()
    return client.newCall(request).execute().use { response ->
        require(response.isSuccessful)
        val input = requireNotNull(response.body).source()
        require(!input.request(512 * 1024L + 1))
        requireNotNull(render(input.readUtf8()))
    }
}
