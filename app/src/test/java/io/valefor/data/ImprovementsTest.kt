package io.valefor.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer

class ImprovementsTest {

    private val mpd = """
        <?xml version="1.0"?>
        <MPD xmlns="urn:mpeg:dash:schema:mpd:2011" type="static">
          <Period>
            <AdaptationSet contentType="video" mimeType="video/mp4">
              <Representation id="1" bandwidth="900000" width="720" height="1280" codecs="avc1.64001F">
                <BaseURL>https://cdn.example/v720.mp4?a=1&amp;b=2</BaseURL>
              </Representation>
              <Representation id="2" bandwidth="2500000" width="1080" height="1920" codecs="avc1.640028">
                <BaseURL>https://cdn.example/v1080.mp4</BaseURL>
              </Representation>
              <Representation id="3" bandwidth="3000000" width="1080" height="1920" codecs="vp09.00.40.08">
                <BaseURL>https://cdn.example/v1080.webm</BaseURL>
              </Representation>
            </AdaptationSet>
            <AdaptationSet contentType="audio" mimeType="audio/mp4">
              <Representation id="a1" bandwidth="64000" codecs="mp4a.40.5"><BaseURL>https://cdn.example/a64.mp4</BaseURL></Representation>
              <Representation id="a2" bandwidth="128000" codecs="mp4a.40.2"><BaseURL>https://cdn.example/a128.mp4</BaseURL></Representation>
            </AdaptationSet>
          </Period>
        </MPD>
    """.trimIndent()

    @Test
    fun dashEligeElMejorVideoQueSePuedeUnir() {
        val pick = Dash.best(mpd, currentShortSide = 720)
        assertNotNull(pick)
        assertEquals("https://cdn.example/v1080.mp4", pick!!.video.url) // el VP9 no se puede unir en MP4
        assertEquals("https://cdn.example/a128.mp4", pick.audio!!.url)
        assertEquals("https://cdn.example/v720.mp4?a=1&b=2", Dash.parse(mpd).first().url)
    }

    @Test
    fun dashNoSeUsaSiNoMejora() {
        assertNull(Dash.best(mpd, currentShortSide = 1080))
        assertNull(Dash.best("no es xml", currentShortSide = 720))
    }

    @Test
    fun mp4RecibeFecha() {
        // ftyp + moov(mvhd v0) + mdat, mínimo.
        val ftyp = box("ftyp", ByteArray(8))
        val mvhd = box("mvhd", ByteArray(100)) // versión 0, fechas a cero
        val moov = box("moov", mvhd)
        val mdat = box("mdat", ByteArray(16))
        val f = File.createTempFile("valefor", ".mp4").apply { writeBytes(ftyp + moov + mdat) }
        try {
            RandomAccessFile(f, "rw").channel.use { ch -> assertTrue(Mp4Dates.stamp(ch, ch, 1_800_000_000L)) }
            val bytes = f.readBytes()
            val at = ftyp.size + 8 + 8 + 4 // moov(8) + cabecera mvhd(8) + versión/flags(4)
            val creation = ByteBuffer.wrap(bytes, at, 4).int.toLong() and 0xFFFFFFFFL
            assertEquals(1_800_000_000L + 2_082_844_800L, creation)
            assertEquals(ftyp.size + moov.size + mdat.size, bytes.size)
        } finally {
            f.delete()
        }
    }

    @Test
    fun mp4SinMoovNoSeToca() {
        val f = File.createTempFile("valefor", ".mp4").apply { writeBytes(box("ftyp", ByteArray(8))) }
        try {
            RandomAccessFile(f, "rw").channel.use { ch -> assertFalse(Mp4Dates.stamp(ch, ch, 1L)) }
        } finally {
            f.delete()
        }
    }

    @Test
    fun versiones() {
        assertTrue(UpdateChecker.isNewer("0.4.0", "0.3.0"))
        assertTrue(UpdateChecker.isNewer("0.10.0", "0.9.9"))
        assertFalse(UpdateChecker.isNewer("0.4.0", "0.4.0-dev"))
        assertFalse(UpdateChecker.isNewer("0.3.9", "0.4.0"))
        val r = UpdateChecker.parse(
            JSONObject(
                """{"tag_name":"v0.4.0","html_url":"https://github.com/x/y/releases/tag/v0.4.0",
                    "assets":[{"name":"notas.txt","browser_download_url":"https://a/notas.txt"},
                              {"name":"Valefor-0.4.0.apk","browser_download_url":"https://a/Valefor-0.4.0.apk"}]}""",
            ),
        )!!
        assertEquals("0.4.0", r.version)
        assertEquals("https://a/Valefor-0.4.0.apk", r.apkUrl)

        val withNotes = Release("0.11.0", "https://a/v.apk", "https://a/tag", "Mejoras varias")
        assertEquals(withNotes, UpdateChecker.decode(UpdateChecker.encode(withNotes)))
        assertTrue(withNotes.hasDirectApk)
        val pageOnly = Release("0.11.0", "https://a/tag", "https://a/tag", null)
        assertFalse(pageOnly.hasDirectApk)
        val withoutNotes = Release("0.11.1", "https://a/v2.apk", "https://a/tag2", null)
        assertEquals(withoutNotes, UpdateChecker.decode(UpdateChecker.encode(withoutNotes)))
        assertNull(UpdateChecker.decode(null))
        assertNull(UpdateChecker.decode("no-es-json"))
    }

    @Test
    fun reglasActualizadorApk() {
        assertEquals("Valefor-0.11.0.apk", ApkUpdateRules.fileName("v0.11.0"))
        assertEquals("Valefor-0.11.0_beta.apk", ApkUpdateRules.fileName("0.11.0/beta"))
        assertTrue(ApkUpdateRules.isZipHeader(byteArrayOf(0x50, 0x4B, 0x03, 0x04), 4))
        assertFalse(ApkUpdateRules.isZipHeader("<html>".toByteArray(), 6))
        assertFalse(ApkUpdateRules.isZipHeader(byteArrayOf(0x50), 1))
        assertEquals("5.0 / 10.0 MB · 50%", ApkUpdateRules.formatProgress(5L * 1024 * 1024, 10L * 1024 * 1024))
        assertEquals("2.5 MB", ApkUpdateRules.formatProgress((2.5 * 1024 * 1024).toLong(), -1L))
    }

    @Test
    fun cuentaCaducadaNoCuentaComoSesion() {
        val a = Account("1", "uno", null, null, "sessionid=abc; ds_user_id=1", 1, expired = true)
        assertFalse(a.hasSession)
        val back = AccountCodec.decode(AccountCodec.encode(listOf(a))).single()
        assertTrue(back.expired)
        assertEquals("abc", back.sessionCookie)
    }

    private fun box(type: String, content: ByteArray): ByteArray =
        ByteBuffer.allocate(8 + content.size).putInt(8 + content.size).put(type.toByteArray()).put(content).array()
}
