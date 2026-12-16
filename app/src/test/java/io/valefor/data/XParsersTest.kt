package io.valefor.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XParsersTest {

    @Test
    fun `enlaces de X y Twitter reconocidos correctamente`() {
        val shared = "Mira esto https://x.com/nasa/status/1850241893640532379?s=46"
        assertTrue(XLinks.matches(shared))
        assertEquals("https://x.com/nasa/status/1850241893640532379?s=46", XLinks.findUrl(shared))
        assertEquals("1850241893640532379", XLinks.statusId(shared))
        assertEquals("20", XLinks.statusId("https://twitter.com/jack/status/20"))
        assertEquals("9999", XLinks.statusId("https://mobile.twitter.com/i/web/status/9999"))
        assertTrue(XLinks.isShortLink("https://t.co/abc123XYZ"))
        assertTrue(XLinks.syndicationToken("20").isNotEmpty())
    }

    @Test
    fun `origPhotoUrl pide resolucion original sin perder el formato`() {
        assertEquals(
            "https://pbs.twimg.com/media/Abc123?format=jpg&name=orig",
            XParsers.origPhotoUrl("https://pbs.twimg.com/media/Abc123.jpg"),
        )
        assertEquals(
            "https://pbs.twimg.com/media/Abc123?format=png&name=orig",
            XParsers.origPhotoUrl("https://pbs.twimg.com/media/Abc123?format=png&name=small"),
        )
    }

    @Test
    fun `syndication publica - extrae fotos y video en maxima calidad`() {
        val json = JSONObject(
            """
            {
              "__typename": "Tweet",
              "id_str": "1850241893640532379",
              "text": "Foto y video de prueba https://t.co/xyz999",
              "created_at": "2024-10-26T18:00:00.000Z",
              "user": {
                "id_str": "11348282",
                "screen_name": "nasa",
                "profile_image_url_https": "https://pbs.twimg.com/profile_images/1/logo_normal.jpg"
              },
              "mediaDetails": [
                {
                  "id_str": "101",
                  "type": "photo",
                  "media_url_https": "https://pbs.twimg.com/media/FotoUno.jpg",
                  "original_info": {"width": 2048, "height": 1365}
                },
                {
                  "id_str": "102",
                  "type": "video",
                  "media_url_https": "https://pbs.twimg.com/ext_tw_video_thumb/102/pu/img/thumb.jpg",
                  "original_info": {"width": 1280, "height": 720},
                  "video_info": {
                    "variants": [
                      {"content_type": "application/x-mpegURL", "url": "https://video.twimg.com/v.m3u8"},
                      {"content_type": "video/mp4", "bitrate": 432000, "url": "https://video.twimg.com/low.mp4"},
                      {"content_type": "video/mp4", "bitrate": 2176000, "url": "https://video.twimg.com/hd.mp4"}
                    ]
                  }
                }
              ]
            }
            """.trimIndent(),
        )
        val res = XParsers.fromSyndication(json)
        assertTrue(res is XParsers.PublicResult.Found)
        val post = (res as XParsers.PublicResult.Found).post
        assertEquals("X", post.source)
        assertEquals("nasa", post.owner)
        assertEquals("https://pbs.twimg.com/profile_images/1/logo_400x400.jpg", post.ownerPic)
        assertEquals("Foto y video de prueba", post.caption)
        assertEquals(2, post.items.size)

        assertFalse(post.items[0].isVideo)
        assertEquals("https://pbs.twimg.com/media/FotoUno?format=jpg&name=orig", post.items[0].url)
        assertTrue(post.items[1].isVideo)
        assertEquals("https://video.twimg.com/hd.mp4", post.items[1].url)
    }

    @Test
    fun `syndication distingue post solo de texto frente a restringido`() {
        val textOnly = JSONObject("""{"__typename":"Tweet","id_str":"20","text":"hola","user":{"screen_name":"jack"}}""")
        assertEquals(XParsers.PublicResult.NoMedia, XParsers.fromSyndication(textOnly))

        val tombstone = JSONObject("""{"__typename":"TweetTombstone","tombstone":{"text":"contenido sensible"}}""")
        assertEquals(XParsers.PublicResult.Restricted, XParsers.fromSyndication(tombstone))
    }

    @Test
    fun `graphql con sesion - extrae video, usuario en core y texto largo`() {
        val gql = """
        {
          "data": {
            "threaded_conversation_with_injections_v2": {
              "instructions": [{
                "entries": [{
                  "content": {
                    "itemContent": {
                      "tweet_results": {
                        "result": {
                          "__typename": "TweetWithVisibilityResults",
                          "tweet": {
                            "rest_id": "2000123456",
                            "core": {
                              "user_results": {
                                "result": {
                                  "rest_id": "555",
                                  "core": {"screen_name": "cuenta_privada", "name": "Privada"},
                                  "avatar": {"image_url": "https://pbs.twimg.com/profile_images/5/pic_normal.jpg"}
                                }
                              }
                            },
                            "note_tweet": {"note_tweet_results": {"result": {"text": "Texto largo del post"}}},
                            "legacy": {
                              "created_at": "Sat Oct 26 18:00:00 +0000 2024",
                              "full_text": "Texto corto...",
                              "extended_entities": {
                                "media": [{
                                  "id_str": "777",
                                  "type": "animated_gif",
                                  "media_url_https": "https://pbs.twimg.com/tweet_video_thumb/777.jpg",
                                  "original_info": {"width": 480, "height": 480},
                                  "video_info": {
                                    "variants": [{"content_type": "video/mp4", "bitrate": 0, "url": "https://video.twimg.com/tweet_video/777.mp4"}]
                                  }
                                }]
                              }
                            }
                          }
                        }
                      }
                    }
                  }
                }]
              }]
            }
          }
        }
        """.trimIndent()

        val post = XParsers.fromGraphQl(gql, "2000123456")
        assertNotNull(post)
        assertEquals("cuenta_privada", post!!.owner)
        assertEquals("Texto largo del post", post.caption)
        assertEquals(1, post.items.size)
        assertTrue(post.items[0].isVideo)
        assertEquals("https://video.twimg.com/tweet_video/777.mp4", post.items[0].url)
    }

    @Test
    fun `perfil propio desde INITIAL_STATE`() {
        val raw = """{"entities":{"users":{"entities":{"12345":{"screen_name":"mi_usuario","name":"Mi Nombre","profile_image_url_https":"https://pbs.twimg.com/p/1_normal.jpg"}}}}}"""
        val (user, name, pic) = XParsers.parseOwnProfile(raw, "12345")
        assertEquals("mi_usuario", user)
        assertEquals("Mi Nombre", name)
        assertEquals("https://pbs.twimg.com/p/1_400x400.jpg", pic)
    }

    @Test
    fun `perfil propio desde pagina i-user con og-title y og-image`() {
        val (user, name, pic) = XParsers.parseProfilePage(
            finalUrl = "https://x.com/BMuscle002",
            ogTitle = "BodyMuscle002 (@BMuscle002) en X",
            ogImage = "https://pbs.twimg.com/profile_images/1757214381786415105/-7l0wQBy_400x400.jpg",
        )
        assertEquals("BMuscle002", user)
        assertEquals("BodyMuscle002", name)
        assertEquals("https://pbs.twimg.com/profile_images/1757214381786415105/-7l0wQBy_400x400.jpg", pic)
    }

    @Test
    fun `snapshot de pagina X con video HLS y sin duplicar el poster como foto`() {
        val post = XParsers.fromPageSnapshot(
            tweetId = "2132944807244767233",
            finalUrl = "https://x.com/CmMathias23/status/2132944807244767233",
            ogTitle = "Mathias (@CmMathias23) en X",
            ogDesc = "Video de prueba",
            publishedTime = "2026-12-15T21:04:04.000Z",
            avatarUrl = "https://pbs.twimg.com/profile_images/2094503178691551233/v2S0VUue_normal.jpg",
            videoUrl = "https://video.twimg.com/amplify_video/2132944760612528128/pl/EfYx0IquLkFCmcLt.m3u8?tag=29",
            videoPoster = "https://pbs.twimg.com/media/HZm99XsWMAA89t7?format=jpg&name=medium",
            photoUrls = listOf("https://pbs.twimg.com/media/HZm99XsWMAA89t7?format=jpg&name=medium"),
        )
        assertNotNull(post)
        assertEquals("CmMathias23", post!!.owner)
        assertEquals("https://pbs.twimg.com/profile_images/2094503178691551233/v2S0VUue_400x400.jpg", post.ownerPic)
        assertEquals(1, post.items.size)
        assertTrue(post.items[0].isVideo)
        assertTrue(post.items[0].url.endsWith(".m3u8?tag=29"))
    }

    @Test
    fun `hls master y segmentos fMP4 de X`() {
        val master = """
            #EXTM3U
            #EXT-X-VERSION:6
            #EXT-X-MEDIA:NAME="Audio",TYPE=AUDIO,GROUP-ID="audio-32000",URI="/amplify_video/1/pl/mp4a/32000/a32.m3u8"
            #EXT-X-MEDIA:NAME="Audio",TYPE=AUDIO,GROUP-ID="audio-128000",URI="/amplify_video/1/pl/mp4a/128000/a128.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=287516,RESOLUTION=320x568,AUDIO="audio-32000"
            /amplify_video/1/pl/avc1/320x568/v320.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=4262002,RESOLUTION=1080x1920,AUDIO="audio-128000"
            /amplify_video/1/pl/avc1/1080x1920/v1080.m3u8
        """.trimIndent()
        val pick = Hls.pickMaster(master, "https://video.twimg.com/amplify_video/1/pl/master.m3u8?tag=29", maxQuality = true)
        assertNotNull(pick)
        assertEquals("https://video.twimg.com/amplify_video/1/pl/avc1/1080x1920/v1080.m3u8", pick!!.videoPlaylist)
        assertEquals("https://video.twimg.com/amplify_video/1/pl/mp4a/128000/a128.m3u8", pick.audioPlaylist)
        assertEquals(1080, pick.width)
        assertEquals(1920, pick.height)

        val media = """
            #EXTM3U
            #EXT-X-MAP:URI="/amplify_video/1/vid/0/0/init.mp4"
            #EXTINF:3.000,
            /amplify_video/1/vid/0/3000/seg1.m4s
            #EXTINF:2.000,
            /amplify_video/1/vid/3000/5000/seg2.m4s
            #EXT-X-ENDLIST
        """.trimIndent()
        val segs = Hls.parseSegments(media, pick.videoPlaylist)
        assertEquals(
            listOf(
                "https://video.twimg.com/amplify_video/1/vid/0/0/init.mp4",
                "https://video.twimg.com/amplify_video/1/vid/0/3000/seg1.m4s",
                "https://video.twimg.com/amplify_video/1/vid/3000/5000/seg2.m4s",
            ),
            segs,
        )
    }
}
