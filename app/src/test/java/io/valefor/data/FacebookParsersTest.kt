package io.valefor.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FacebookParsersTest {

    private val videoHtml = """
    <html><head>
    <meta property="og:title" content="Cuenta de Prueba" />
    <meta property="og:description" content="Una publicación de prueba" />
    <meta property="og:image" content="https://scontent.fcdn.net/thumb.jpg" />
    </head><body><script type="application/json">
    {"representations":[
      {"codecs":"avc1.4d401f","height":480,"base_url":"https:\/\/video.fcdn.net\/v1.mp4?a=1&amp;b=2","mime_type":"video\/mp4","segments":[],"representation_id":"1","bandwidth":500000,"width":270},
      {"codecs":"avc1.4d401f","height":1280,"base_url":"https:\/\/video.fcdn.net\/v2.mp4?a=1&amp;b=2","mime_type":"video\/mp4","segments":[],"representation_id":"2","bandwidth":1500000,"width":720},
      {"codecs":"mp4a.40.2","base_url":"https:\/\/video.fcdn.net\/a1.m4a?a=1&amp;b=2","mime_type":"audio\/mp4","segments":[],"representation_id":"3","bandwidth":128000}
    ]}
    </script></body></html>
    """.trimIndent()

    /**
     * Como sirve Facebook la página real de un reel: sin meta og: (esa vista no las trae) y el JSON de las
     * representaciones dentro de un atributo, tal como lo serializa el propio navegador al leer outerHTML
     * (cada comilla del JSON sale escapada como `&quot;`, y el `&` de la URL como `&amp;`).
     */
    private val videoHtmlEscaped = """
    <html><body><div data-sjs="{&quot;representations&quot;:[
      {&quot;codecs&quot;:&quot;avc1.4d401f&quot;,&quot;height&quot;:480,&quot;base_url&quot;:&quot;https://video.fcdn.net/v1.mp4?a=1&amp;b=2&quot;,&quot;mime_type&quot;:&quot;video/mp4&quot;,&quot;segments&quot;:[],&quot;representation_id&quot;:&quot;1&quot;,&quot;bandwidth&quot;:500000,&quot;width&quot;:270},
      {&quot;codecs&quot;:&quot;avc1.4d401f&quot;,&quot;height&quot;:1280,&quot;base_url&quot;:&quot;https://video.fcdn.net/v2.mp4?a=1&amp;b=2&quot;,&quot;mime_type&quot;:&quot;video/mp4&quot;,&quot;segments&quot;:[],&quot;representation_id&quot;:&quot;2&quot;,&quot;bandwidth&quot;:1500000,&quot;width&quot;:720},
      {&quot;codecs&quot;:&quot;mp4a.40.2&quot;,&quot;base_url&quot;:&quot;https://video.fcdn.net/a1.m4a?a=1&amp;b=2&quot;,&quot;mime_type&quot;:&quot;audio/mp4&quot;,&quot;segments&quot;:[],&quot;representation_id&quot;:&quot;3&quot;,&quot;bandwidth&quot;:128000}
    ]}"></div></body></html>
    """.trimIndent()

    private val photoHtml = """
    <html><head>
    <meta property="og:title" content="Otra Cuenta" />
    <meta property="og:image" content="https://scontent.fcdn.net/foto.jpg" />
    </head><body></body></html>
    """.trimIndent()

    private val loginWallHtml = """
    <html><body><form><input name="email"><input name="pass"></form></body></html>
    """.trimIndent()

    /**
     * Como sirve Facebook "facebook.com/<id>" (el propio perfil): sin og:title ni og:image (esta vista no
     * es ni un vídeo ni una foto compartible), el nombre va en el &lt;title&gt; y la foto grande de la
     * cabecera es la única imagen con "t1.6435-9" en toda la página; las demás (amigos, anuncios, "t1.6435-1")
     * no llevan ese sufijo.
     */
    private val profileHtml = """
    <html><head><title>Nombre De Prueba</title></head><body>
    <img src="https://static.fcdn.net/icon.webp">
    <img src="https://scontent.fcdn.net/v/t1.6435-1/amigo_pequeno.jpg">
    <img src="https://scontent.fcdn.net/v/t1.6435-9/foto_grande_del_perfil.jpg?stp=dst-webp">
    <img src="https://scontent.fcdn.net/v/t39.30808-1/foto_de_un_post.jpg">
    </body></html>
    """.trimIndent()

    @Test
    fun `video - arma el manifiesto DASH y elige la mejor calidad`() {
        val post = FacebookParsers.parse(videoHtml, "https://www.facebook.com/reel/123456789/")
        assertEquals("123456789", post.shortcode)
        assertEquals("Cuenta de Prueba", post.owner)
        assertEquals("Facebook", post.source)
        assertEquals("Una publicación de prueba", post.caption)
        assertEquals(1, post.items.size)
        val item = post.items[0]
        assertTrue(item.isVideo)
        assertTrue(item.requiresDash)
        assertNotNull(item.dash)

        val pick = Dash.best(item.dash!!, 0)
        assertNotNull(pick)
        assertEquals(720, pick!!.video.width)
        assertEquals("https://video.fcdn.net/v2.mp4?a=1&b=2", pick.video.url)
        assertNotNull(pick.audio)
        assertEquals("https://video.fcdn.net/a1.m4a?a=1&b=2", pick.audio!!.url)
    }

    @Test
    fun `video real de Facebook - comillas y amp escapados como los sirve el navegador`() {
        val post = FacebookParsers.parse(videoHtmlEscaped, "https://www.facebook.com/reel/123456789/")
        assertEquals("Facebook", post.owner)
        assertNull(post.caption)
        val item = post.items[0]
        assertTrue(item.isVideo)
        val pick = Dash.best(item.dash!!, 0)
        assertNotNull(pick)
        assertEquals(720, pick!!.video.width)
        assertEquals("https://video.fcdn.net/v2.mp4?a=1&b=2", pick.video.url)
        assertNotNull(pick.audio)
    }

    @Test
    fun `foto - sin representaciones de vídeo usa la imagen de og-image`() {
        val post = FacebookParsers.parse(photoHtml, "https://www.facebook.com/photo/?fbid=987654321")
        assertEquals("987654321", post.shortcode)
        assertEquals("Otra Cuenta", post.owner)
        assertNull(post.caption)
        val item = post.items[0]
        assertTrue(!item.isVideo)
        assertEquals("https://scontent.fcdn.net/foto.jpg", item.url)
    }

    @Test(expected = FbException.NeedsLogin::class)
    fun `pagina de login - pide iniciar sesion`() {
        FacebookParsers.parse(loginWallHtml, "https://www.facebook.com/login/")
    }

    @Test(expected = FbException.NotFound::class)
    fun `sin video ni foto - no encontrado`() {
        FacebookParsers.parse("<html><body>nada por aquí</body></html>", "https://www.facebook.com/x/")
    }

    @Test
    fun `perfil propio - nombre del title y foto grande, no la de un amigo o un post`() {
        val (name, pic) = FacebookParsers.parseOwnProfile(profileHtml)
        assertEquals("Nombre De Prueba", name)
        assertEquals("https://scontent.fcdn.net/v/t1.6435-9/foto_grande_del_perfil.jpg?stp=dst-webp", pic)
    }

    @Test
    fun `perfil propio escritorio - saca nombre de CurrentUserInitialData y foto de viewer actor, ignorando titulo generico`() {
        val desktopHtml = """
        <html><head><title>(20+) Facebook</title></head><body>
        <script type="application/json">{"define":[["CurrentUserInitialData",[],{"ACCOUNT_ID":"100001534197022","USER_ID":"100001534197022","NAME":"Rafael Coleman"},270]]}</script>
        <script type="application/json">{"require":[["Relay",{"result":{"data":{"viewer":{"actor":{"id":"100001534197022","profile_picture":{"uri":"https:\/\/scontent.fcdn.net\/v\/t39.30808-1\/avatar_nuevo.jpg"}}}}}}]]}</script>
        </body></html>
        """.trimIndent()

        val (name, pic) = FacebookParsers.parseOwnProfile(desktopHtml, "100001534197022")
        assertEquals("Rafael Coleman", name)
        assertEquals("https://scontent.fcdn.net/v/t39.30808-1/avatar_nuevo.jpg", pic)
    }

    @Test
    fun `historias - extrae varias tarjetas de video DASH y foto desde script JSON de escritorio`() {
        val dashXml = """<?xml version="1.0" encoding="UTF-8"?><MPD><Period><AdaptationSet contentType="video"><Representation bandwidth="500000" codecs="avc1.64001f" mimeType="video/mp4" width="720" height="1280"><BaseURL>https://video.fcdn.net/story_hd.mp4</BaseURL></Representation></AdaptationSet><AdaptationSet contentType="audio"><Representation bandwidth="64000" codecs="mp4a.40.5" mimeType="audio/mp4"><BaseURL>https://video.fcdn.net/story_aud.m4a</BaseURL></Representation></AdaptationSet></Period></MPD>"""
        val escapedDash = dashXml.replace("\"", "\\\"").replace("<", "\\u003C").replace("/", "\\/")
        val storyHtml = """
        <html><head><title>Facebook</title></head><body>
        <script type="application/json" data-sjs>{"require":[["Relay",{"data":{"me":{"unified_stories_buckets":{"edges":[{"node":{"id":"999","story_bucket_owner":{"name":"Resumen"},"unified_stories_with_notes":{"edges":[{"node":{"id":"summary_only"}}]}}}]}}}}]]}</script>
        <script type="application/json" data-sjs>{"require":[["Relay",{"data":{"bucket":{
          "id":"1675117869198367",
          "story_bucket_owner":{"id":"100006462108405","name":"Marcelo Dominguez","profile_picture":{"uri":"https:\/\/scontent.fcdn.net\/avatar.jpg"}},
          "unified_stories_with_notes":{"edges":[
            {"node":{
              "id":"UzpfSVNDOjExMQ==",
              "creation_time":1700000100,
              "story_card_info":{"story_card_id":"111","story_thumbnail":{"uri":"https:\/\/scontent.fcdn.net\/thumb1.jpg"}},
              "attachments":[{"media":{
                "__typename":"Video",
                "width":1080,"height":1920,
                "videoDeliveryResponseFragment":{"videoDeliveryResponseResult":{
                  "dash_manifests":[{"manifest_xml":"$escapedDash"}],
                  "progressive_urls":[
                    {"progressive_url":"https:\/\/scontent.fcdn.net\/story_sd.mp4","metadata":{"quality":"SD"}},
                    {"progressive_url":"https:\/\/scontent.fcdn.net\/story_hd_prog.mp4","metadata":{"quality":"HD"}}
                  ]
                }}
              }}]
            }},
            {"node":{
              "id":"UzpfSVNDOjIyMg==",
              "creation_time":1700000200,
              "story_card_info":{"story_card_id":"222","story_thumbnail":{"uri":"https:\/\/scontent.fcdn.net\/thumb2.jpg"}},
              "attachments":[{"media":{
                "__typename":"Photo",
                "image":{"uri":"https:\/\/scontent.fcdn.net\/foto_historia.jpg","width":1080,"height":1920}
              }}]
            }}
          ]}
        }}}]]}</script>
        </body></html>
        """.trimIndent()

        val url = "https://www.facebook.com/stories/1675117869198367/UzpfSVNDOjExMQ==/?view_single=1"
        val ref = FbLinks.parseStory(url)
        assertNotNull(ref)
        assertEquals("1675117869198367", ref!!.bucketId)
        assertEquals("UzpfSVNDOjExMQ==", ref.cardId)

        val post = FacebookParsers.parse(storyHtml, url)
        assertEquals(PostKind.Stories, post.kind)
        assertEquals("Facebook", post.source)
        assertEquals("1675117869198367", post.shortcode)
        assertEquals("Marcelo Dominguez", post.owner)
        assertEquals("https://scontent.fcdn.net/avatar.jpg", post.ownerPic)
        assertEquals(2, post.items.size)

        val vid = post.items[0]
        assertTrue(vid.isVideo)
        assertEquals("UzpfSVNDOjExMQ==", vid.id)
        assertEquals("historia_111", vid.fileKey)
        assertEquals(1700000100L, vid.takenAt)
        assertEquals("https://scontent.fcdn.net/story_hd_prog.mp4", vid.url)
        assertEquals("https://scontent.fcdn.net/thumb1.jpg", vid.thumbUrl)
        assertTrue(!vid.requiresDash)
        val pick = Dash.best(vid.dash!!, 0)
        assertNotNull(pick)
        assertEquals("https://video.fcdn.net/story_hd.mp4", pick!!.video.url)
        assertEquals("https://video.fcdn.net/story_aud.m4a", pick.audio!!.url)

        val photo = post.items[1]
        assertTrue(!photo.isVideo)
        assertEquals("UzpfSVNDOjIyMg==", photo.id)
        assertEquals("historia_222", photo.fileKey)
        assertEquals("https://scontent.fcdn.net/foto_historia.jpg", photo.url)
        assertEquals(1080, photo.width)
        assertEquals(1920, photo.height)
    }

    @Test
    fun `bandeja de historias de Facebook - filtra vacios y marca vistas`() {
        val trayHtml = """
        <html><body>
        <script type="application/json" data-sjs>{"data":{"me":{"unified_stories_buckets":{"edges":[
          {"node":{
            "id":"100",
            "story_bucket_owner":{"id":"1","name":"Mi Cuenta"},
            "unified_stories_with_notes":{"edges":[]}
          }},
          {"node":{
            "id":"200",
            "story_bucket_owner":{"id":"2","name":"Ana Lopez","placeholder_picture":{"uri":"https:\/\/scontent.fcdn.net\/ana_ph.jpg"}},
            "owner":{"profile_picture":{"uri":"https:\/\/scontent.fcdn.net\/ana.jpg"}},
            "unified_stories_with_notes":{"edges":[
              {"node":{"id":"cardA","creation_time":1000,"story_card_seen_state":{"is_seen_by_viewer":true}}},
              {"node":{"id":"cardB","creation_time":2000,"story_card_seen_state":{"is_seen_by_viewer":false}}}
            ]}
          }},
          {"node":{
            "id":"300",
            "story_bucket_owner":{"id":"3","name":"Luis Perez"},
            "owner":{"profile_picture":{"uri":"https:\/\/scontent.fcdn.net\/luis.jpg"}},
            "unified_stories_with_notes":{"edges":[
              {"node":{"id":"cardC","creation_time":1500,"story_card_seen_state":{"is_seen_by_viewer":true}}}
            ]}
          }}
        ]}}}}</script>
        </body></html>
        """.trimIndent()

        val reels = FacebookParsers.parseStoryTray(trayHtml)
        assertEquals(2, reels.size)

        assertEquals("200", reels[0].userId)
        assertEquals("Ana Lopez", reels[0].username)
        assertEquals("https://scontent.fcdn.net/ana.jpg", reels[0].picUrl)
        assertEquals(2, reels[0].count)
        assertEquals(2000L, reels[0].latestAt)
        assertTrue(!reels[0].seen)
        assertEquals(listOf("cardA", "cardB"), reels[0].mediaIds)

        assertEquals("300", reels[1].userId)
        assertEquals("Luis Perez", reels[1].username)
        assertEquals(1, reels[1].count)
        assertTrue(reels[1].seen)
    }

    @Test
    fun `album de varias fotos de Facebook - extrae todas las fotos, autor y texto ignorando anuncios`() {
        val url = "https://www.facebook.com/monchi.alonso/posts/pfbid0jo2sxar7PYTUQHomz?rdid=xyz"
        assertTrue(FbLinks.prefersDesktop("https://www.facebook.com/share/p/1FffJSZQpE/"))
        assertTrue(FbLinks.prefersDesktop(url))
        assertTrue(!FbLinks.prefersDesktop("https://www.facebook.com/reel/123456789/"))
        assertEquals("pfbid0jo2sxar7PYTUQHomz", FbLinks.postToken(url))

        val albumHtml = """
        <html><head><title>Facebook</title></head><body>
        <script type="application/json">{"rhc_ad":{"attachments":[{"all_subattachments":{"nodes":[{"media":{"__typename":"Photo","viewer_image":{"uri":"https:\/\/scontent.fcdn.net\/anuncio.jpg"}}}]}}]}}</script>
        <script type="application/json">{"data":{"node":{
          "post_id":"29723184273980122",
          "creation_time":1795925580,
          "feedback":{"owning_profile":{"name":"Monchi Negro Alonso","id":"100001458246747"}},
          "comet_sections":{"content":{"story":{"comet_sections":{"message":{"story":{"message":{"text":"Los años pasan"}}}}}}},
          "attachments":[{
            "styles":{"attachment":{
              "url":"https:\/\/www.facebook.com\/monchi.alonso\/posts\/pfbid0jo2sxar7PYTUQHomz",
              "all_subattachments":{"count":2,"nodes":[
                {"media":{"__typename":"Photo","id":"111","viewer_image":{"uri":"https:\/\/scontent.fcdn.net\/foto1.webp?stp=dst-jpg_tt6","width":1440,"height":1440}}},
                {"media":{"__typename":"Photo","id":"222","viewer_image":{"uri":"https:\/\/scontent.fcdn.net\/foto2.webp?stp=dst-jpg_tt6","width":1440,"height":1440}}}
              ]}
            }}
          }]
        }}}</script>
        </body></html>
        """.trimIndent()

        val post = FacebookParsers.parse(albumHtml, url)
        assertEquals("Facebook", post.source)
        assertEquals("29723184273980122", post.shortcode)
        assertEquals("Monchi Negro Alonso", post.owner)
        assertEquals("Los años pasan", post.caption)
        assertEquals(1795925580L, post.takenAt)
        assertEquals(2, post.items.size)
        assertEquals("https://scontent.fcdn.net/foto1.webp?stp=dst-jpg_tt6", post.items[0].url)
        assertEquals("https://scontent.fcdn.net/foto2.webp?stp=dst-jpg_tt6", post.items[1].url)
        assertEquals(1440, post.items[0].width)
    }
}
