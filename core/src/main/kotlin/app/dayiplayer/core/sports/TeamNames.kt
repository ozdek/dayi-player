package app.dayiplayer.core.sports

/**
 * Turkish clubs and the national team, spelled properly wherever the app shows them: ESPN writes most of them without Turkish
 * letters ("Besiktas"). A name not listed here is shown as ESPN gives it.
 */
object TeamNames {
    private val proper = mapOf(
        "Altinordu" to "Altınordu",
        "Amed SFK" to "Amed SK",
        "Ankaragucu" to "Ankaragücü",
        "Bandirmaspor" to "Bandırmaspor",
        "Besiktas" to "Beşiktaş",
        "Caykur Rizespor" to "Çaykur Rizespor",
        "Erzurum BB" to "Erzurumspor FK",
        "Eyupspor" to "Eyüpspor",
        "Fatih Karagumruk" to "Fatih Karagümrük",
        "Fenerbahce" to "Fenerbahçe",
        "Genclerbirligi" to "Gençlerbirliği",
        "Goztepe" to "Göztepe",
        "Igdir FK" to "Iğdır FK",
        "Istanbul Basaksehir" to "İstanbul Başakşehir",
        "Istanbulspor" to "İstanbulspor",
        "Karagumruk" to "Fatih Karagümrük",
        "Kasimpasa" to "Kasımpaşa",
        "Keciorengucu" to "Keçiörengücü",
        "Sanliurfaspor" to "Şanlıurfaspor",
        "Turkey" to "Türkiye",
        "Umraniyespor" to "Ümraniyespor",
    )

    fun proper(name: String): String = proper[name] ?: name
}
