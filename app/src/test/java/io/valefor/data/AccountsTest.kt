package io.valefor.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountsTest {

    @Test
    fun cookiesSeParsean() {
        val c = parseCookies("csrftoken=abc; sessionid=123%3Axyz; rur=\"CLN\\054123\"; ig_nrcb=1; =raro; suelto")
        assertEquals("abc", c.first { it.first == "csrftoken" }.second)
        assertEquals("123%3Axyz", c.first { it.first == "sessionid" }.second)
        assertEquals(4, c.size)
    }

    @Test
    fun cuentasIdaYVuelta() {
        val list = listOf(
            Account("1", "uno", "Uno Uno", "https://x/1.jpg", "sessionid=a; ds_user_id=1", 10),
            Account("2", null, "Solo Nombre", null, "ds_user_id=2", 20),
        )
        val back = AccountCodec.decode(AccountCodec.encode(list))
        assertEquals(list, back)
        assertEquals("@uno", back[0].label)
        assertEquals("Solo Nombre", back[1].label)
        assertTrue(back[0].hasSession)
        assertFalse(back[1].hasSession)
    }

    @Test
    fun codecToleraBasura() {
        assertEquals(emptyList<Account>(), AccountCodec.decode("no es json"))
        assertEquals(1, AccountCodec.decode("""[{"id":"7","cookies":"sessionid=z"},{"sin":"id"}]""").size)
    }

    @Test
    fun perfilDesdeLaPaginaDeEditar() {
        val html = """
            <script>{"require":[["X",{"identity":{"claims":["x"],"viewer":"42"}}]],"id":"42","other":1}</script>
            <script type="application/json">{"a":{"user":{"biography":"llaves { y } sueltas \"ojo\"","full_name":"Nombre Ejemplo",
            "id":"42","is_private":true,"profile_pic_url":"https:\/\/cdn\/s.jpg","profile_pic_url_hd":"https:\/\/cdn\/hd.jpg",
            "username":"cuenta.ejemplo"}}}</script>
            <script>{"user":{"id":"99","username":"otra"}}</script>
        """.trimIndent()
        val p = ProfileParser.fromEditPage(html, "42")!!
        assertEquals("cuenta.ejemplo", p.username)
        assertEquals("Nombre Ejemplo", p.fullName)
        assertEquals("https://cdn/hd.jpg", p.picUrl)
        assertNull(ProfileParser.fromEditPage(html, "123"))
    }
}
