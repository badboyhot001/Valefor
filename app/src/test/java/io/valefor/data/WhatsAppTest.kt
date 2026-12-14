package io.valefor.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppTest {
    @Test
    fun soloFotosYVideos() {
        assertTrue(WaRules.isMedia("AF1QipN3x.jpg"))
        assertTrue(WaRules.isMedia("3EB0C4D2.mp4"))
        assertTrue(WaRules.isMedia("foto.JPEG"))
        assertFalse(WaRules.isMedia(".nomedia"))
        assertFalse(WaRules.isMedia("3EB0C4D2.mp4.tmp"))
        assertFalse(WaRules.isMedia("sin_extension"))
        assertTrue(WaRules.isVideo("a.mp4"))
        assertFalse(WaRules.isVideo("a.jpg"))
    }

    @Test
    fun tipoYNombreEnLaGaleria() {
        assertEquals("video/mp4", WaRules.mime("a.MP4"))
        assertEquals("image/jpeg", WaRules.mime("a.jpg"))
        assertEquals("whatsapp_estado_3EB0.mp4", WaRules.savedName(WaApp.WhatsApp, "3EB0.mp4"))
        assertEquals("wabusiness_estado_ab.jpg", WaRules.savedName(WaApp.Business, "ab.jpg"))
    }

    @Test
    fun carpetaElegida() {
        val wa = WaApp.WhatsApp
        assertTrue(WaRules.covers("primary:Android/media/com.whatsapp/WhatsApp/Media/.Statuses", wa))
        // Una carpeta que la contiene también sirve.
        assertTrue(WaRules.covers("primary:Android/media/com.whatsapp/WhatsApp/Media", wa))
        assertTrue(WaRules.covers("primary:Android/media/com.whatsapp", wa))
        // Otra carpeta, o un nombre que solo empieza igual, no.
        assertFalse(WaRules.covers("primary:Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images", wa))
        assertFalse(WaRules.covers("primary:Android/media/com.whatsapp.w4b", wa))
        assertFalse(WaRules.covers("primary:DCIM", wa))
        assertTrue(WaRules.covers("primary:Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses", WaApp.Business))
    }
}
