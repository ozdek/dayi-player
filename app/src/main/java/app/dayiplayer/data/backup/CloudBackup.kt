package app.dayiplayer.data.backup

import android.net.Uri
import app.dayiplayer.data.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * A backup kept on our server for six hours (Settings → Backup → Cloud backup), for the viewer's other devices to restore
 * with a code. Encrypted here with a key made from the code, which stays off the server, as sync does ([CloudStore]).
 * Always our server, also for viewers who sync through their own.
 */
class CloudBackup(private val http: OkHttpClient, private val server: String = CloudStore.SERVER) {

    /** Puts [json] on the server; returns the new code that opens it. */
    suspend fun save(json: String): String = withContext(Dispatchers.Default) {
        val code = SyncCode.new(length = CODE_LENGTH)
        val keys = keys(code)
        call(request(keys).put(keys.seal(json).toRequestBody("application/octet-stream".toMediaType())).header("If-None-Match", "*").build()) { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
        }
        code
    }

    /** The backup [code] opens; throws [NoCloudBackup] when there is none (any more). */
    suspend fun load(code: String): String = withContext(Dispatchers.Default) {
        val keys = keys(code)
        call(request(keys).build()) { r ->
            when {
                r.code == 404 && r.header("Content-Type").orEmpty().startsWith("application/json") -> throw NoCloudBackup()
                !r.isSuccessful -> throw IOException("HTTP ${r.code}")
                else -> keys.open(r.body?.bytes() ?: ByteArray(0))
            }
        }
    }

    suspend fun delete(code: String): Unit = withContext(Dispatchers.Default) {
        call(request(keys(code)).delete().build()) { r -> if (!r.isSuccessful) throw IOException("HTTP ${r.code}") }
    }

    private fun request(keys: CodeKeys) = Request.Builder().url("$server/v1/backup/${keys.name}").header("Authorization", "Bearer ${keys.secret}")

    private suspend fun <T> call(request: Request, use: (okhttp3.Response) -> T): T = withContext(Dispatchers.IO) { http.newCall(request).execute().use(use) }

    companion object {
        /** Shorter than sync's code, as it is typed with a remote; [keys] makes up for it. */
        const val CODE_LENGTH = 12
        /** How long the server keeps a backup: BACKUP_MS in sync-relay/src/box.js. */
        const val KEEP_MS = 6 * 3_600_000L

        /** 60 random bits, stretched so that trying codes out on what the server keeps is as hopeless as with sync's 80. */
        private fun keys(code: String): CodeKeys {
            val spec = PBEKeySpec(code.toCharArray(), "dayiplayer-backup-1".toByteArray(), 100_000, 160)
            return CodeKeys(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded, "dayiplayer-backup-1")
        }

        /** The link in the QR code: a page with the code (after the #, which a browser keeps to itself) and a button to the app. */
        fun link(code: String) = "${CloudStore.SERVER}/restore#$code"

        /** Stands for the backup where a backup file's address would ([app.dayiplayer.AppGraph.restoreRequest]). */
        fun uri(code: String): Uri = Uri.parse("dayiplayer://backup?code=$code")

        /** The code in "dayiplayer://backup?code=…", which the page behind [link] opens too. */
        fun codeIn(uri: Uri?): String? {
            if (uri?.scheme != "dayiplayer" || uri.host != "backup") return null
            return SyncCode.clean(uri.getQueryParameter("code").orEmpty(), CODE_LENGTH).takeIf { it.length == CODE_LENGTH }
        }

        /** The code of the backup this device made, while the server still has it. A clock set back doesn't bring one back for long. */
        fun current(s: AppSettings, nowMs: Long = System.currentTimeMillis()): String? =
            s.cloudBackupCode?.takeIf { s.cloudBackupUntil - nowMs in 1..KEEP_MS }
    }
}

/** No backup for this code: mistyped, deleted, or its six hours are over. */
class NoCloudBackup : IOException("No backup for this code")
