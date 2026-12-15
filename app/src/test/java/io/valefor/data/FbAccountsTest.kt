package io.valefor.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FbAccountsTest {

    @Test
    fun cuentasIdaYVuelta() {
        val list = listOf(
            FbAccount("1", "Uno Uno", "https://x/1.jpg", "xs=a; c_user=1", 10),
            FbAccount("2", null, null, "c_user=2", 20),
        )
        val back = FbAccountCodec.decode(FbAccountCodec.encode(list))
        assertEquals(list, back)
        assertEquals("Uno Uno", back[0].label)
        assertEquals("Cuenta 2", back[1].label)
        assertTrue(back[0].hasSession)
        assertFalse(back[1].hasSession)
    }

    @Test
    fun codecToleraBasura() {
        assertEquals(emptyList<FbAccount>(), FbAccountCodec.decode("no es json"))
        assertEquals(1, FbAccountCodec.decode("""[{"id":"7","cookies":"xs=z"},{"sin":"id"}]""").size)
    }

    @Test
    fun expiradaSinSesion() {
        val a = FbAccount("1", "Uno", null, "xs=a; c_user=1", 10, expired = true)
        assertFalse(a.hasSession)
    }
}
