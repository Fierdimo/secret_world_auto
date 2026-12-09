package com.secretworld.auto.core.data

import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.VoiceLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Una imagen para cada sitio que no traiga la suya: es lo que da vida a la
 * lista y al mapa, y lo que deja reconocer el sitio al llegar.
 *
 * Por orden de fiabilidad:
 * 1. Un sitio para ver: la foto de **su** artículo de Wikipedia —buscado por
 *    el nombre y comprobado que está ahí mismo, no un homónimo de otra
 *    ciudad—, en el idioma de la app y si no en inglés.
 * 2. Si no hay artículo, la foto de Wikimedia Commons hecha más cerca del
 *    punto, a unos pasos.
 * 3. Un negocio, o lo que no tenga foto: su inicial. Era la vista de satélite
 *    de Mapbox, que ya no se usa; una foto de lo que hay al lado diría algo
 *    falso.
 *
 * Lo encontrado se recuerda en [memory]: no se busca dos veces.
 */
class PlaceImages(
    private val memory: Memory,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build(),
) {

    /** Dónde se guardan las imágenes encontradas, por id del sitio. */
    interface Memory {
        fun get(id: String): String?
        fun put(id: String, url: String)
    }

    /**
     * La imagen de [place], o `null` si no hay ninguna: entonces, su inicial. La que
     * traiga se comprueba antes: las del catálogo a veces no existen, y entonces
     * el sitio se quedaba con su inicial.
     */
    suspend fun find(place: Place, language: VoiceLanguage): String? = withContext(Dispatchers.IO) {
        memory.get(KEY + place.id)?.let { return@withContext it }
        place.imageUrl?.takeIf(::loads)?.let { own ->
            memory.put(KEY + place.id, own)
            return@withContext own
        }
        val sight = place.kind == null
        val found = if (sight) photoOf(place, language) else null
        found?.also { memory.put(KEY + place.id, it) }
    }

    /**
     * Quién hizo la foto y con qué licencia, si es de Wikimedia: "Jane Doe ·
     * CC BY-SA 4.0". Casi todas piden que se diga; `null` si no es de allí o
     * no se pudo saber. Lo averiguado se recuerda, como la imagen.
     */
    suspend fun credit(url: String): String? = withContext(Dispatchers.IO) {
        memory.get(CREDIT + url)?.let { return@withContext it.ifEmpty { null } }
        val file = WikimediaFile.of(url) ?: return@withContext null
        // Sin red no se recuerda nada: se vuelve a intentar la próxima vez.
        val found = runCatching { creditOf(file) }.getOrElse { return@withContext null }
        memory.put(CREDIT + url, found.orEmpty())
        found
    }

    private fun creditOf(file: WikimediaFile): String? {
        val url = "https://${file.host}/w/api.php".toHttpUrl().newBuilder()
            .addQueryParameter("action", "query")
            .addQueryParameter("titles", "File:${file.name}")
            .addQueryParameter("prop", "imageinfo")
            .addQueryParameter("iiprop", "extmetadata")
            .addQueryParameter("iiextmetadatafilter", "Artist|LicenseShortName")
            .addQueryParameter("format", "json")
            .build().toString()
        val page = json.parseToJsonElement(get(url)).jsonObject["query"]?.jsonObject?.get("pages")?.jsonObject
            ?.values?.firstOrNull()?.jsonObject ?: return null
        val meta = page["imageinfo"]?.jsonArray?.firstOrNull()?.jsonObject?.get("extmetadata")?.jsonObject ?: return null
        fun field(name: String) = meta[name]?.jsonObject?.get("value")?.jsonPrimitive?.content
        return creditLine(field("Artist"), field("LicenseShortName"))
    }

    private fun photoOf(place: Place, language: VoiceLanguage): String? =
        runCatching { articlePhoto(place, language.code) }.getOrNull()
            ?: runCatching { articlePhoto(place, "en") }.getOrNull().takeIf { language != VoiceLanguage.ENGLISH }
            ?: runCatching { commonsNear(place.position) }.getOrNull()

    /** La foto del artículo que se llama así y está ahí: a menos de [ARTICLE_RADIUS_M]. */
    private fun articlePhoto(place: Place, lang: String): String? {
        val url = "https://$lang.wikipedia.org/w/api.php".toHttpUrl().newBuilder()
            .addQueryParameter("action", "query")
            .addQueryParameter("generator", "search")
            .addQueryParameter("gsrsearch", place.name)
            .addQueryParameter("gsrlimit", "5")
            .addQueryParameter("prop", "pageimages|coordinates|pageprops")
            .addQueryParameter("ppprop", "wikibase_item")
            .addQueryParameter("pithumbsize", THUMB.toString())
            .addQueryParameter("format", "json")
            .build().toString()
        val pages = json.parseToJsonElement(get(url)).jsonObject["query"]?.jsonObject?.get("pages")?.jsonObject ?: return null
        val page = pages.values.map { it.jsonObject }
            .sortedBy { it["index"]?.jsonPrimitive?.content?.toIntOrNull() ?: Int.MAX_VALUE }
            .firstOrNull { page -> page.near(place.position, ARTICLE_RADIUS_M) }
            ?: return null
        // Primero la imagen que Wikidata da como la del sitio: suele ser una foto
        // *de* él. La del artículo es a menudo una vista *desde* él —"Cartagena
        // desde el cerro de La Popa"—, que no deja reconocerlo al llegar.
        val item = page["pageprops"]?.jsonObject?.get("wikibase_item")?.jsonPrimitive?.content
        return item?.let { runCatching { wikidataImage(it) }.getOrNull() } ?: page.thumbnail()
    }

    /** La imagen (P18) del elemento de Wikidata, ya en miniatura. */
    private fun wikidataImage(item: String): String? {
        val url = "https://www.wikidata.org/w/api.php".toHttpUrl().newBuilder()
            .addQueryParameter("action", "wbgetclaims")
            .addQueryParameter("entity", item)
            .addQueryParameter("property", "P18")
            .addQueryParameter("format", "json")
            .build().toString()
        val file = json.parseToJsonElement(get(url)).jsonObject["claims"]?.jsonObject?.get("P18")?.jsonArray
            ?.firstOrNull()?.jsonObject?.get("mainsnak")?.jsonObject?.get("datavalue")?.jsonObject?.get("value")
            ?.jsonPrimitive?.content ?: return null
        return "https://commons.wikimedia.org/wiki/Special:FilePath/".toHttpUrl().newBuilder()
            .addPathSegment(file.replace(' ', '_'))
            .addQueryParameter("width", THUMB.toString())
            .build().toString()
    }

    /** La foto de Commons hecha más cerca del punto, que no sea un mapa ni un logo. */
    private fun commonsNear(at: Coordinates): String? {
        val url = "https://commons.wikimedia.org/w/api.php".toHttpUrl().newBuilder()
            .addQueryParameter("action", "query")
            .addQueryParameter("generator", "geosearch")
            .addQueryParameter("ggsnamespace", "6")
            .addQueryParameter("ggscoord", "${at.latitude}|${at.longitude}")
            .addQueryParameter("ggsradius", COMMONS_RADIUS_M.toString())
            .addQueryParameter("ggslimit", "8")
            .addQueryParameter("prop", "imageinfo")
            .addQueryParameter("iiprop", "url")
            .addQueryParameter("iiurlwidth", THUMB.toString())
            .addQueryParameter("format", "json")
            .build().toString()
        val pages = json.parseToJsonElement(get(url)).jsonObject["query"]?.jsonObject?.get("pages")?.jsonObject ?: return null
        return pages.values.map { it.jsonObject }
            .sortedBy { it["index"]?.jsonPrimitive?.content?.toIntOrNull() ?: Int.MAX_VALUE }
            .filterNot { page -> NOT_A_PHOTO.any { page["title"]?.jsonPrimitive?.content.orEmpty().contains(it, ignoreCase = true) } }
            .firstNotNullOfOrNull { page ->
                page["imageinfo"]?.jsonArray?.firstOrNull()?.jsonObject?.get("thumburl")?.jsonPrimitive?.content
            }
    }

    /** Si la imagen responde: el primer byte basta. */
    private fun loads(url: String): Boolean = runCatching {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).header("Range", "bytes=0-0").build()
        client.newCall(request).execute().use { it.code == 200 || it.code == 206 }
    }.getOrDefault(false)

    private fun JsonObject.thumbnail(): String? = this["thumbnail"]?.jsonObject?.get("source")?.jsonPrimitive?.content

    private fun JsonObject.near(at: Coordinates, meters: Double): Boolean {
        val point = this["coordinates"]?.jsonArray?.firstOrNull()?.jsonObject ?: return false
        val lat = point["lat"]?.jsonPrimitive?.doubleOrNull ?: return false
        val lon = point["lon"]?.jsonPrimitive?.doubleOrNull ?: return false
        return at.distanceTo(Coordinates(lat, lon)) <= meters
    }

    private fun get(url: String): String {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        client.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            return response.body.string()
        }
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        const val USER_AGENT = "SecretWorldAuto/0.1 (https://sworld.co.uk; bench build)"
        const val THUMB = 480
        /**
         * Cambia cuando cambia cómo se eligen: lo guardado con el criterio anterior no
         * vale. v3: sin las vistas de satélite de Mapbox.
         */
        const val KEY = "v3:"
        const val CREDIT = "credit:"
        const val ARTICLE_RADIUS_M = 1_500.0
        const val COMMONS_RADIUS_M = 120
        /** Ficheros de Commons que no son una foto del sitio. */
        val NOT_A_PHOTO = listOf(".svg", "map", "mapa", "logo", "plano", "escudo", "flag", "bandera")
    }
}

