package io.valefor.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XAccountsTest {

    @Test
    fun `codificar y decodificar cuentas de X conserva todos los campos`() {
        val list = listOf(
            XAccount(
                id = "12345",
                username = "valefor_x",
                fullName = "Valefor X",
                picUrl = "https://pbs.twimg.com/profile_images/1/a.jpg",
                cookies = "auth_token=tok123; ct0=csrf456; twid=u%3D12345",
                addedAt = 1700000000L,
                expired = false,
            ),
            XAccount(
                id = "67890",
                username = null,
                fullName = null,
                picUrl = null,
                cookies = "ct0=solo",
                addedAt = 1700000100L,
                expired = true,
            ),
        )
        val decoded = XAccountCodec.decode(XAccountCodec.encode(list))
        assertEquals(list, decoded)
        assertEquals("@valefor_x", decoded[0].label)
        assertTrue(decoded[0].hasSession)
        assertEquals("Cuenta 67890", decoded[1].label)
        assertFalse(decoded[1].hasSession)
    }

    @Test
    fun `extraer userId de cookie twid codificada y sin codificar`() {
        assertEquals("987654321", XSession.extractUserId("auth_token=a; twid=u%3D987654321; ct0=b"))
        assertEquals("987654321", XSession.extractUserId("twid=\"u=987654321\""))
    }
}
