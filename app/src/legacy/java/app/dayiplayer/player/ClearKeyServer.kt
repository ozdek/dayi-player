package app.dayiplayer.player

import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.drm.HttpMediaDrmCallback
import androidx.media3.exoplayer.drm.MediaDrmCallback
import app.dayiplayer.core.drm.Drm

// media3 1.8 (the legacy build): a key request answers with the bytes themselves, 1.9 wraps them in a Response.

/**
 * A ClearKey licence server read the way playlist players read one. Many answer with plain `kid:key` hex or
 * `{"kid":"key"}` rather than the JWK set Android's ClearKey takes, or accept only a GET; Android then said "the
 * protection couldn't be unlocked". The keys that come back, in any form [Drm.license] reads, go to Android as a JWK set.
 */
internal class ClearKeyServer(private val url: String, private val headers: Map<String, String>, private val http: DataSource.Factory) : MediaDrmCallback {
    private val post = HttpMediaDrmCallback(url, true, http).apply { headers.forEach { (k, v) -> setKeyRequestProperty(k, v) } }

    override fun executeProvisionRequest(uuid: java.util.UUID, request: androidx.media3.exoplayer.drm.ExoMediaDrm.ProvisionRequest) =
        post.executeProvisionRequest(uuid, request)

    override fun executeKeyRequest(uuid: java.util.UUID, request: androidx.media3.exoplayer.drm.ExoMediaDrm.KeyRequest): ByteArray {
        val posted = runCatching { post.executeKeyRequest(uuid, request) }.getOrNull()
        val body = posted?.takeIf { keysIn(it) != null } ?: runCatching { get() }.getOrNull() ?: posted ?: get()
        return keysIn(body)?.let { Drm.clearKeyResponse(it).toByteArray() } ?: body
    }

    private fun keysIn(body: ByteArray) = Drm.license(String(body, Charsets.UTF_8).trim())?.clearKeys?.takeIf { it.isNotEmpty() }

    private fun get(): ByteArray {
        val spec = androidx.media3.datasource.DataSpec.Builder().setUri(url).setHttpRequestHeaders(headers).build()
        val source = http.createDataSource()
        return try {
            source.open(spec)
            androidx.media3.datasource.DataSourceUtil.readToEnd(source)
        } catch (e: java.io.IOException) {
            throw androidx.media3.exoplayer.drm.MediaDrmCallbackException(spec, android.net.Uri.parse(url), emptyMap(), 0, e)
        } finally {
            source.close()
        }
    }
}
