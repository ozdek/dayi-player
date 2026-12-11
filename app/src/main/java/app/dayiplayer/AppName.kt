package app.dayiplayer

/**
 * The app's name: Dayi Player, or TVphile in the Google Play build (gradle -Pplay: the same code under Play's own name, icon
 * and package). The texts say "Dayi Player"; [branded] puts the build's own name in, in every language.
 */
val APP_NAME: String = if (BuildConfig.PLAY) "TVphile" else "Dayi Player"

/** Every name the app has had: a backup from any of them restores (Couchwave TV was the Play build's first name). */
val APP_NAMES = listOf("Dayi Player", "TVphile", "Couchwave")

fun branded(text: String): String = if (BuildConfig.PLAY) text.replace("Dayi Player", APP_NAME) else text
