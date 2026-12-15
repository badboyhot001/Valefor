package io.valefor.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaParsersTest {

    private val apiCarousel = """
    {
      "code": "CAR0USEL001",
      "taken_at": 1700000000,
      "media_type": 8,
      "user": {"username": "valefor_test", "profile_pic_url": "https://cdn/pic.jpg"},
      "caption": null,
      "carousel_media": [
        {
          "media_type": 1,
          "image_versions2": {"candidates": [
            {"url": "https://cdn/img_1080.jpg", "width": 1080, "height": 1350},
            {"url": "https://cdn/img_640.jpg", "width": 640, "height": 800},
            {"url": "https://cdn/img_320.jpg", "width": 320, "height": 400},
            {"url": "https://cdn/img_150.jpg", "width": 150, "height": 150}
          ]}
        },
        {
          "media_type": 2,
          "image_versions2": {"candidates": [{"url": "https://cdn/cover.jpg", "width": 720, "height": 1280}]},
          "video_versions": [
            {"url": "https://cdn/v_480.mp4", "width": 480, "height": 854},
            {"url": "https://cdn/v_720.mp4", "width": 720, "height": 1280}
          ]
        }
      ]
    }
    """.trimIndent()

    @Test
    fun `api v1 carrusel - elige la mejor calidad y una miniatura ligera`() {
        val post = MediaParsers.fromApiItem(JSONObject(apiCarousel), "sesión")
        assertEquals("CAR0USEL001", post.shortcode)
        assertEquals("valefor_test", post.owner)
        assertNull(post.caption) // JSON null no debe volverse "null"
        assertEquals(2, post.items.size)

        val photo = post.items[0]
        assertFalse(photo.isVideo)
        assertEquals("https://cdn/img_1080.jpg", photo.url)
        assertEquals("https://cdn/img_320.jpg", photo.thumbUrl)

        val video = post.items[1]
        assertTrue(video.isVideo)
        assertEquals(1, video.index)
        assertEquals("https://cdn/v_720.mp4", video.url)
        assertEquals("https://cdn/cover.jpg", video.thumbUrl)
    }

    @Test
    fun `api v1 reel suelto`() {
        val json = JSONObject(
            """
            {"code":"REEL0000001","media_type":2,"user":{"username":"x"},"caption":{"text":"hola"},
             "image_versions2":{"candidates":[{"url":"https://cdn/c.jpg","width":640,"height":1136}]},
             "video_versions":[{"url":"https://cdn/r.mp4","width":720,"height":1280}]}
            """.trimIndent(),
        )
        val post = MediaParsers.fromApiItem(json, "sesión")
        assertEquals(1, post.items.size)
        assertTrue(post.items[0].isVideo)
        assertEquals("hola", post.caption)
    }

    @Test
    fun `graphql sidecar`() {
        val json = JSONObject(
            """
            {"shortcode":"GQL00000001","taken_at_timestamp":1700000000,"owner":{"username":"pub"},
             "edge_media_to_caption":{"edges":[{"node":{"text":"texto"}}]},
             "edge_sidecar_to_children":{"edges":[
               {"node":{"is_video":false,"display_url":"https://cdn/d1.jpg","dimensions":{"width":1080,"height":1080},
                 "display_resources":[{"src":"https://cdn/d1_640.jpg","config_width":640,"config_height":640},
                                      {"src":"https://cdn/d1_1080.jpg","config_width":1080,"config_height":1080}]}},
               {"node":{"is_video":true,"display_url":"https://cdn/d2.jpg","video_url":"https://cdn/v2.mp4",
                 "dimensions":{"width":720,"height":1280}}}
             ]}}
            """.trimIndent(),
        )
        val post = MediaParsers.fromGraphQl(json, "web")
        assertEquals("pub", post.owner)
        assertEquals("texto", post.caption)
        assertEquals(2, post.items.size)
        assertEquals("https://cdn/d1_1080.jpg", post.items[0].url)
        assertEquals("https://cdn/v2.mp4", post.items[1].url)
        assertEquals(1, post.items[1].index)
    }

    @Test
    fun `bandeja - no vistas primero y luego por fecha`() {
        val json = JSONObject(
            """
            {"tray":[
              {"id":1,"latest_reel_media":100,"seen":100,"media_count":2,"media_ids":[4050053551779834794,4050230060223190444],"user":{"pk":1,"username":"vista","profile_pic_url":"p1"}},
              {"id":2,"latest_reel_media":200,"seen":0,"media_count":3,"user":{"pk":"2","username":"nueva_vieja"}},
              {"id":3,"latest_reel_media":300,"seen":250,"media_count":1,"user":{"pk":3,"username":"nueva_reciente"}},
              {"id":"live_x","broadcast":{}}
            ]}
            """.trimIndent(),
        )
        val tray = MediaParsers.trayReels(json)
        assertEquals(listOf("nueva_reciente", "nueva_vieja", "vista"), tray.map { it.username })
        assertTrue(tray.last().seen)
        // Ids de 19 cifras sin perder precisión (como double se redondearían).
        assertEquals(listOf("4050053551779834794", "4050230060223190444"), tray.last().mediaIds)
        assertEquals("2", tray[1].userId)
        assertNull(tray[1].picUrl)
    }

    @Test
    fun `historias de una cuenta con nombres de archivo propios`() {
        val json = JSONObject(
            """
            {"reels":{"42":{"id":42,"latest_reel_media":1700000600,"user":{"username":"amiga","profile_pic_url":"pp"},
              "items":[
                {"pk":"111","taken_at":1700000000,"media_type":1,
                 "image_versions2":{"candidates":[{"url":"https://cdn/s1.jpg","width":1080,"height":1920}]}},
                {"pk":"222","taken_at":1700000600,"media_type":2,
                 "image_versions2":{"candidates":[{"url":"https://cdn/s2.jpg","width":720,"height":1280}]},
                 "video_versions":[{"url":"https://cdn/s2.mp4","width":720,"height":1280}]}
              ]}}}
            """.trimIndent(),
        )
        val reel = MediaParsers.reelFrom(json, "42")!!
        val post = MediaParsers.storyReel(reel, PostKind.Stories, "sesión")
        assertEquals("amiga", post.owner)
        assertEquals(PostKind.Stories, post.kind)
        assertEquals(listOf("111", "222"), post.items.map { it.id })
        assertTrue(post.items[1].isVideo)
        assertTrue(post.items[0].fileKey!!.startsWith("historia_2023"))
        assertTrue(post.items[1].fileKey!!.endsWith("_222"))
    }

    @Test
    fun `historias armadas desde archivos sueltos, en orden de publicación`() {
        val later = JSONObject(
            """{"pk":"2","taken_at":1700000600,"media_type":2,
               "image_versions2":{"candidates":[{"url":"https://cdn/b.jpg","width":720,"height":1280}]},
               "video_versions":[{"url":"https://cdn/b.mp4","width":720,"height":1280}]}""",
        )
        val earlier = JSONObject(
            """{"pk":"1","taken_at":1700000000,"media_type":1,
               "image_versions2":{"candidates":[{"url":"https://cdn/a.jpg","width":1080,"height":1920}]}}""",
        )
        val post = MediaParsers.storyPost(listOf(later, earlier), "42", "amiga", null, source = "sesión")
        assertEquals(listOf("1", "2"), post.items.map { it.id })
        assertEquals(listOf(0, 1), post.items.map { it.index })
        assertEquals(1700000600L, post.takenAt)
        assertEquals(PostKind.Stories, post.kind)
    }

    @Test
    fun `destacada desde HTML SSR de Instagram`() {
        val html = """
        <html><body><script type="application/json">{"data":{"xdt_api__v1__feed__reels_media__connection":{"edges":[{"node":{
          "id":"highlight:17974234463593341",
          "title":"Entreno",
          "user":{"pk":"3993271748","username":"mi40_gym","profile_pic_url":"https://cdn/avatar.jpg"},
          "items":[
            {"pk":"3160768695153124861","taken_at":1691013009,"media_type":1,
             "image_versions2":{"candidates":[{"url":"https://cdn/h1.jpg","width":1080,"height":1920}]}},
            {"pk":"3160768695153124862","taken_at":1691013100,"media_type":2,
             "image_versions2":{"candidates":[{"url":"https://cdn/h2.jpg","width":720,"height":1280}]},
             "video_versions":[{"url":"https://cdn/h2.mp4","width":720,"height":1280}]}
          ]
        }}]}}}</script></body></html>
        """.trimIndent()
        val node = ProfileParser.highlightReel(html, "highlight:17974234463593341")!!
        val post = MediaParsers.storyReel(node, PostKind.Highlight, "sesión")
        assertEquals(PostKind.Highlight, post.kind)
        assertEquals("mi40_gym", post.owner)
        assertEquals("https://cdn/avatar.jpg", post.ownerPic)
        assertEquals("Entreno", post.caption)
        assertEquals(2, post.items.size)
        assertFalse(post.items[0].isVideo)
        assertTrue(post.items[1].isVideo)
        assertTrue(post.items[0].fileKey!!.startsWith("destacada_"))
    }

    @Test
    fun `destacada en formato lista y sin historias`() {
        val highlight = JSONObject(
            """{"reels_media":[{"id":"highlight:9","title":"Viajes","user":{"username":"yo"},"items":[]}]}""",
        )
        val post = MediaParsers.storyReel(MediaParsers.reelFrom(highlight, "highlight:9")!!, PostKind.Highlight, "sesión")
        assertEquals("Viajes", post.caption)
        assertTrue(post.items.isEmpty())
        assertNull(MediaParsers.reelFrom(JSONObject("""{"reels":{},"status":"ok"}"""), "42"))
    }

    @Test(expected = IgException.Parse::class)
    fun `sin archivos es error de formato`() {
        MediaParsers.fromApiItem(JSONObject("""{"code":"X","user":{"username":"x"}}"""), "sesión")
    }
}
