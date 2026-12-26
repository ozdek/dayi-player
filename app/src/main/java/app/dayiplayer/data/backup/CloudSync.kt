package app.dayiplayer.data.backup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** The code that pairs devices ("ABCD-EFGH-JKMN-PQRS"): 80 random bits, all a device needs to find and read the setup. */
object SyncCode {
    /** No I, L, O or U: read aloud and typed with a remote, they are taken for others. */
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    const val LENGTH = 16
    /** The one-time code that adds a device ([CloudLinks]). */
    const val LINK_LENGTH = 10

    fun new(random: SecureRandom = SecureRandom(), length: Int = LENGTH): String = String(CharArray(length) { ALPHABET[random.nextInt(ALPHABET.length)] })

    /** What was typed, as far as it can be part of a code: case, spaces and dashes don't matter, look-alikes are taken as meant. */
    fun clean(typed: String, length: Int = LENGTH): String = typed.uppercase(java.util.Locale.ROOT)
        .map { when (it) { 'O' -> '0'; 'I', 'L', 'İ' -> '1'; 'U' -> 'V'; else -> it } }
        .filter { it in ALPHABET }.take(length).joinToString("")

    fun shown(code: String): String = code.chunked(if (code.length == LINK_LENGTH) 5 else 4).joinToString("-")

    /** A whole pairing code or a whole one-time code. */
    fun complete(code: String) = code.length == LENGTH || code.length == LINK_LENGTH

    /** The link in the QR code. The code is after the #: a browser keeps that to itself. */
    fun link(server: String, code: String) = "$server/pair#$code"

