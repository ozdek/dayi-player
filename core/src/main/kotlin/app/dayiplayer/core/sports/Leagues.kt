package app.dayiplayer.core.sports

/**
 * A competition on ESPN's scoreboards, or one of [RaceCalendar]'s. [words] name it in TV guides, [notWords] name look-alikes that rule a programme
 * out; [onIn] holds the countries where it is on by default (null: everywhere, empty: nowhere); [query] goes on its
 * scoreboard request; [event] leagues have no teams (F1, UFC, tennis); [lateMin] is how long after the start a
 * programme showing it may begin; without [guesses] the guide only ever gives SHOWING IT, never MAYBE. A [women]'s league's
 * guide programmes may say "women's" without being another game.
 */
data class League(
    val id: String,
    val name: String,
    val group: String,
    val words: List<String>,
    val onIn: Set<String>?,
    val query: String = "",
    val homeFirst: Boolean = false,
    val event: Boolean = false,
    val lateMin: Int = 45,
    val notWords: List<String> = emptyList(),
    val guesses: Boolean = true,
    val women: Boolean = false,
)

/** The leagues Sports can show, in Settings' order. Names and groups in plain English are keys for t(). */
object Leagues {
    /** Men's internationals, read from ESPN's cricket score panel rather than a scoreboard. */
    const val CRICKET_INTL = "cricket/intl"
    val CRICKET_CLASSES = setOf("Test", "ODI", "T20I")
    /** Test-playing nations: a panel game needs one, so associates' qualifiers (Mali v Gambia) don't fill the row. */
    val CRICKET_NATIONS = setOf(
        "Afghanistan", "Australia", "Bangladesh", "England", "India", "Ireland", "New Zealand", "Pakistan", "South Africa",
        "Sri Lanka", "West Indies", "Zimbabwe",
    )

