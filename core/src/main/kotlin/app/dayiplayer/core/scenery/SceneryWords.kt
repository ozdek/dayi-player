package app.dayiplayer.core.scenery

import com.squareup.moshi.JsonReader
import okio.Buffer
import java.util.Locale

/** One search to send to a picture service: the words and the language the service should read them in ("tr" or "en"). */
data class SceneSearch(val query: String, val lang: String)

/**
 * Turkish search words for the Scenery tab. Picture services mostly index English, so a Turkish word is also searched in
 * English: first from this built-in dictionary (no network), otherwise from an online translation the caller looks up once
 * and caches. Accents are optional (somine = şömine).
 */
object SceneryWords {
    private val dictionary: Map<String, String> = buildMap {
        fun add(english: String, vararg turkish: String) = turkish.forEach { put(it, english) }
        // The viewer's table and evening words.
        add("fireplace", "şömine", "somine", "kamin")
        add("fireplace fire", "ateş", "ates", "alev")
        add("fireplace logs", "odun", "kütük", "kutuk")
        add("raki dinner table", "rakı", "raki", "rakı sofrası", "raki sofrasi")
        add("meze table", "meze", "mezeler")
        add("cozy relax", "keyif", "huzur", "rahat", "dinlenme")
        add("dining table meal", "sofra", "yemek", "akşam yemeği", "aksam yemegi")
        add("tea cozy", "çay", "cay", "çay bahçesi", "cay bahcesi")
        add("coffee cozy", "kahve", "türk kahvesi", "turk kahvesi")
        add("candle", "mum", "mumlar")
        add("cozy cabin", "kulübe", "kulube", "dağ evi", "dag evi")
        add("blanket cozy", "battaniye")
        add("old books library", "kitap", "kütüphane", "kutuphane")
        add("old town street night", "sokak", "gece sokak")
        // Landscape and nature.
        add("landscape", "manzara", "peyzaj")
        add("nature calm", "doğa", "doga", "tabiat")
        add("forest", "orman", "ormanlık", "ormanlik", "çam ormanı", "cam ormani")
        add("lake", "göl", "gol")
        add("mountains", "dağ", "dag", "dağlar", "daglar", "tepe")
        add("sea calm", "deniz", "denizi")
        add("beach", "plaj", "kumsal", "sahil")
        add("ocean waves", "okyanus", "dalga", "dalgalar")
        add("river", "nehir", "ırmak", "irmak")
        add("stream", "dere", "çay deresi")
        add("waterfall", "şelale", "selale")
        add("meadow flowers", "çayır", "cayir", "çiçek", "cicek", "çiçekler", "cicekler")
        add("field", "tarla", "kır", "kir")
        add("valley", "vadi")
        add("canyon", "kanyon")
        add("desert", "çöl", "col")
        add("island", "ada")
        add("bay harbor", "koy", "liman")
        add("village", "köy")
        add("tree", "ağaç", "agac", "ağaçlar", "agaclar")
        add("autumn leaves", "sonbahar", "yaprak", "yapraklar")
        add("spring blossom", "ilkbahar", "bahar", "çiçek açmış", "kiraz çiçeği", "kiraz cicegi")
        add("summer", "yaz")
        add("winter snow", "kış", "kis")
        add("snow landscape", "kar", "karlı", "karli")
        add("rain window", "yağmur", "yagmur", "yağmurlu", "yagmurlu")
        add("thunderstorm", "fırtına", "firtina", "şimşek", "simsek")
        add("fog mist", "sis", "pus")
        add("clouds", "bulut", "bulutlar")
        add("sunset", "gün batımı", "gun batimi")
        add("sunrise", "gün doğumu", "gun dogumu", "şafak", "safak")
        add("starry night sky", "yıldız", "yildiz", "yıldızlar", "yildizlar", "gece gökyüzü", "gece gokyuzu")
        add("moon", "ay", "dolunay", "ay ışığı", "ay isigi")
        add("sky", "gökyüzü", "gokyuzu", "gök", "gok")
        add("garden", "bahçe", "bahce")
        add("bridge", "köprü", "kopru")
        add("boat", "tekne", "kayık", "kayik", "gemi")
        add("lighthouse", "deniz feneri", "fener")
        // Animals that suit a calm screen.
        add("cat", "kedi")
        add("dog", "köpek", "kopek")
        add("bird", "kuş", "kus", "kuşlar", "kuslar")
        add("horse", "at")
        add("deer", "geyik")
        add("fish aquarium", "balık", "balik", "akvaryum")
        add("butterfly", "kelebek")
        add("bee flowers", "arı", "ari")
        // City and place names people type.
        add("istanbul bosphorus", "istanbul", "boğaz", "bogaz")
        add("cappadocia", "kapadokya")
        add("pamukkale", "pamukkale")
        add("turkey landscape", "türkiye", "turkiye")
    }

