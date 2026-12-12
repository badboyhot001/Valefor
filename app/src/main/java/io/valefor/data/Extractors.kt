package io.valefor.data

import kotlinx.coroutines.CancellationException
import org.json.JSONObject

/**
 * Cada extractor es una forma de conseguir un post. La cadena prueba en orden y pasa al siguiente si uno
 * falla: la misma idea de "cadena de respaldo" que usaba Media Saver, pero con fuentes oficiales de
 * Instagram en vez de webs de terceros.
 */
interface PostExtractor {
    val label: String
    fun available(): Boolean
    suspend fun extract(shortcode: String): IgPost
}

/** Principal: API web con tu sesión. Ve todo lo que tu cuenta puede ver, incluidas cuentas privadas que sigues. */
class SessionApiExtractor(private val ig: InstagramClient, private val session: SessionStore) : PostExtractor {
    override val label = "sesión"
    override fun available() = session.isLoggedIn()

    override suspend fun extract(shortcode: String): IgPost {
        val pk = IgLinks.shortcodeToPk(shortcode)
        val json = ig.getJson("${InstagramClient.BASE}/api/v1/media/$pk/info/")
        val item = json.optJSONArray("items")?.optJSONObject(0) ?: throw IgException.NotFound()
        val post = MediaParsers.fromApiItem(item, label)
        return post.copy(shortcode = post.shortcode.ifBlank { shortcode })
    }
}

/** Respaldo: la consulta GraphQL que usa la web para abrir un post. Sirve para posts públicos sin sesión. */
class WebGraphQlExtractor(private val ig: InstagramClient, private val session: SessionStore) : PostExtractor {
    companion object {
        // Si Instagram cambia la consulta, se actualiza aquí (sale en las peticiones de instagram.com/p/...).
        const val DOC_ID = "8845758582119845"
    }

    override val label = "web"
    override fun available() = true

    override suspend fun extract(shortcode: String): IgPost {
        val variables = JSONObject()
            .put("shortcode", shortcode)
            .put("fetch_tagged_user_count", JSONObject.NULL)
            .put("hoisted_comment_id", JSONObject.NULL)
            .put("hoisted_reply_id", JSONObject.NULL)
        val json = ig.postForm(
            "${InstagramClient.BASE}/graphql/query",
            mapOf("doc_id" to DOC_ID, "variables" to variables.toString()),
            mapOf("X-FB-Friendly-Name" to "PolarisPostActionLoadPostQueryQuery"),
        )
        val media = json.optJSONObject("data")?.optJSONObject("xdt_shortcode_media")
            ?: throw if (session.isLoggedIn()) IgException.NotFound() else IgException.NeedsLogin()
        val post = MediaParsers.fromGraphQl(media, label)
        return post.copy(shortcode = post.shortcode.ifBlank { shortcode })
    }
}

class ExtractorChain(private val extractors: List<PostExtractor>) {
    suspend fun extract(shortcode: String): IgPost {
        var firstError: Exception? = null
        for (extractor in extractors) {
            if (!extractor.available()) continue
            try {
                return extractor.extract(shortcode)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IgException.RateLimited) {
                throw e // si Instagram frena, no insistir con otra vía
            } catch (e: IgException.Checkpoint) {
                throw e
            } catch (e: Exception) {
                if (firstError == null) firstError = e
            }
        }
        throw firstError ?: IgException.NeedsLogin()
    }
}