    val ALL: List<League> = listOf(
        football("soccer/eng.1", "Premier League", null, "premier league", "epl"),
        football("soccer/uefa.champions", "Champions League", null, "champions league", "ucl"),
        football("soccer/uefa.europa", "Europa League", setOf("GB", "IE", "ES", "IT", "DE", "FR", "PT", "NL"), "europa league"),
        football("soccer/eng.2", "Championship", setOf("GB", "IE"), "championship", "efl"),
        football("soccer/eng.fa", "FA Cup", setOf("GB", "IE"), "fa cup"),
        football("soccer/eng.league_cup", "Carabao Cup", setOf("GB", "IE"), "carabao cup", "league cup"),
        football("soccer/sco.1", "Scottish Premiership", setOf("GB"), "premiership", "spfl"),
        football("soccer/esp.1", "LaLiga", setOf("ES", "MX", "AR", "CO"), "laliga", "la liga"),
        football("soccer/ita.1", "Serie A", setOf("IT"), "serie a"),
        football("soccer/ger.1", "Bundesliga", setOf("DE", "AT", "CH"), "bundesliga"),
        football("soccer/fra.1", "Ligue 1", setOf("FR", "BE", "CH"), "ligue 1"),
        football("soccer/por.1", "Liga Portugal", setOf("PT"), "liga portugal", "primeira liga"),
        football("soccer/ned.1", "Eredivisie", setOf("NL", "BE"), "eredivisie"),
        football("soccer/bel.1", "Belgian Pro League", setOf("BE"), "jupiler pro league", "pro league"),
        football("soccer/tur.1", "Süper Lig", setOf("TR"), "super lig"),
        football("soccer/ksa.1", "Saudi Pro League", setOf("SA", "AE"), "saudi pro league", "roshn"),
        football("soccer/usa.1", "MLS", setOf("US", "CA"), "mls"),
        football("soccer/mex.1", "Liga MX", setOf("MX"), "liga mx"),
        football("soccer/bra.1", "Brasileirão", setOf("BR"), "brasileirao"),
        football("soccer/aus.1", "A-League Men", setOf("AU", "NZ"), "a league"),
        football("soccer/ind.1", "Indian Super League", setOf("IN"), "indian super league", "isl"),
        // 0.7.4 (an imd-tv idea): lower divisions, cups and international tournaments, on nowhere until picked.
        football("soccer/eng.3", "League One", emptySet(), "league one", "sky bet league one"),
        football("soccer/eng.4", "League Two", emptySet(), "league two", "sky bet league two"),
        football("soccer/ger.2", "2. Bundesliga", emptySet(), "2. bundesliga", "2 bundesliga"),
        football("soccer/esp.2", "LaLiga 2", emptySet(), "laliga 2", "la liga 2", "segunda division"),
        football("soccer/ita.2", "Serie B", emptySet(), "serie b"),
        football("soccer/fra.2", "Ligue 2", emptySet(), "ligue 2"),
        football("soccer/ned.2", "Eerste Divisie", emptySet(), "eerste divisie", "keuken kampioen divisie"),
        football("soccer/sco.2", "Scottish Championship", emptySet(), "scottish championship"),
        football("soccer/ger.dfb_pokal", "DFB-Pokal", emptySet(), "dfb pokal", "dfb-pokal"),
        football("soccer/esp.copa_del_rey", "Copa del Rey", emptySet(), "copa del rey"),
        football("soccer/ita.coppa_italia", "Coppa Italia", emptySet(), "coppa italia"),
        football("soccer/fra.coupe_de_france", "Coupe de France", emptySet(), "coupe de france"),
        football("soccer/uefa.europa.conf", "Conference League", emptySet(), "conference league", "uecl"),
        football("soccer/fifa.world", "World Cup", emptySet(), "fifa world cup", "world cup"),
        football("soccer/fifa.worldq.uefa", "World Cup qualifiers (Europe)", emptySet(), "world cup qualifier", "wc qualifier"),
        football("soccer/uefa.euro", "European Championship", emptySet(), "euro 2028", "european championship"),
        football("soccer/uefa.nations", "Nations League", emptySet(), "nations league"),
        football("soccer/conmebol.america", "Copa América", emptySet(), "copa america"),
        football("soccer/concacaf.gold", "Gold Cup", emptySet(), "gold cup"),
        football("soccer/caf.nations", "Africa Cup of Nations", emptySet(), "africa cup of nations", "afcon"),
        football("soccer/afc.asian.cup", "Asian Cup", emptySet(), "asian cup"),
        football("soccer/conmebol.libertadores", "Copa Libertadores", emptySet(), "libertadores"),
        football("soccer/fifa.cwc", "Club World Cup", emptySet(), "club world cup"),
        // More countries' leagues, on at home; their cups, the super cups and friendlies on nowhere until picked.
        football("soccer/gre.1", "Greek Super League", setOf("GR"), "super league greece", "greek super league"),
        football("soccer/aut.1", "Austrian Bundesliga", setOf("AT"), "austrian bundesliga", "admiral bundesliga"),
        football("soccer/den.1", "Danish Superliga", setOf("DK"), "superliga", "superligaen"),
        football("soccer/swe.1", "Allsvenskan", setOf("SE"), "allsvenskan"),
        football("soccer/nor.1", "Eliteserien", setOf("NO"), "eliteserien"),
        football("soccer/rus.1", "Russian Premier League", setOf("RU"), "russian premier league"),
        football("soccer/cyp.1", "Cypriot First Division", setOf("CY"), "cypriot first division"),
        football("soccer/arg.1", "Liga Profesional", setOf("AR"), "liga profesional"),
        football("soccer/bra.2", "Brasileirão Série B", emptySet(), "brasileirao serie b"),
        football("soccer/col.1", "Liga BetPlay", setOf("CO"), "liga betplay"),
        football("soccer/chi.1", "Chilean Primera División", setOf("CL"), "primera division de chile"),
        football("soccer/uru.1", "Uruguayan Primera División", setOf("UY"), "primera division de uruguay"),
        football("soccer/per.1", "Peruvian Liga 1", setOf("PE"), "liga 1 peru"),
        football("soccer/ecu.1", "LigaPro Ecuador", setOf("EC"), "ligapro", "liga pro ecuador"),
        football("soccer/jpn.1", "J1 League", setOf("JP"), "j1 league", "j league"),
        football("soccer/chn.1", "Chinese Super League", setOf("CN"), "chinese super league"),
        football("soccer/rsa.1", "South African Premiership", setOf("ZA"), "betway premiership", "dstv premiership"),
        football("soccer/ned.cup", "KNVB Cup", emptySet(), "knvb beker", "knvb cup"),
        football("soccer/por.taca.portugal", "Taça de Portugal", emptySet(), "taca de portugal"),
        football("soccer/sco.tennents", "Scottish Cup", emptySet(), "scottish cup"),
        football("soccer/bra.copa_do_brazil", "Copa do Brasil", emptySet(), "copa do brasil"),
        football("soccer/eng.charity", "Community Shield", emptySet(), "community shield"),
        football("soccer/esp.super_cup", "Supercopa de España", emptySet(), "supercopa de espana"),
        football("soccer/ita.super_cup", "Supercoppa Italiana", emptySet(), "supercoppa italiana", "supercoppa"),
        football("soccer/ger.super_cup", "German Super Cup", emptySet(), "dfl supercup", "beckenbauer supercup"),
        football("soccer/fra.super_cup", "Trophée des Champions", emptySet(), "trophee des champions"),
        football("soccer/uefa.super_cup", "UEFA Super Cup", emptySet(), "uefa super cup"),
        football("soccer/conmebol.sudamericana", "Copa Sudamericana", emptySet(), "sudamericana"),
        football("soccer/concacaf.champions", "CONCACAF Champions Cup", emptySet(), "concacaf champions cup"),
        football("soccer/afc.champions", "AFC Champions League", emptySet(), "afc champions league"),
        football("soccer/caf.champions", "CAF Champions League", emptySet(), "caf champions league"),
        football("soccer/uefa.euroq", "European Championship qualifiers", emptySet(), "euro qualifier", "euro 2028 qualifier"),
        football("soccer/fifa.friendly", "International friendlies", emptySet(), "international friendly"),
        football("soccer/club.friendly", "Club friendlies", emptySet(), "club friendly"),
        womensFootball("soccer/uefa.wchampions", "Women's Champions League", "women s champions league", "uwcl"),
        womensFootball("soccer/eng.w.1", "Women's Super League", "women s super league", "wsl"),
        womensFootball("soccer/esp.w.1", "Liga F", "liga f"),
        womensFootball("soccer/fra.w.1", "Première Ligue", "premiere ligue", "arkema premiere ligue"),
        womensFootball("soccer/usa.nwsl", "NWSL", "nwsl"),
        womensFootball("soccer/fifa.wwc", "Women's World Cup", "women s world cup"),
        womensFootball("soccer/uefa.weuro", "Women's European Championship", "women s euro"),
        League("football/nfl", "NFL", US, listOf("nfl"), setOf("US", "CA")),
        // College names nest ("Georgia" in "Georgia Tech", "Ohio" in "Ohio State"), so one name is never a guess.
        League(
            "football/college-football", "College football", US, listOf("college football", "ncaa football", "ncaaf"), setOf("US"),
            query = "&groups=80", guesses = false,
        ),
        League("basketball/nba", "NBA", US, listOf("nba"), setOf("US", "CA", "PH")),
        // A whole day of college basketball is 1.5 MB, so nobody gets it unasked.
        League(
            "basketball/mens-college-basketball", "College basketball", US, listOf("college basketball", "ncaa basketball", "ncaab"),
            emptySet(), query = "&groups=50", guesses = false,
        ),
        League("hockey/nhl", "NHL", US, listOf("nhl"), setOf("US", "CA")),
        League("baseball/mlb", "MLB", US, listOf("mlb"), setOf("US", "CA", "DO")),
        // Where ESPN has a scoreboard for them, on nowhere until picked. It has none for AHL, KHL, handball, FIVB
        // volleyball, boxing, wrestling, darts, snooker, cycling, winter sports, Formula E, WRC, WEC and superbikes.
        League("basketball/wnba", "WNBA", US, listOf("wnba"), emptySet(), women = true),
        League("football/cfl", "CFL", US, listOf("cfl"), emptySet()),
        League("hockey/pwhl", "PWHL", US, listOf("pwhl"), emptySet(), women = true),
        League("football/ufl", "UFL", US, listOf("ufl"), emptySet()),
        League("basketball/nba-development", "NBA G League", US, listOf("g league"), emptySet()),
        League(
            "basketball/womens-college-basketball", "Women's college basketball", US, listOf("women s college basketball", "ncaa women s basketball"),
            emptySet(), guesses = false, women = true,
        ),
        League("hockey/mens-college-hockey", "College hockey", US, listOf("college hockey", "ncaa hockey"), emptySet(), guesses = false),
        League("basketball/fiba", "Basketball World Cup", "Basketball", listOf("basketball world cup", "fiba"), emptySet()),
        League("basketball/nbl", "NBL", "Basketball", listOf("nbl"), setOf("AU")),
        League("basketball/euroleague", "EuroLeague", "Basketball", listOf("euroleague"), setOf("TR", "ES", "GR", "IT", "FR", "LT", "RS", "IL"), notWords = listOf("champions league", "uefa")),
        League("baseball/world-baseball-classic", "World Baseball Classic", "Baseball", listOf("world baseball classic", "wbc"), emptySet()),
        League("baseball/caribbean-series", "Caribbean Series", "Baseball", listOf("caribbean series", "serie del caribe"), emptySet()),
        League("australian-football/afl", "AFL", "Australian football", listOf("afl"), setOf("AU"), homeFirst = true),
        League("lacrosse/nll", "NLL", "Lacrosse", listOf("nll"), emptySet()),
        League("lacrosse/pll", "PLL", "Lacrosse", listOf("pll", "premier lacrosse league"), emptySet()),
        League("volleyball/womens-college-volleyball", "Women's college volleyball", "Volleyball", listOf("women s college volleyball", "ncaa women s volleyball"), emptySet(), guesses = false, women = true),
        League("volleyball/mens-college-volleyball", "Men's college volleyball", "Volleyball", listOf("men s college volleyball", "ncaa men s volleyball"), emptySet(), guesses = false),
        cricket(CRICKET_INTL, "International cricket", setOf("GB", "IE", "AU", "NZ", "IN", "PK", "BD", "LK", "ZA"), "cricket", "test match", "odi", "t20"),
        cricket("cricket/8048", "IPL", setOf("IN", "PK", "BD", "LK"), "ipl", "indian premier league"),
        cricket("cricket/8044", "Big Bash League", setOf("AU", "NZ"), "big bash", "bbl"),
        cricket("cricket/8053", "T20 Blast", emptySet(), "t20 blast", "vitality blast"),
        League(
            "racing/f1", "Formula 1", "Motorsport", listOf("formula 1", "f1", "grand prix"), null, event = true,
            notWords = listOf("motogp", "moto2", "moto3", "indycar", "formula 2", "formula 3", "formula e", "f2", "f3", "f1 academy"),
        ),
        // MotoGP, F2 and F3 come from RaceCalendar. A programme for "MotoGP, Moto2, Moto3" is MotoGP's too.
        racing("racing/motogp", "MotoGP", null, listOf("motogp", "moto gp"), "formula 1", "f1", "superbike", "worldsbk"),
        racing("racing/f2", "Formula 2", emptySet(), listOf("formula 2", "f2"), "motogp", "f1 academy"),
        racing("racing/f3", "Formula 3", emptySet(), listOf("formula 3", "f3"), "motogp", "f1 academy"),
        racing("racing/irl", "IndyCar", emptySet(), listOf("indycar"), "formula 1", "f1", "nascar", "indy nxt"),
        racing("racing/nascar-premier", "NASCAR Cup Series", emptySet(), listOf("nascar"), "formula 1", "f1", "indycar", "xfinity", "o reilly", "truck series", "trucks"),
        racing("racing/nascar-secondary", "NASCAR O'Reilly Series", emptySet(), listOf("nascar o reilly", "o reilly auto parts series"), "truck series", "cup series"),
        racing("racing/nascar-truck", "NASCAR Truck Series", emptySet(), listOf("nascar truck", "nascar craftsman truck", "truck series"), "o reilly auto parts series", "cup series"),
        League("mma/ufc", "UFC", "Fighting", listOf("ufc"), null, event = true, lateMin = 300),
        League("mma/pfl", "PFL", "Fighting", listOf("pfl", "professional fighters league"), emptySet(), event = true, lateMin = 300, notWords = listOf("ufc")),
        // Both tours play the Grand Slams, so "tennis" stays in both; each rules out the other's own name.
        League("tennis/atp", "ATP", "Tennis", listOf("atp", "tennis"), null, event = true, notWords = listOf("wta")),
        League("tennis/wta", "WTA", "Tennis", listOf("wta", "tennis"), null, event = true, notWords = listOf("atp")),
        // 0.7.4: rugby and golf, on nowhere until picked.
        rugby("rugby/180659", "Six Nations", "six nations"),
        rugby("rugby/164205", "Rugby World Cup", "rugby world cup"),
        rugby("rugby/289234", "Rugby internationals", "rugby test", "nations series"),
        rugby("rugby/244293", "The Rugby Championship", "rugby championship"),
        rugby("rugby/267979", "Premiership Rugby", "premiership rugby", "gallagher prem", "prem rugby"),
        rugby("rugby/270557", "United Rugby Championship", "united rugby championship", "urc"),
        rugby("rugby/270559", "Top 14", "top 14"),
        rugby("rugby/271937", "Champions Cup", "champions cup"),
        rugby("rugby/242041", "Super Rugby Pacific", "super rugby"),
        rugby("rugby/272073", "Challenge Cup", "challenge cup"),
        rugby("rugby/270563", "NPC", "bunnings npc", "npc"),
        rugby("rugby/289262", "Major League Rugby", "major league rugby"),
        rugby("rugby-league/3", "NRL", "nrl", "rugby league"),
        // A tournament runs four days, so its coverage can start any time of them; "golf" is in every tour, each rules out the others.
        golf("golf/pga", "PGA Tour", listOf("pga tour", "golf"), listOf("lpga", "liv golf", "dp world tour")),
        golf("golf/eur", "DP World Tour", listOf("dp world tour", "golf"), listOf("pga tour", "lpga", "liv golf")),
        golf("golf/lpga", "LPGA Tour", listOf("lpga", "golf"), listOf("pga tour", "liv golf", "dp world tour")),
        golf("golf/liv", "LIV Golf", listOf("liv golf"), emptyList()),
        golf("golf/champions-tour", "PGA Tour Champions", listOf("pga tour champions", "champions tour"), emptyList()),
    )