    private val tr = Locale.forLanguageTag("tr")

    /** The English search for a word in the built-in dictionary, or null when it isn't there (it may be English already). */
    fun english(word: String): String? = dictionary[word.trim().lowercase(tr)]

    private val turkishLetters = "çğıöşüÇĞİÖŞÜ"

    /**
     * The searches to run for [word] on a service that reads both languages (Pixabay): the word as typed in Turkish, and
     * its English form. [online] is a translation looked up earlier (null when unavailable); the dictionary comes first.
     * A word that is already English (translation equal to itself, or none) is searched in English instead.
     */
    fun searches(word: String, online: String?, uiLang: String? = null): List<SceneSearch> {
        val w = word.trim()
        if (w.isEmpty()) return emptyList()
        val dict = english(w)
        val en = (dict ?: online?.trim())?.takeIf { it.isNotEmpty() && !it.equals(w, ignoreCase = true) }
        val turkish = dict != null || w.any { it in turkishLetters }
        return when {
            en != null -> listOf(SceneSearch(w, "tr"), SceneSearch(en, "en"))
            turkish -> listOf(SceneSearch(w, "tr"))
            else -> {
                // Not Turkish and not in the dictionary: also try the viewer's own language when Pixabay reads it.
                val own = pixabayLang(uiLang)
                if (own == null || own == "en" || own == "tr") listOf(SceneSearch(w, "en")) else listOf(SceneSearch(w, own), SceneSearch(w, "en"))
            }
        }
    }

    private val pixabayLangs = setOf(
        "cs", "da", "de", "en", "es", "fr", "id", "it", "hu", "nl", "no", "pl", "pt", "ro", "sk", "fi", "sv", "tr", "vi", "th", "bg", "ru", "el", "ja", "ko", "zh",
    )

    /** The `lang` code Pixabay reads for an app language tag ("pt-BR" → "pt", "nb" → "no"), or null when it has none. */
    fun pixabayLang(tag: String?): String? {
        val base = when (val b = tag?.substringBefore('-')?.lowercase()) { "nb", "nn" -> "no"; "iw" -> null; "in" -> "id"; else -> b }
        return base?.takeIf { it in pixabayLangs }
    }

    /** Whether a lookup online could help: the word is not in the dictionary. */
    fun needsTranslation(word: String): Boolean = english(word) == null && word.isNotBlank()

    /** The translated text of a MyMemory answer, or null when it is missing, an error notice, or implausibly long. */
    fun parseTranslation(json: String): String? = runCatching {
        val r = JsonReader.of(Buffer().writeUtf8(json))
        var status = 200; var text = ""
        r.beginObject()
        while (r.hasNext()) when (r.nextName()) {
            "responseStatus" -> status = if (r.peek() == JsonReader.Token.NUMBER) r.nextInt() else r.nextString().toIntOrNull() ?: 0
            "responseData" -> {
                r.beginObject()
                while (r.hasNext()) if (r.nextName() == "translatedText" && r.peek() == JsonReader.Token.STRING) text = r.nextString() else r.skipValue()
                r.endObject()
            }
            else -> r.skipValue()
        }
        text = text.trim()
        text.takeIf { status == 200 && it.isNotEmpty() && it.length <= 60 && !it.contains("MYMEMORY", true) && !it.contains("INVALID", true) }
    }.getOrNull()
}
