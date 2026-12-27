package app.dayiplayer.data

/**
 * Logos and posters loaded and failed, per server, for "Send logs": a list that shows only initials says nothing about
 * why. Kept apart from the diary, whose older lines make way for new ones. Only the server and the answer are kept.
 */
object PictureLog {
    private const val MAX = 40

    private class Server {
        var loaded = 0
        val failed = LinkedHashMap<String, Int>()
    }

    private val servers = LinkedHashMap<String, Server>()

    @Synchronized
    fun loaded(address: String) {
        server(address)?.let { it.loaded++ }
    }

    @Synchronized
    fun failed(address: String, why: String) {
        server(address)?.let { it.failed[why] = (it.failed[why] ?: 0) + 1 }
    }

    @Synchronized
    fun text(): String = servers.entries.joinToString("") { (name, s) ->
        "$name: ${s.loaded} loaded" + s.failed.entries.joinToString("") { ", ${it.value} failed (${it.key})" } + "\n"
    }.ifEmpty { "none asked for\n" }

    @Synchronized
    fun clear() = servers.clear()

    private fun server(address: String): Server? {
        val name = when {
            "://" in address && !address.startsWith("file:") ->
                address.substringBefore("://") + "://" + address.substringAfter("://").substringBefore('/').substringBefore('?').substringAfterLast('@')
            address.startsWith("/") && !address.startsWith("//") || address.startsWith("file:") -> "files on this device"
            else -> "addresses without http://"
        }
        return servers[name] ?: if (servers.size < MAX) Server().also { servers[name] = it } else null
    }
}
