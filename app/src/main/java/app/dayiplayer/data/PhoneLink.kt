package app.dayiplayer.data

import app.dayiplayer.ui.I18n
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * "Easier with your phone": while a screen shows it, the TV serves a small page on the home network. The phone
 * opens it (QR code or address), and with the 4-digit code shown on the TV sends a playlist (login, link or M3U
 * file) or API keys, or (ORGANISE) organises the channels through [onAsk], whose answer goes back as JSON.
 * Only the right code is accepted; after [MAX_WRONG] wrong ones the TV shows a new code, and after [MAX_TOTAL_WRONG]
 * the page stays shut for a while. The server listens only on the TV's own Wi-Fi or Ethernet address, takes a few
 * connections at a time, and accepts changes only with a header that another website's page cannot send
 * ([GUARD_HEADER]; the SYNC form is left as it was so that older versions on the network can still sync).
 */
class PhoneLink(
    private val form: Form,
    private val onAsk: ((Map<String, String>) -> String)? = null,
    /** For [Form.TEXT]: what the single box on the phone's page is called and whether it hides what is typed. */
    private val text: TextField = TextField(),
    /** When given, the system's own idea of the active network is asked first (see [localAddress]). */
    private val context: android.content.Context? = null,
    private val onReceive: (Map<String, String>) -> Unit,
) {
    /** SYNC: another device on the Wi-Fi syncs with this one (Settings → Sync); it has no page of its own. */
    enum class Form { PLAYLIST, KEYS, OPENSUBTITLES, SCENERY_KEYS, DRIVE_KEY, WEBDAV, GUIDE_LINK, UDP_PROXY, USER_AGENT, ORGANISE, SYNC, TEXT, ASK, BACKGROUND }

    /** The one box of a [Form.TEXT] page: [label] above it, [secret] for a password or key, [hint] as its placeholder. */
    data class TextField(val label: String = "", val secret: Boolean = false, val hint: String = "")

    /** SYNC keeps the 4-digit code and plain posts that older versions of the app send. */
    private val legacy = form == Form.SYNC

    private val random = SecureRandom()
    private val _code = MutableStateFlow(newCode())
    val code: StateFlow<String> = _code
    @Volatile var port = 0
        private set
    @Volatile private var server: ServerSocket? = null
    private val wrong = AtomicInteger()
    private val totalWrong = AtomicInteger()
    @Volatile private var lockedUntil = 0L
    private val busy = AtomicInteger()

    /**
     * Starts listening (first free port of 8765–8775) on [host], by default the TV's Wi-Fi or Ethernet address, so a VPN
     * or hotspot side of the TV never answers; on every interface only when the TV has no such address. False when no
     * port is free.
     */
    fun start(host: String? = localAddress(context)): Boolean {
        if (server != null) return true
        val at = host?.let { runCatching { InetAddress.getByName(it) }.getOrNull() }
        val ss = (8765..8775).firstNotNullOfOrNull { p -> runCatching { ServerSocket(p, 8, at) }.getOrNull() } ?: return false
        server = ss
        port = ss.localPort
        thread(name = "phone-link", isDaemon = true) {
            while (!ss.isClosed) {
                val socket = runCatching { ss.accept() }.getOrNull() ?: break
                if (busy.incrementAndGet() > MAX_CONNECTIONS) {
                    busy.decrementAndGet()
                    runCatching { socket.close() }
                    continue
                }
                thread(isDaemon = true) { runCatching { socket.use { handle(it) } }; busy.decrementAndGet() }
            }
        }
        return true
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
    }

    /** "http://192.168.1.9:8765", or null when the TV isn't on a network. */
    fun address(): String? = localAddress(context)?.let { "http://$it:$port" }

    /** The address with the code, for the QR code (scanning fills the code in). */
    fun link(): String? = address()?.let { "$it/?code=${code.value}" }

    private fun newCode() =
        if (legacy) "%04d".format(random.nextInt(10_000)) else String(CharArray(CODE_LENGTH) { CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)] })

    private fun sameCode(sent: String) =
        MessageDigest.isEqual(sent.trim().uppercase().toByteArray(), code.value.uppercase().toByteArray())

    private fun handle(socket: Socket) {
        socket.soTimeout = 20_000
        val input = BufferedInputStream(socket.getInputStream())
        val out = socket.getOutputStream()
        val request = readLine(input)?.split(' ') ?: return
        val method = request.getOrNull(0).orEmpty()
        val path = request.getOrNull(1).orEmpty().substringBefore('?')
        var length = 0
        var guarded = false
        var headers = 0
        while (true) {
            val line = readLine(input) ?: return
            if (line.isEmpty()) break
            if (++headers > MAX_HEADERS) return
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val name = line.substring(0, colon).trim()
            if (name.equals("Content-Length", ignoreCase = true)) length = line.substring(colon + 1).trim().toIntOrNull() ?: 0
            if (name.equals(GUARD_HEADER, ignoreCase = true)) guarded = true
        }
        if (System.currentTimeMillis() < lockedUntil) return respond(out, 429, "text/plain; charset=utf-8", "Try again later")
        when {
            method == "GET" && path == "/" -> respond(out, 200, "text/html; charset=utf-8", when (form) { Form.ORGANISE -> organiserPage(); Form.ASK -> askPage(); else -> page() })
            method == "POST" && (path == "/send" || (path == "/api" && onAsk != null)) -> {
                // A page on another website can post here from the phone's browser, but cannot add a custom header.
                if (!legacy && !guarded) return respond(out, 403, JSON, """{"ok":false}""")
                if (length !in 0..MAX_BODY) return respond(out, 413, JSON, """{"ok":false}""")
                val body = ByteArray(length)
                var read = 0
                while (read < length) {
                    val n = input.read(body, read, length - read)
                    if (n < 0) break
                    read += n
                }
                val fields = parseForm(String(body, 0, read, Charsets.UTF_8))
                if (!sameCode(fields["code"].orEmpty())) {
                    if (wrong.incrementAndGet() >= MAX_WRONG) { wrong.set(0); _code.value = newCode() }
                    if (totalWrong.incrementAndGet() >= MAX_TOTAL_WRONG) { totalWrong.set(0); lockedUntil = System.currentTimeMillis() + LOCK_MS }
                    return respond(out, 403, JSON, """{"ok":false}""")
                }
                wrong.set(0)
                if (path == "/api") {
                    val answer = runCatching { onAsk!!.invoke(fields - "code") }.getOrElse { """{"error":"failed"}""" }
                    return respond(out, 200, JSON, answer)
                }
                onReceive(fields - "code")
                respond(out, 200, JSON, """{"ok":true}""")
            }
            else -> respond(out, 404, "text/plain; charset=utf-8", "Not found")
        }
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (sb.length < 8_192) {
            val c = input.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(c.toChar())
        }
        return null
    }

    private fun respond(out: OutputStream, status: Int, type: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val reason = when (status) { 200 -> "OK"; 403 -> "Forbidden"; 404 -> "Not Found"; 429 -> "Too Many Requests"; else -> "Error" }
        out.write("HTTP/1.1 $status $reason\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n".toByteArray())
        out.write(bytes)
        out.flush()
    }

    /** The phone's page, in the app's language: the code, then the playlist (or keys) fields, then Send. */
    private fun page(): String {
        fun h(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        fun js(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("<", "\\u003c").replace(">", "\\u003e") + "\""
        fun field(label: String, name: String, type: String = "text", hint: String = "") =
            """<label for="$name">${h(label)}</label><input id="$name" name="$name" type="$type" placeholder="${h(hint)}" autocomplete="off" autocapitalize="off" spellcheck="false">"""
        val fields = when (form) {
            Form.PLAYLIST -> """
                <div class="tabs" role="radiogroup">
                  <label><input type="radio" name="type" value="xtream" checked><span>${h(t("Xtream Codes"))}</span></label>
                  <label><input type="radio" name="type" value="m3u"><span>${h(t("M3U link"))}</span></label>
                  <label><input type="radio" name="type" value="file"><span>${h(t("M3U file"))}</span></label>
                  <label><input type="radio" name="type" value="stalker"><span>${h(t("Stalker portal"))}</span></label>
                </div>
                <div id="xtream">${field(t("Server"), "server", "url", "http://provider.example:8080")}${field(t("Username"), "username")}${field(t("Password"), "password", "password")}</div>
                <div id="m3u" class="hide">${field(t("Playlist address"), "url", "url", "http://…/playlist.m3u")}</div>
                <div id="file" class="hide"><label for="m3ufile">${h(t("M3U file"))}</label><input id="m3ufile" type="file" accept=".m3u,.m3u8,.txt"></div>
                <div id="stalker" class="hide">${field(t("Portal address"), "portal", "url", "http://portal.example/c/")}${field(t("MAC address"), "mac", "text", "00:1A:79:12:34:56")}${field(t("Serial number (optional)"), "sn")}${field(t("Device ID (optional)"), "device_id")}</div>
                ${field(t("Name (optional)"), "name")}
            """
            Form.KEYS -> field("TMDB", "tmdb") + field("OMDb", "omdb") + (if (MetaEndpoints.openSubtitlesAppKey.isEmpty()) field("OpenSubtitles", "opensubtitles") else "") + field(t("AI key"), "ai") + field(t("Trakt client ID"), "trakt_id") + field(t("Simkl client ID"), "simkl_id")
            Form.OPENSUBTITLES -> (if (MetaEndpoints.openSubtitlesAppKey.isEmpty()) field(t("API key"), "key") else "") + field(t("Username"), "username") + field(t("Password"), "password", "password")
            Form.SCENERY_KEYS -> field("Pixabay API", "pixabay") + field("Pexels API", "pexels")
            Form.DRIVE_KEY -> field(t("Client ID"), "client_id") + field(t("Client secret"), "client_secret")
            Form.WEBDAV -> field(t("Folder address"), "url", "url", "https://cloud.example.com/remote.php/dav/files/you/Dayı Player") + field(t("Username"), "username") + field(t("Password"), "password", "password")
            Form.GUIDE_LINK -> field(t("Add a guide link"), "value", "url", "http://…/guide.xml.gz")
            Form.UDP_PROXY -> field(t("UDP proxy (optional)"), "value", "text", "192.168.1.1:4022")
            Form.USER_AGENT -> field(t("Custom User-Agent"), "value")
            Form.TEXT -> field(text.label.ifEmpty { t("Text") }, "value", if (text.secret) "password" else "text", text.hint)
            // The page makes the photo smaller before it sends it: a phone's is 10 MB and more, a TV shows 2 million points of it.
            Form.BACKGROUND -> """
                <div class="tabs" role="radiogroup">
                  <label><input type="radio" name="type" value="photo" checked><span>${h(t("Photo"))}</span></label>
                  <label><input type="radio" name="type" value="paint"><span>${h(t("Colour"))}</span></label>
                </div>
                <div id="photo"><label for="photofile">${h(t("Photo"))}</label><input id="photofile" type="file" accept="image/*"><img id="preview" class="hide" alt=""></div>
                <div id="paint" class="hide"><label for="colour">${h(t("Colour"))}</label><input id="colour" name="colour" type="color" value="#1d3e9a"></div>
            """
            Form.ORGANISE, Form.SYNC, Form.ASK -> ""
        }
        val intro = when (form) {
            Form.PLAYLIST -> t("Send a playlist to your TV: your provider's login, a playlist link or an M3U file.")
            Form.TEXT -> t("Type it here with your phone's keyboard and send it to the TV.")
            Form.BACKGROUND -> t("Choose a photo or a colour for the background of Dayı Player on your TV.")
            else -> t("Send your API keys to your TV. Fields you leave empty stay as they are.")
        }
        return """<!doctype html><html lang="${h(I18n.current)}"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>${app.dayiplayer.APP_NAME}</title><style>
:root{color-scheme:dark}body{margin:0;font-family:system-ui,-apple-system,Roboto,sans-serif;background:#0b1220;color:#e8eef7}
main{max-width:520px;margin:0 auto;padding:28px 16px 48px}h1{font-size:24px;margin:0 0 6px}p{color:#9fb0c6;margin:0 0 18px;line-height:1.5}
label{display:block;font-size:14px;color:#9fb0c6;margin:16px 0 6px}
input{width:100%;box-sizing:border-box;padding:13px;border-radius:10px;border:1px solid #2a3a52;background:#121c2e;color:#e8eef7;font-size:16px}
input:focus{outline:2px solid #3fd0e0;border-color:transparent}#code{font-size:24px;letter-spacing:6px;max-width:200px;text-transform:uppercase}
.tabs{display:flex;gap:8px;margin-top:20px;flex-wrap:wrap}.tabs label{margin:0;padding:10px 14px;border-radius:999px;background:#121c2e;border:1px solid #2a3a52;color:#e8eef7}
.tabs input{position:absolute;opacity:0;width:1px}.tabs label:has(input:checked){border-color:#3fd0e0;color:#3fd0e0}
button{margin-top:24px;width:100%;padding:15px;border:0;border-radius:12px;background:#3fd0e0;color:#08131f;font-size:17px;font-weight:600}
#status{margin-top:16px;min-height:24px;line-height:1.5}#preview{max-width:100%;max-height:45vh;margin-top:12px;border-radius:12px}input[type=color]{height:64px;padding:6px}.hide{display:none}
</style></head><body><main><h1>${app.dayiplayer.APP_NAME}</h1><p>${h(intro)}</p>
<form id="f">${field(t("Code shown on the TV"), "code", "text")}$fields
<button type="submit">${h(t("Send to the TV"))}</button><div id="status" role="status"></div></form></main>
<script>
const $ = id => document.getElementById(id);
const q = new URLSearchParams(location.search); if (q.get('code')) $('code').value = q.get('code');
$('code').setAttribute('maxlength', '$CODE_LENGTH'); $('code').setAttribute('autocapitalize', 'characters');
const kinds = [...document.querySelectorAll('input[name=type]')];
kinds.forEach(r => r.addEventListener('change', () => { for (const k of kinds) $(k.value).classList.toggle('hide', k !== r); }));
function smaller(img) {
  const s = Math.min(1, 1920 / Math.max(img.naturalWidth, img.naturalHeight)), c = document.createElement('canvas');
  c.width = Math.max(1, Math.round(img.naturalWidth * s)); c.height = Math.max(1, Math.round(img.naturalHeight * s));
  c.getContext('2d').drawImage(img, 0, 0, c.width, c.height);
  return c.toDataURL('image/jpeg', 0.88);
}
if ($('photofile')) $('photofile').addEventListener('change', () => {
  const file = $('photofile').files[0]; $('status').textContent = '';
  $('preview').classList.toggle('hide', !file); if (file) $('preview').src = URL.createObjectURL(file);
});
$('f').addEventListener('submit', async e => {
  e.preventDefault();
  const status = $('status');
  const data = new URLSearchParams(new FormData(e.target));
  if (data.get('type') === 'file') {
    const file = $('m3ufile').files[0];
    if (!file) { status.textContent = ${js(t("Choose an M3U file first."))}; return; }
    data.set('m3u', await file.text()); data.set('filename', file.name);
  }
  if (data.get('type') === 'photo') {
    if (!$('photofile').files[0]) { status.textContent = ${js(t("Choose a photo first."))}; return; }
    data.delete('colour');
    try { await $('preview').decode(); data.set('photo', smaller($('preview'))); } catch (x) { status.textContent = ${js(t("This picture can't be opened."))}; return; }
  }
  status.textContent = ${js(t("Sending…"))};
  try {
    const r = await fetch('/send', { method: 'POST', headers: { '$GUARD_HEADER': '1' }, body: data });
    status.textContent = r.ok ? ${js(t("Sent. Look at your TV."))} : r.status === 403 ? ${js(t("Wrong code. Check the code on the TV."))} : ${js(t("The TV couldn't take it. Try again."))};
  } catch (x) { status.textContent = ${js(t("Couldn't reach the TV. Is the phone on the same Wi-Fi?"))}; }
});
</script></body></html>"""
    }

    /**
     * Ask Dayi Player from your phone (owner, 21 Dec; Fire TV keeps its microphone for Alexa): type, or speak with the phone
     * keyboard's microphone or the browser's own, and the TV's assistant answers here and on the TV.
     */
    private fun askPage(): String {
        fun h(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        fun js(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("<", "\\u003c").replace(">", "\\u003e") + "\""
        return """<!doctype html><html lang="${h(I18n.current)}"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>${app.dayiplayer.APP_NAME}</title><style>
:root{color-scheme:dark}body{margin:0;font-family:system-ui,-apple-system,Roboto,sans-serif;background:#0b1220;color:#e8eef7}
main{max-width:640px;margin:0 auto;padding:24px 14px 48px}h1{font-size:24px;margin:0 0 6px}p{color:#9fb0c6;margin:0 0 14px;line-height:1.5}
input,textarea{box-sizing:border-box;padding:12px;border-radius:10px;border:1px solid #2a3a52;background:#121c2e;color:#e8eef7;font-size:16px;width:100%}
button{padding:10px 14px;border:1px solid #2a3a52;border-radius:9px;background:#121c2e;color:#e8eef7;font-size:15px}
button.main{background:#3fd0e0;color:#08131f;border:0;font-weight:600}
.q{background:#1c2940;border-radius:14px;padding:10px 14px;margin:14px 0 6px auto;max-width:85%;width:fit-content}.a{margin:0 0 6px;line-height:1.5}
.hide{display:none}#status{min-height:22px;color:#3fd0e0}.bar{display:flex;gap:8px;margin-top:10px}
</style></head><body><main><h1>${h(t("Ask Dayı Player"))}</h1><p>${h(t("Type, or speak with your phone's microphone: the TV answers here and on screen."))}</p>
<div id="login"><input id="code" maxlength="$CODE_LENGTH" autocapitalize="characters" placeholder="${h(t("Code shown on the TV"))}"> <div class="bar"><button class="main" id="open">${h(t("Open"))}</button></div></div>
<div id="status" role="status"></div>
<div id="app" class="hide"><div id="talk"></div>
<textarea id="q" rows="2" placeholder="${h(t("Play the news, what films are on tonight, make the subtitles bigger…"))}"></textarea>
<div class="bar"><button class="main" id="send">${h(t("Ask"))}</button><button id="mic" class="hide">🎤</button></div></div>
</main><script>
const $ = id => document.getElementById(id);
let code = new URLSearchParams(location.search).get('code') || '';
const say = s => $('status').textContent = s;
async function api(action, extra) {
  const r = await fetch('/api', { method: 'POST', headers: { '$GUARD_HEADER': '1' }, body: new URLSearchParams(Object.assign({ code, action }, extra || {})) });
  if (r.status === 403 || r.status === 429) {
    const text = ${js(t("Wrong code. Check the code on the TV."))};
    $('app').classList.add('hide'); $('login').classList.remove('hide'); say(text); throw 0;
  }
  return r.json();
}
function line(cls, text) { const d = document.createElement('div'); d.className = cls; d.textContent = text; $('talk').append(d); d.scrollIntoView(); }
async function ask() {
  const q = $('q').value.trim(); if (!q) return;
  $('q').value = ''; line('q', q); say(${js(t("Thinking…"))});
  try { const r = await api('ask', { q }); say(''); line('a', r.answer || r.error || ''); } catch (e) { if (e !== 0) say(${js(t("Couldn't reach the TV."))}); }
}
async function open() { code = $('code').value.trim() || code; try { await api('hello'); $('login').classList.add('hide'); $('app').classList.remove('hide'); say(''); $('q').focus(); } catch (e) {} }
$('open').onclick = open; $('send').onclick = ask;
$('q').addEventListener('keydown', e => { if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); ask(); } });
const Rec = window.SpeechRecognition || window.webkitSpeechRecognition;
if (Rec) { $('mic').classList.remove('hide'); $('mic').onclick = () => { const r = new Rec(); r.lang = document.documentElement.lang; r.onresult = e => { $('q').value = e.results[0][0].transcript; ask(); }; r.start(); }; }
if (code) { $('code').value = code; open(); }
</script></body></html>"""
    }

    /**
     * Organise from your phone: groups (show or hide, rename, move) with their channels (show or hide, rename,
     * favourite), and a backup to the phone or back from it. Everything goes through /api with the code.
     */
    private fun organiserPage(): String {
        fun h(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        fun js(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("<", "\\u003c").replace(">", "\\u003e") + "\""
        return """<!doctype html><html lang="${h(I18n.current)}"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>${app.dayiplayer.APP_NAME}</title><style>
:root{color-scheme:dark}body{margin:0;font-family:system-ui,-apple-system,Roboto,sans-serif;background:#0b1220;color:#e8eef7}
main{max-width:640px;margin:0 auto;padding:24px 14px 48px}h1{font-size:24px;margin:0 0 6px}h2{font-size:18px;margin:28px 0 8px}p{color:#9fb0c6;margin:0 0 14px;line-height:1.5}
input{box-sizing:border-box;padding:12px;border-radius:10px;border:1px solid #2a3a52;background:#121c2e;color:#e8eef7;font-size:16px}
button{padding:9px 12px;border:1px solid #2a3a52;border-radius:9px;background:#121c2e;color:#e8eef7;font-size:14px}
button.main{background:#3fd0e0;color:#08131f;border:0;font-weight:600;padding:12px 18px}
.row{display:flex;align-items:center;gap:6px;padding:10px 0;border-bottom:1px solid #1c2940;flex-wrap:wrap}.row .name{flex:1;min-width:140px}
.off .name{color:#6b7c93;text-decoration:line-through}.count{color:#9fb0c6;font-size:13px}.channels{margin:0 0 6px 14px}.hide{display:none}#status{min-height:22px;color:#3fd0e0}
</style></head><body><main><h1>${app.dayiplayer.APP_NAME}</h1><p>${h(t("Organise this TV's channels and groups from your phone, or copy its setup to another TV."))}</p>
<div id="login"><input id="code" maxlength="$CODE_LENGTH" autocapitalize="characters" placeholder="${h(t("Code shown on the TV"))}"> <button class="main" id="open">${h(t("Open"))}</button></div>
<div id="status" role="status"></div>
<div id="app" class="hide"><h2>${h(t("Groups"))}</h2><div id="groups"></div>
<h2>${h(t("TV guide"))}</h2><p>${h(t("Add a guide (XMLTV) link to the TV."))}</p>
<input id="guide" type="url" placeholder="https://…/guide.xml.gz" style="width:100%"> <button id="addGuide">${h(t("Add"))}</button>
<h2>${h(t("Backup"))}</h2><p>${h(t("Copy this TV's setup to another TV: download the backup here, then restore it there."))}</p>
<button id="backup">${h(t("Download backup"))}</button> <label><button id="restorePick">${h(t("Restore a backup"))}</button><input id="restoreFile" type="file" accept=".json,application/json" class="hide"></label></div>
</main><script>
const $ = id => document.getElementById(id);
let code = new URLSearchParams(location.search).get('code') || '';
const say = s => $('status').textContent = s;
async function api(action, extra) {
  const r = await fetch('/api', { method: 'POST', headers: { '$GUARD_HEADER': '1' }, body: new URLSearchParams(Object.assign({ code, action }, extra || {})) });
  if (r.status === 403) { $('app').classList.add('hide'); $('login').classList.remove('hide'); say(${js(t("Wrong code. Check the code on the TV."))}); throw 0; }
  return r.json();
}
function button(label, onClick) { const b = document.createElement('button'); b.textContent = label; b.onclick = onClick; return b; }
async function groups() {
  const list = (await api('groups')).groups; const box = $('groups'); box.textContent = '';
  for (const g of list) {
    const row = document.createElement('div'); row.className = 'row' + (g.hidden ? ' off' : '');
    const name = document.createElement('span'); name.className = 'name'; name.textContent = g.label + ' '; 
    const count = document.createElement('span'); count.className = 'count'; count.textContent = g.count; name.append(count);
    const channels = document.createElement('div'); channels.className = 'channels hide';
    row.append(name,
      button(g.hidden ? ${js(t("Show"))} : ${js(t("Hide"))}, async () => { await api('hideGroup', { name: g.name, hidden: g.hidden ? '0' : '1' }); groups(); }),
      button(${js(t("Rename"))}, async () => { const n = prompt(${js(t("Group name"))}, g.label); if (n !== null) { await api('renameGroup', { name: g.name, label: n }); groups(); } }),
      button('▲', async () => { await api('moveGroup', { name: g.name, by: '-1' }); groups(); }),
      button('▼', async () => { await api('moveGroup', { name: g.name, by: '1' }); groups(); }),
      button(${js(t("Channels"))}, async () => { channels.classList.toggle('hide'); if (!channels.classList.contains('hide')) showChannels(g.name, channels); }));
    box.append(row, channels);
  }
}
async function showChannels(group, box) {
  const list = (await api('channels', { group })).channels; box.textContent = '';
  for (const c of list) {
    const row = document.createElement('div'); row.className = 'row' + (c.hidden ? ' off' : '');
    const name = document.createElement('span'); name.className = 'name'; name.textContent = c.name;
    row.append(name,
      button(c.hidden ? ${js(t("Show"))} : ${js(t("Hide"))}, async () => { await api('hideChannel', { key: c.key, hidden: c.hidden ? '0' : '1' }); showChannels(group, box); }),
      button(${js(t("Rename"))}, async () => { const n = prompt(${js(t("Channel name"))}, c.name); if (n !== null) { await api('renameChannel', { key: c.key, name: n }); showChannels(group, box); } }),
      button(c.favorite ? '★' : '☆', async () => { await api('favorite', { key: c.key }); showChannels(group, box); }));
    box.append(row);
  }
}
async function open() {
  if (!code) code = $('code').value.trim();
  try { await groups(); $('login').classList.add('hide'); $('app').classList.remove('hide'); say(''); } catch (x) { if (x !== 0) say(${js(t("Couldn't reach the TV. Is the phone on the same Wi-Fi?"))}); code = ''; }
}
$('open').onclick = () => { code = $('code').value.trim(); open(); };
$('backup').onclick = async () => {
  const text = JSON.stringify(await api('backup'));
  const a = document.createElement('a'); a.href = URL.createObjectURL(new Blob([text], { type: 'application/json' })); a.download = '${app.dayiplayer.APP_PLAIN_NAME.lowercase()}-backup.json'; a.click();
};
$('addGuide').onclick = async () => {
  const url = $('guide').value.trim(); if (!url) return;
  const r = await api('addGuide', { url });
  say(r.ok ? ${js(t("Guide link added. It loads with the next guide update."))} : ${js(t("Only web links (http or https) can be added."))});
  if (r.ok) $('guide').value = '';
};
$('restorePick').onclick = () => $('restoreFile').click();
$('restoreFile').onchange = async e => {
  const file = e.target.files[0]; if (!file) return;
  if (!confirm(${js(t("This replaces everything on this TV with the backup. Go on?"))})) return;
  const r = await api('restore', { json: await file.text() });
  say(r.ok ? ${js(t("Restored. The playlists load again on the TV."))} : ${js(t("The TV couldn't take it. Try again."))});
};
if (code) open();
</script></body></html>"""
    }

    companion object {
        private const val JSON = "application/json"
        /** Big enough for an M3U with tens of thousands of channels. */
        private const val MAX_BODY = 40 * 1024 * 1024
        private const val MAX_WRONG = 5
        /** Wrong codes in all, over any number of new codes, before the page stays shut for [LOCK_MS]. */
        const val MAX_TOTAL_WRONG = 30
        private const val LOCK_MS = 60_000L
        private const val MAX_CONNECTIONS = 6
        private const val MAX_HEADERS = 64
        /** Without 0/O, 1/I/L: a code read off the TV and typed on a phone. */
        private const val CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
        private const val CODE_LENGTH = 6
        /** Sent by the pages this TV serves with every change; a page from another website can't (it would need the TV's leave). */
        const val GUARD_HEADER = "X-Dayi"

        fun parseForm(body: String): Map<String, String> = body.split('&').filter { it.isNotEmpty() }.associate { pair ->
            val i = pair.indexOf('=')
            val key = if (i < 0) pair else pair.substring(0, i)
            val value = if (i < 0) "" else pair.substring(i + 1)
            URLDecoder.decode(key, "UTF-8") to URLDecoder.decode(value, "UTF-8")
        }

        /**
         * The TV's address on the home network: any up, non-loopback IPv4 address (Wi-Fi, Ethernet, a USB or other adapter).
         * A private (site-local) address on wlan/eth comes first; carrier-grade (100.64/10) or other public-looking ones
         * still count, so a router with an unusual range doesn't leave the TV without a QR code. Link-local (169.254)
         * is skipped: it means no DHCP answer.
         */
        fun localAddress(context: android.content.Context? = null): String? =
            context?.let { systemAddress(it) } ?: interfaceAddress()

        /** Null on Android 5.1 (the legacy build), which can't say; its networks are then taken in their own order. */
        private fun activeNetwork(cm: android.net.ConnectivityManager): android.net.Network? =
            if (android.os.Build.VERSION.SDK_INT >= 23) cm.activeNetwork else null

        /** The IPv4 address of the network Android itself uses (Wi-Fi, Ethernet, anything), or null. */
        private fun systemAddress(context: android.content.Context): String? = runCatching {
            val cm = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            val networks = listOfNotNull(activeNetwork(cm)) + cm.allNetworks.toList()
            networks.firstNotNullOfOrNull { n ->
                val caps = cm.getNetworkCapabilities(n)
                if (caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) == true) return@firstNotNullOfOrNull null
                cm.getLinkProperties(n)?.linkAddresses.orEmpty().map { it.address }
                    .firstOrNull { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }?.hostAddress
            }
        }.getOrNull()

        /** For a report: what the TV's network looks like and which address phone entry would use (private addresses only). */
        fun networkDiagnostics(context: android.content.Context): String = runCatching {
            val out = StringBuilder("Phone entry address: ${localAddress(context) ?: "none"} (system: ${systemAddress(context) ?: "none"}, interfaces: ${interfaceAddress() ?: "none"})\n")
            runCatching {
                NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().forEach { n ->
                    out.append("  if ${n.name} up=${runCatching { n.isUp }.getOrNull()} loopback=${runCatching { n.isLoopback }.getOrNull()} ")
                        .append(n.inetAddresses.toList().joinToString(" ") { it.hostAddress.orEmpty().substringBefore('%') }).append('\n')
                }
            }.onFailure { out.append("  interfaces failed: ${it.javaClass.simpleName}\n") }
            runCatching {
                val cm = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
                cm.allNetworks.forEach { n ->
                    val caps = cm.getNetworkCapabilities(n)
                    val kinds = listOf("wifi" to android.net.NetworkCapabilities.TRANSPORT_WIFI, "ethernet" to android.net.NetworkCapabilities.TRANSPORT_ETHERNET,
                        "cellular" to android.net.NetworkCapabilities.TRANSPORT_CELLULAR, "vpn" to android.net.NetworkCapabilities.TRANSPORT_VPN)
                        .filter { caps?.hasTransport(it.second) == true }.joinToString("+") { it.first }
                    val lp = cm.getLinkProperties(n)
                    out.append("  net ${kinds.ifEmpty { "other" }} active=${n == activeNetwork(cm)} ${lp?.interfaceName} ")
                        .append(lp?.linkAddresses.orEmpty().joinToString(" ") { it.address.hostAddress.orEmpty().substringBefore('%') }).append('\n')
                }
            }.onFailure { out.append("  networks failed: ${it.javaClass.simpleName}\n") }
            out.toString()
        }.getOrDefault("network info failed\n")

        private fun interfaceAddress(): String? = runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
                .flatMap { nif -> nif.inetAddresses.toList().map { nif to it } }
                .filter { (_, a) -> a is Inet4Address && !a.isLoopbackAddress && !a.isLinkLocalAddress && !a.isAnyLocalAddress }
                .sortedBy { (nif, a) ->
                    val named = nif.name.startsWith("wlan") || nif.name.startsWith("eth")
                    (if (a.isSiteLocalAddress) 0 else 2) + (if (named) 0 else 1)
                }
                .firstOrNull()?.second?.hostAddress
        }.getOrNull()
    }
}
