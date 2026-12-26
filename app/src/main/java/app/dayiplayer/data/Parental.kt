package app.dayiplayer.data

import app.dayiplayer.data.db.ChannelEntity
import java.security.MessageDigest

/** Parental control: a 4-digit PIN that locks chosen channels, groups and the settings. */
object Parental {
    const val PIN_LENGTH = 4

    /** What is stored instead of the PIN itself. */
    fun hash(pin: String): String =
        MessageDigest.getInstance("SHA-256").digest("dayiplayer-pin:$pin".toByteArray()).joinToString("") { String.format(java.util.Locale.ROOT, "%02x", it) }

    fun matches(settings: AppSettings, pin: String): Boolean = settings.pinHash != null && settings.pinHash == hash(pin)

    /** The recovery word as stored; case and spaces around it don't matter. */
    fun recoveryHash(word: String): String =
        MessageDigest.getInstance("SHA-256").digest("dayiplayer-recovery:${word.trim().lowercase()}".toByteArray()).joinToString("") { String.format(java.util.Locale.ROOT, "%02x", it) }

    /** "Forgot PIN?": the word set in Settings → Parental control. */
    fun recovers(settings: AppSettings, word: String): Boolean = settings.pinRecoveryHash != null && word.isNotBlank() && settings.pinRecoveryHash == recoveryHash(word)

    /** Wrong PINs in a row are counted for every PIN pad in the app. */
    val guard = PinGuard()

    fun channelKey(channel: ChannelEntity) = "${channel.playlistId}:${channel.stableKey}"
    fun groupKey(playlistId: Long, group: String) = "$playlistId|$group"

    /** A Movies & Series group (Reddit, WillingObscurity); "pid#…" never equals a channel group's "pid|…". */
    fun libraryGroupKey(playlistId: Long, series: Boolean, group: String?) = "$playlistId#${if (series) "series" else "movies"}|${group.orEmpty()}"

    /** A PIN is set and an age limit chosen: films and series only start from their page, which knows the rating. */
    fun ageGated(settings: AppSettings) = settings.pinHash != null && settings.pin.ageLimit > 0

    /** [rating] (TMDB's) is one the age limit asks the PIN for. */
    fun ageLocked(settings: AppSettings, rating: String?): Boolean {
        if (!ageGated(settings)) return false
        val age = app.dayiplayer.core.meta.Certification.age(rating) ?: return false
        return age >= settings.pin.ageLimit
    }

    /** The whole playlist is locked (and a PIN is set). */
    fun playlistLocked(settings: AppSettings, playlistId: Long): Boolean = settings.pinHash != null && playlistId.toString() in settings.pin.lockedPlaylists

    /** A film or series of a locked playlist or group (and a PIN is set): its details and playing ask for the PIN. */
    fun libraryLocked(settings: AppSettings, playlistId: Long, series: Boolean, group: String?): Boolean =
        settings.pinHash != null && (playlistLocked(settings, playlistId) || libraryGroupKey(playlistId, series, group) in settings.lockedGroups)

    /** The channel, its group or its playlist is locked (and a PIN is set). */
    fun locked(settings: AppSettings, channel: ChannelEntity): Boolean {
        if (settings.pinHash == null) return false
        return playlistLocked(settings, channel.playlistId) || channelKey(channel) in settings.lockedChannels ||
            (channel.groupName != null && groupKey(channel.playlistId, channel.groupName) in settings.lockedGroups)
    }
}

/** After [MAX_TRIES] wrong PINs in a row the PIN pad waits [PAUSE_MS] before it takes digits again. */
class PinGuard(private val clock: () -> Long = System::currentTimeMillis) {
    private var failures = 0
    private var blockedUntil = 0L

    /** How long the pad still has to wait; 0 = it takes digits. */
    fun waitMs(): Long = (blockedUntil - clock()).coerceAtLeast(0)

    fun onResult(ok: Boolean) {
        if (ok) { failures = 0; return }
        if (++failures >= MAX_TRIES) { failures = 0; blockedUntil = clock() + PAUSE_MS }
    }

    companion object {
        const val MAX_TRIES = 5
        const val PAUSE_MS = 60_000L
    }
}