    /** Server (null: the app's own) and code of "dayiplayer://sync?server=…&code=…", which the page behind [link] opens. */
    fun parse(link: String?): Pair<String?, String>? {
        val uri = runCatching { java.net.URI(link ?: return null) }.getOrNull() ?: return null
        if (uri.scheme != "dayiplayer" || uri.host != "sync") return null
        val query = uri.rawQuery.orEmpty().split('&').associate {
            it.substringBefore('=') to runCatching { java.net.URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") }.getOrDefault("")
        }
        val code = clean(query["code"].orEmpty()).takeIf(::complete) ?: return null
        return query["server"]?.let(::server)?.takeIf { it != CloudStore.SERVER } to code
    }

    /** A server's address as typed, "https://" added when it has none; null when it can't be one. */
    fun server(typed: String): String? {
        val t = typed.trim().trimEnd('/').ifEmpty { return null }
        return (if ("://" in t) t else "https://$t").toHttpUrlOrNull()?.toString()?.trimEnd('/')
    }
}

/**
 * The sync server (sync-relay/ in the repository; ours, or one the viewer runs). It gets the setup compressed and
 * encrypted (AES-256-GCM), under a name and with a secret that say nothing about the code: all three come from the
 * code, which stays on the devices.
 */
class CloudStore(
    private val http: OkHttpClient, server: String, code: String,
    /** This device synced here before: nothing there now means it was deleted, not that it is the first. */
    private val known: suspend (storeId: String) -> Boolean = { false },
    /** This device as the others' list shows it; null leaves the list alone. */
    private val me: () -> CloudDevice? = { null },
) : SyncStore {
    /** 80 random bits can't be tried out, so one HMAC per use is enough; there is no password here to stretch. */
    private val keys = CodeKeys(code.toByteArray(), "dayiplayer-sync-1")
    private val url = "$server/v1/box/${keys.name}"
    override val id = "cloud:" + SyncEngine.sha256(url)

    /** The setup read or written last and its version: unchanged, the server only says so. */
    private var version: String? = null
    private var last: String? = null

    private fun request() = Request.Builder().url(url).header("Authorization", "Bearer ${keys.secret}")

    private suspend fun <T> call(request: Request, use: (okhttp3.Response) -> T): T = withContext(Dispatchers.IO) { http.newCall(request).execute().use(use) }

    /** The devices listed in the setup read or written last; null before that. */
    private var list: CloudDevices? = null
    val devices: List<CloudDevice> get() = list?.listed.orEmpty()

    override suspend fun read(): String? {
        val setup = fetch() ?: if (known(id)) throw SyncGone() else return null
        if (me()?.id in list?.removed.orEmpty()) throw SyncRemoved()
        return setup
    }

    private suspend fun fetch(): String? = call(request().apply { if (last != null) version?.let { header("If-None-Match", it) } }.build()) { r ->
        when {
            r.code == 304 -> last
            r.code == 404 && r.header("Content-Type").orEmpty().startsWith("application/json") -> { forget(); null }
            !r.isSuccessful -> throw IOException("HTTP ${r.code}")
            else -> keys.open(r.body?.bytes() ?: ByteArray(0)).also { last = it; list = CloudDevices.of(it); version = r.header("ETag") ?: throw IOException("No version from the server") }
        }
    }

    override suspend fun write(json: String) {
        val devices = CloudDevices.of(json)
        val me = me()
        if (me == null) put(json, devices) else devices.with(me).let { put(it.into(json), it) }
    }

    /** Puts this device on the list, or its time there right (once a day), when the sync itself had nothing to send. */
    suspend fun checkIn() {
        val setup = last ?: return
        val now = list ?: return
        me()?.takeIf(now::needs)?.let { me -> now.with(me).let { put(it.into(setup), it) } }
    }

    /** Takes the device [device] off the list; [forGood]: it stops syncing. */
    suspend fun remove(device: String, forGood: Boolean) = change { it.without(device, forGood) }

    /** Calls the device [device] [given] in the list, on all devices; null: what it calls itself. */
    suspend fun rename(device: String, given: String?) = change { it.renamed(device, given) }

    /** Changes the list on the server, also when another device writes there meanwhile. */
    private suspend fun change(how: (CloudDevices) -> CloudDevices) {
        var tries = 0
        while (true) {
            val setup = read() ?: return
            try { return how(CloudDevices.of(setup)).let { put(it.into(setup), it) } } catch (e: SyncStoreChanged) { if (++tries >= 4) throw e }
        }
    }

    private fun forget() { version = null; last = null; list = null }

    /** [devices]: the list in [json]. */
    private suspend fun put(json: String, devices: CloudDevices) {
        val put = request().put(keys.seal(json).toRequestBody(BYTES)).apply { version?.let { header("If-Match", it) } ?: header("If-None-Match", "*") }.build()
        call(put) { r ->
            if (r.code == 412) { forget(); throw SyncStoreChanged() }
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            version = r.header("ETag"); last = json.takeIf { version != null }; list = devices
        }
    }

    /** The setup is gone from the server; the devices keep theirs. */
    suspend fun delete() = call(request().delete().build()) { r -> if (!r.isSuccessful) throw IOException("HTTP ${r.code}"); forget() }

    companion object {
        /** Deployed from sync-relay/ by .github/workflows/deploy-sync.yml. */
        const val SERVER = "https://dayiplayer-sync.santiyeci.workers.dev"
        private val BYTES = "application/octet-stream".toMediaType()
    }
}

/**
 * What a code gives: where its content is kept ([name]), the [secret] that opens that place, and the key the content is
 * compressed and encrypted with (AES-256-GCM). The server gets the first two, which say nothing about the third.
 */
internal class CodeKeys(private val code: ByteArray, private val purpose: String) {
    val name = derive("id").hex()
    val secret = derive("auth").hex()
    private val key = SecretKeySpec(derive("key"), "AES")

    fun seal(json: String): ByteArray {
        val plain = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(json.toByteArray(Charsets.UTF_8)) } }.toByteArray()
        val iv = ByteArray(IV).also(SecureRandom()::nextBytes)
        return byteArrayOf(FORMAT) + iv + cipher(Cipher.ENCRYPT_MODE, iv).doFinal(plain)
    }

    fun open(sealed: ByteArray): String {
        if (sealed.size <= 1 + IV || sealed[0] != FORMAT) throw IOException("Not a setup this version can read")
        val plain = try {
            cipher(Cipher.DECRYPT_MODE, sealed.copyOfRange(1, 1 + IV)).doFinal(sealed, 1 + IV, sealed.size - 1 - IV)
        } catch (e: java.security.GeneralSecurityException) {
            throw IOException("The setup on the server is damaged", e)
        }
        return GZIPInputStream(ByteArrayInputStream(plain)).use { it.readBytes().toString(Charsets.UTF_8) }
    }

    /** Bound to its place: the server can't pass off another box's content. */
    private fun cipher(mode: Int, iv: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, key, GCMParameterSpec(128, iv)); updateAAD(name.toByteArray()) }

    private fun derive(use: String): ByteArray =
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(code, "HmacSHA256")) }.doFinal("$purpose:$use".toByteArray())

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

    private companion object {
        const val FORMAT: Byte = 1
        const val IV = 12
    }
}
