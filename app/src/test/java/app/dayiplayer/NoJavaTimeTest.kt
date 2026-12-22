package app.dayiplayer

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * GitHub #55: archive playback closed Dayi Player on Android 7 boxes (Amlogic TX9S, Formuler Z8 Pro): java.time only came
 * with Android 8, and Dayi Player runs from Android 7 without desugaring. App and core code use java.util time instead.
 */
class NoJavaTimeTest {

    @Test
    fun noCodeUsesJavaTime() = assertEquals(emptyList<String>(), filesWith(JAVA_TIME))

    /**
     * The legacy build runs on Android 5.1 (Fire OS 5), where these Java 8 calls don't exist: one of them, in the app's
     * diary, closed it at every start. Lint finds the rest: ./gradlew :app:lintLiteRelease -Plegacy.
     */
    @Test
    fun noCodeUsesJavaCallsAndroid5DoesNotHave() = assertEquals(emptyList<String>(), filesWith(ANDROID_7_JAVA))

    private fun filesWith(pattern: Regex): List<String> {
        val roots = listOf(File("src/main/java"), File("../core/src/main/kotlin"))
        return roots.filter { it.isDirectory }.flatMap { root ->
            root.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
                .filter { f -> f.readLines().any { line -> pattern.containsMatchIn(line) && !line.trimStart().startsWith("*") && !line.trimStart().startsWith("//") } }
                .map { it.relativeTo(root).path.replace('\\', '/') }
        }.sorted()
    }

    private companion object {
        // java.time and java.util.Base64 came with Android 8 (API 26); Base64 would crash ClearKey channels there too.
        val JAVA_TIME = Regex("""\bjava\.time\.\w|\bjava\.util\.Base64\b""")

        val ANDROID_7_JAVA = Regex("""\bnewKeySet\b|ThreadLocal\.withInitial|concurrent\.CompletableFuture\b|\bputIfAbsent\(|Character\.UnicodeScript\.|\.codePoints\(\)""")
    }
}
