package app.dayiplayer

/**
 * The app's name: Dayı Player, or TVphile in the Google Play build (gradle -Pplay: the same code under Play's own name, icon
 * and package). The texts say "Dayı Player"; [branded] puts the build's own name in, in every language.
 */
val APP_NAME: String = if (BuildConfig.PLAY) "TVphile" else "Dayı Player"

/** [APP_NAME] in plain letters, for what other programs read: User-Agent, folder and file names, and the name inside a
 *  backup (older versions restore only that). */
val APP_PLAIN_NAME: String = if (BuildConfig.PLAY) "TVphile" else "Dayi Player"

/** Every name the app has had: a backup from any of them restores (Couchwave TV was the Play build's first name). */
val APP_NAMES = listOf("Dayı Player", "Dayi Player", "TVphile", "Couchwave")

fun branded(text: String): String = if (BuildConfig.PLAY) text.replace("Dayı Player", APP_NAME) else text