    private val BY_ID = ALL.associateBy { it.id }

    fun byId(id: String): League? = BY_ID[id]

    /** The leagues on by default for [country], an ISO code as `Locale.getDefault().country` gives it ("" when unknown). */
    fun defaults(country: String): Set<String> = ALL.filter { it.onIn == null || country in it.onIn }.mapTo(LinkedHashSet()) { it.id }

    /** What a followed team is keyed on: ESPN keeps a club's id in every football competition, so "soccer" covers them all. */
    fun family(leagueId: String): String = if (leagueId.startsWith("soccer/")) "soccer" else leagueId

    /** Between countries, not clubs: a followed club never plays in these, nor a country in the others. */
    fun isForCountries(id: String): Boolean = id in COUNTRIES

    private val COUNTRIES = setOf(
        "soccer/fifa.world", "soccer/fifa.worldq.uefa", "soccer/fifa.friendly", "soccer/fifa.wwc", "soccer/uefa.euro", "soccer/uefa.euroq",
        "soccer/uefa.weuro", "soccer/uefa.nations", "soccer/conmebol.america", "soccer/concacaf.gold", "soccer/caf.nations", "soccer/afc.asian.cup",
    )

    private const val US = "US sports"

    private fun football(id: String, name: String, onIn: Set<String>?, vararg words: String) =
        League(id, name, "Football", words.toList(), onIn, homeFirst = true)

    /** On nowhere until picked. */
    private fun womensFootball(id: String, name: String, vararg words: String) =
        League(id, name, "Women's football", words.toList(), emptySet(), homeFirst = true, women = true)

    /** The series share weekends and channels: [others] are the ones a programme must not name. */
    private fun racing(id: String, name: String, onIn: Set<String>?, words: List<String>, vararg others: String) =
        League(id, name, "Motorsport", words, onIn, event = true, notWords = others.toList())

    private fun cricket(id: String, name: String, onIn: Set<String>?, vararg words: String) =
        League(id, name, "Cricket", words.toList(), onIn, homeFirst = true)

    private fun rugby(id: String, name: String, vararg words: String) = League(id, name, "Rugby", words.toList(), emptySet(), homeFirst = true)

    private fun golf(id: String, name: String, words: List<String>, notWords: List<String>) =
        League(id, name, "Golf", words, emptySet(), event = true, lateMin = 600, notWords = notWords)
}
