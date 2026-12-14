package io.valefor.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowseTest {

    private fun node(code: String, taken: Long, video: Boolean = false, carousel: Int = 0): JSONObject {
        val img = JSONObject().put("candidates", JSONArray().put(JSONObject().put("url", "https://cdn/$code.jpg").put("width", 1080).put("height", 1350)))
        val o = JSONObject()
            .put("code", code).put("pk", "1$taken").put("taken_at", taken).put("media_type", if (video) 2 else 1)
            .put("image_versions2", img)
            .put("caption", JSONObject().put("text", "texto {con llaves} y \"comillas\""))
            .put("user", JSONObject().put("pk", "555").put("username", "cuenta.ejemplo").put("full_name", "Nombre Ejemplo")
                .put("profile_pic_url", "https://cdn/pic.jpg").put("is_private", false))
        if (video) o.put("video_versions", JSONArray().put(JSONObject().put("url", "https://cdn/$code.mp4").put("width", 720).put("height", 1280)))
        if (carousel > 0) {
            o.put("media_type", 8)
            o.put("carousel_media", JSONArray().apply { repeat(carousel) { put(JSONObject().put("pk", "9$it").put("image_versions2", img)) } })
        }
        return o
    }

    @Test
    fun `lee las publicaciones incrustadas en la pagina del perfil`() {
        val timeline = JSONObject()
            .put("edges", JSONArray().put(JSONObject().put("node", node("AAA", 100, video = true))).put(JSONObject().put("node", node("BBB", 200, carousel = 3))))
            .put("page_info", JSONObject().put("has_next_page", true))
        val html = """<html><script>{"require":[["x",{"__bbox":{"result":{"data":{"xdt_api__v1__feed__user_timeline_graphql_connection":$timeline}}}}]]}</script>
            <script>{"user":{"pk":"555","username":"cuenta.ejemplo","full_name":"Nombre Ejemplo","profile_pic_url":"https://cdn/pic.jpg","is_private":true}}</script></html>"""

        val tl = ProfileParser.timeline(html)
        assertNotNull(tl)
        val posts = MediaParsers.profileTimeline(tl!!, "perfil")
        assertEquals(listOf("AAA", "BBB"), posts.map { it.shortcode })
        assertTrue(posts[0].items.single().isVideo)
        assertEquals(3, posts[1].items.size)
        assertEquals("cuenta.ejemplo", posts[0].owner)

        val user = ProfileParser.user(html, "Cuenta.Ejemplo")
        assertEquals("555", user?.pk)
        assertEquals("cuenta.ejemplo", user?.username)
        assertEquals("Nombre Ejemplo", user?.fullName)
    }

    @Test
    fun `perfil sin publicaciones ni cuenta`() {
        assertNull(ProfileParser.timeline("<html>Page Not Found</html>"))
        assertNull(ProfileParser.user("<html>Page Not Found</html>", "nadie"))
    }

    @Test
    fun `guardados con paginacion`() {
        val json = JSONObject()
            .put("items", JSONArray().put(JSONObject().put("media", node("CCC", 300))).put(JSONObject().put("media", node("DDD", 400))))
            .put("more_available", true).put("next_max_id", "abc123")
        val page = MediaParsers.savedFeed(json, "guardados")
        assertEquals(listOf("CCC", "DDD"), page.posts.map { it.shortcode })
        assertEquals("abc123", page.nextMaxId)

        val last = MediaParsers.savedFeed(JSONObject().put("items", JSONArray()).put("more_available", false).put("next_max_id", "x"), "guardados")
        assertNull(last.nextMaxId)
    }

    @Test
    fun `favoritos se guardan y avisan de novedades`() {
        val list = listOf(
            Favorite("uno", "1", "Uno", null, newestSeen = 100, newestKnown = 150),
            Favorite("dos", newestSeen = 200, newestKnown = 200),
        )
        val back = FavoritesCodec.decode(FavoritesCodec.encode(list))
        assertEquals(list, back)
        assertTrue(back[0].hasNew)
        assertFalse(back[1].hasNew)
        assertEquals(emptyList<Favorite>(), FavoritesCodec.decode("no es json"))
        assertEquals(emptyList<Favorite>(), FavoritesCodec.decode(null))
    }
}
