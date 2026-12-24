package app.dayiplayer.data.sync

import android.os.Build
import app.dayiplayer.BuildConfig
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.net.Inet4Address
import java.net.InetAddress
import javax.net.ssl.SSLException
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

object HttpClients {

    val defaultUserAgent: String =
        "${app.dayiplayer.APP_PLAIN_NAME}/${BuildConfig.VERSION_NAME} (Linux; Android ${Build.VERSION.RELEASE}) ExoPlayerLib/1.11.1"

    /**
     * One shared client (one connection pool) for playlists, guides, logos and streams.
     * Follows http↔https redirects, which IPTV providers and CDNs use heavily.
     */
    fun create(userAgent: String = defaultUserAgent): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .dns(Ipv4FirstDns())
        .cookieJar(SessionCookies())
        .addInterceptor { chain ->
            val req = withUrlLogin(chain.request())
            chain.proceed(if (req.header("User-Agent") == null) req.newBuilder().header("User-Agent", userAgent).build() else req)
        }
        .build()

    /**
     * Upstream #193 (a Tvheadend link "http://user:pass@host:9981/playlist/auth/channels"): OkHttp doesn't send the login
     * in the address, and the server answered 401. It goes as HTTP Basic login, as browsers send it, and leaves the
     * address. A request that already carries its own login keeps it.
     */
    internal fun withUrlLogin(req: Request): Request {
        val url = req.url
        if (url.username.isEmpty() || req.header("Authorization") != null) return req
        return req.newBuilder()
            .url(url.newBuilder().username("").password("").build())
            .header("Authorization", okhttp3.Credentials.basic(url.username, url.password))
            .build()
    }
}

/**
 * Lists IPv4 addresses before IPv6 ones. Networks with half-working IPv6 (and the Android emulator)
 * accept IPv6 connections that never deliver data, which stalls logos and streams; IPv6 stays as the
 * fallback when a host has no IPv4 address or IPv4 fails.
 */
class Ipv4FirstDns(private val delegate: Dns = Dns.SYSTEM) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val (v4, other) = delegate.lookup(hostname).partition { it is Inet4Address }
        return v4 + other
    }
}

/**
 * The cookies servers set, sent back to them until Dayi Player closes, as browsers and other players do: some providers set
 * a session cookie on one request (a playlist, an "activate" channel) and refuse the streams without it. Memory only.
 */
class SessionCookies : okhttp3.CookieJar {
    // Many connections at once: a CopyOnWriteArrayList's removeAll {} from two of them closed Tiviate (report #249).
    private val jar = ArrayList<okhttp3.Cookie>()

    @Synchronized
    override fun saveFromResponse(url: okhttp3.HttpUrl, cookies: List<okhttp3.Cookie>) {
        for (c in cookies) {
            jar.removeAll { it.name == c.name && it.domain == c.domain && it.path == c.path }
            if (c.expiresAt > System.currentTimeMillis()) jar += c
        }
    }

    @Synchronized
    override fun loadForRequest(url: okhttp3.HttpUrl): List<okhttp3.Cookie> {
        val now = System.currentTimeMillis()
        jar.removeAll { it.expiresAt <= now }
        return jar.filter { it.matches(url) }
    }
}

/** A sync failure with a message suitable to show the user. */
class SyncException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Executes a GET and returns the open response; throws [SyncException] for non-2xx statuses.
 * Some panels answer a plain-http port (e.g. :8080) with a redirect to https on that same port, which
 * speaks no TLS ("unable to parse tls packet header"). When a TLS handshake fails, the request is
 * retried by following redirects by hand and keeping those hops on plain http.
 */
internal fun OkHttpClient.getOrThrow(url: String, userAgent: String?, what: String): Response {
    fun build(u: HttpUrl) = Request.Builder().url(u).apply { if (!userAgent.isNullOrBlank()) header("User-Agent", userAgent) }.build()
    val response = try {
        try {
            newCall(build(url.toHttpUrl())).execute()
        } catch (e: SSLException) {
            if (!url.startsWith("http://", ignoreCase = true)) throw e
            executeKeepingHttp(url.toHttpUrl(), ::build)
        }
    } catch (e: IOException) {
        throw SyncException("$what download failed: ${e.message ?: e.javaClass.simpleName}", e)
    }
    if (!response.isSuccessful) {
        response.close()
        throw SyncException("$what download failed: HTTP ${response.code}")
    }
    return response
}

/** Follows redirects manually, downgrading https hops back to http so a non-TLS port keeps working. */
internal fun OkHttpClient.executeKeepingHttp(start: HttpUrl, build: (HttpUrl) -> Request): Response {
    val client = newBuilder().followRedirects(false).followSslRedirects(false).build()
    var current = start
    repeat(10) {
        val response = client.newCall(build(current)).execute()
        val location = response.header("Location")
        if (response.code !in 301..308 || response.code == 304 || location == null) return response
        val next = response.request.url.resolve(location) ?: return response
        response.close()
        current = if (next.isHttps) next.newBuilder().scheme("http").build() else next
    }
    throw IOException("Too many redirects")
}
