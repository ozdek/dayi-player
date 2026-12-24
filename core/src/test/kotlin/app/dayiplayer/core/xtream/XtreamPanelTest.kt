package app.dayiplayer.core.xtream

import app.dayiplayer.core.xtream.XtreamPanel.Answer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class XtreamPanelTest {

    @Test
    fun `counts the listed connections`() {
        val body = """{"hak":2,"baglantilar":[{"icerik":"A","sure":10},{"icerik":"B","sure":3}],"catisma":false}"""
        assertEquals(Answer.Connections(2), XtreamPanel.answer(body))
        assertEquals(Answer.Connections(0), XtreamPanel.answer("""{"hak":1,"baglantilar":[]}"""))
    }

    @Test
    fun `asks for a login only on the panel's own answer`() {
        assertEquals(Answer.LoginNeeded, XtreamPanel.answer("""{"hata":"oturum"}"""))
        assertNull(XtreamPanel.answer("""{"hata":"baska"}"""))
        assertNull(XtreamPanel.answer("<html>Not found</html>"))
        assertNull(XtreamPanel.answer("""{"user_info":{}}"""))
        assertNull(XtreamPanel.answer(""))
    }

    @Test
    fun `fills the login form`() {
        val html = """<form method="POST" action="login.php">
            <input type="hidden" name="csrf_token" value="abc123">
            <input type="text" name="email_confirm"><input type="text" name="website">
            <input type="text" name="username"><input type="password" name="password"></form>"""
        assertEquals(
            listOf("csrf_token" to "abc123", "email_confirm" to "", "website" to "", "username" to "u", "password" to "p"),
            XtreamPanel.loginForm(html, "u", "p"),
        )
    }

    @Test
    fun `leaves a captcha and other pages alone`() {
        val captcha = """<input name="username"><input name="password"><input name="captcha">"""
        assertNull(XtreamPanel.loginForm(captcha, "u", "p"))
        assertNull(XtreamPanel.loginForm("<html>Welcome</html>", "u", "p"))
    }

    @Test
    fun `looks on the usual https port first`() {
        assertEquals(listOf("https://a.example", "http://a.example:8080"), XtreamPanel.bases("http://a.example:8080"))
        assertEquals(listOf("https://a.example:8443", "https://a.example"), XtreamPanel.bases("https://a.example:8443"))
        assertEquals(listOf("https://a.example"), XtreamPanel.bases("https://a.example"))
    }
}