/**
 * Un fichero de Wikimedia sacado de la dirección de su imagen, y en qué wiki
 * vive: casi siempre Commons, pero un artículo puede usar una foto subida solo
 * a su Wikipedia.
 */
internal data class WikimediaFile(val name: String, val host: String) {
    companion object {
        /**
         * Entiende las dos formas que usa la app: `commons.wikimedia.org/wiki/Special:FilePath/X.jpg`
         * y `upload.wikimedia.org/wikipedia/<wiki>/[thumb/]a/ab/X.jpg[/480px-X.jpg]` (o `thumb.wikimedia.org`).
         */
        fun of(url: String): WikimediaFile? {
            val parsed = url.toHttpUrlOrNull() ?: return null
            val path = parsed.pathSegments
            if (parsed.host == "commons.wikimedia.org") {
                val at = path.indexOf("Special:FilePath")
                return path.getOrNull(at + 1)?.takeIf { at >= 0 && it.isNotBlank() }?.let { WikimediaFile(it, COMMONS) }
            }
            if (parsed.host !in UPLOAD_HOSTS || path.size < 5 || path[0] != "wikipedia") return null
            val wiki = path[1]
            val rest = path.drop(2)
            // a/ab/X.jpg, o thumb/a/ab/X.jpg/480px-X.jpg: el nombre va tras las dos carpetas.
            val name = (if (rest.first() == "thumb") rest.getOrNull(3) else rest.getOrNull(2)) ?: return null
            val host = if (wiki == "commons") COMMONS else "$wiki.wikipedia.org"
            return WikimediaFile(name, host)
        }

        private const val COMMONS = "commons.wikimedia.org"
        /** Donde sirve Wikimedia los ficheros; las miniaturas, a veces desde el segundo. */
        private val UPLOAD_HOSTS = setOf("upload.wikimedia.org", "thumb.wikimedia.org")
    }
}

/**
 * "Autor · Licencia", con el autor sin el HTML con que lo da Wikimedia y
 * recortado: a veces es un párrafo entero. `null` si no hay ninguno de los dos.
 */
internal fun creditLine(artist: String?, licence: String?): String? {
    val who = artist
        ?.replace(Regex("<[^>]*>"), " ")
        ?.replace("&amp;", "&")?.replace("&quot;", "\"")?.replace("&#039;", "'")?.replace("&nbsp;", " ")
        // La web del autor no se lee en un coche y empujaba la licencia fuera.
        ?.replace(Regex("\\(?\\s*(https?://|www\\.)\\S+\\s*\\)?"), " ")
        ?.replace(Regex("\\s+"), " ")?.trim()?.trim(',', ';', '-', '·')?.trim()
        ?.let { if (it.length > MAX_ARTIST) it.take(MAX_ARTIST - 1).trimEnd() + "…" else it }
        ?.takeIf { it.isNotBlank() }
    val what = licence?.trim()?.takeIf { it.isNotBlank() }
    return listOfNotNull(who, what).joinToString(" · ").ifEmpty { null }
}

private const val MAX_ARTIST = 40
