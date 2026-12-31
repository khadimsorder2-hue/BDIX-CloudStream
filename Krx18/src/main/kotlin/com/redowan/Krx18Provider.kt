package com.redowan

import com.lagradost.cloudstream3.Actor
import com.lagradost.cloudstream3.ActorData
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.Score
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.mainPageOf
import com.lagradost.cloudstream3.network.CloudflareKiller
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newSearchResponseList
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.loadExtractor
import com.lagradost.cloudstream3.utils.newExtractorLink
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URLEncoder
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Krx18 (https://krx18.com) - NSFW Dooplay 2.5.22 based erotic movie site
 *
 * v6 — full-flow build (verified live end-to-end 2026-12-31):
 *  - REAL SERVER NAMES: the post's #playeroptionsul list ("Server 1" /
 *    playkrx18.site, "Server 3" / mov18plus.cloud) is parsed in load() and
 *    carried through the data payload, so every link label is
 *    "Krx18 · Server 1 · playkrx18.site · 720p" instead of generic "Server N".
 *  - TRUE QUALITY: the 9stream getplay final URL carries the file's native
 *    quality in /hls/<q>/ (verified: one post is 720, another is 1080 — one
 *    signed rendition per file; cross-quality path swaps return "error data
 *    check" because the quality is baked into the segment signatures).
 *    The link now reports the real 720p/1080p so the player quality chip and
 *    link list show actual values instead of Unknown.
 *  - CAST: #cast .person blocks (actors + director with TMDb headshots;
 *    placeholder no/cast.png filtered).
 *  - RECOMMENDATIONS: Dooplay "Similar titles" #single_relacionados -> watch-next row.
 *  - YEAR from .extra .date ("Dec. 08, 2026"), optional rating -> Score.
 *
 * Player chain (v3, still verified live):
 *  1. Dooplay player API: GET /wp-json/dooplayer/v2/{postid}/{type}/{nume}
 *     -> { type: "iframe", embed_url: "https://play.playkrx18.site/play/{hash}" }
 *     Plain browser headers first (verified), then xhr headers + CloudflareKiller.
 *     (v1 used the legacy /v2/{postid} route which 404s on Dooplay 2.5.22 -> no links)
 *  2. playkrx18 embeds are "9stream" players: page carries AES-GCM encrypted
 *     idfile_enc / idUser_enc constants.
 *      - decrypt with fixed ASCII key/iv (7bd...c1 / v3M...k1, ...c2 / ...k2)
 *      - POST {data: base64(AES-GCM(json{idfile,iduser,domain_play,unixTimestamp}, ...c3 / ...k3))}
 *        to https://api-play-9str.playkrx18.site/api/getplay
 *      - response { status: "success", type: "url-m3u8-encv1", data }
 *      - decrypt data with 9bd30d612d2bb1bda34743f8608e68c4 / z3M9zQ2pX7k4 -> final HLS URL
 *  3. Fallbacks: admin-ajax doo_player_ajax (same embed_url shape) + page iframe scan,
 *     plus loadExtractor for any embed hosts the app already knows.
 *
 *  Server 2/3 (mov18plus.cloud = abyss.to "SoTrym" v5): re-verified 2026-12-31
 *  — still browser-locked by design (abyssplayer.stream.js + data-worker
 *  sw.import.v5.js service-worker streaming with per-range signed URLs and
 *  iframe-hostname lock). CloudStream can only hand ExoPlayer a plain URL, so
 *  this host can never play natively - skipped without wasting round-trips.
 *
 *  v3 fixes ("no link found" bug):
 *   - NiceHttp post(data=map) uses FormBody.addEncoded() which does NOT url-encode
 *     values. The raw base64 payload therefore hit PHP form-parsing with literal
 *     '+' chars that decoded to spaces -> AES-GCM payload corrupt -> getplay
 *     rejected every request. The payload value is now URLEncoder.encode()'d.
 *   - All player JSON parsing switched from Jackson reflection (AppUtils.parseJson
 *     on a private data class) to org.json.JSONObject (zero reflection).
 *   - dooplayer / embed-page requests now try the exact verified plain-browser
 *     headers first and only fall back to xhr headers + CloudflareKiller.
 */
open class Krx18Provider : MainAPI() {
    override var mainUrl = "https://krx18.com"
    override var name = "Krx18"
    override val hasMainPage = true
    override val hasDownloadSupport = true
    override val hasQuickSearch = false
    override var lang = "bn"
    // PURE NSFW ONLY. CloudStream's filterProviderByPreferredMedia() hides providers whose
    // supportedTypes contain no non-NSFW type from home rows, the providers grid and search
    // unless the user opts in to the NSFW media type. A mixed set (NSFW+Movie)
    // leaks the provider into normal movie sections.
    override val supportedTypes = setOf(
        TvType.NSFW
    )

    companion object {
        private const val UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

        // 9stream AES-GCM material (raw ASCII key/iv, exactly as the site's appv1.js uses)
        private const val K_IDFILE = "7bd30d612d2bb1bda34743f8608e68c1"
        private const val IV_IDFILE = "v3M9zQ2pX7k1"
        private const val K_IDUSER = "7bd30d612d2bb1bda34743f8608e68c2"
        private const val IV_IDUSER = "v3M9zQ2pX7k2"
        private const val K_PAYLOAD = "7bd30d612d2bb1bda34743f8608e68c3"
        private const val IV_PAYLOAD = "v3M9zQ2pX7k3"
        private const val K_RESPONSE = "9bd30d612d2bb1bda34743f8608e68c4"
        private const val IV_RESPONSE = "z3M9zQ2pX7k4"
        private const val NINE_STREAM_API = "https://api-play-9str.playkrx18.site/api/getplay"
    }

    private val cfKiller = CloudflareKiller()

    private val headers = mapOf(
        "User-Agent" to UA,
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
    )

    private val xhrHeaders = mapOf(
        "User-Agent" to UA,
        "X-Requested-With" to "XMLHttpRequest",
        "Accept" to "application/json, text/javascript, */*; q=0.01",
        "Referer" to "$mainUrl/"
    )

    // The exact headers the verified curl flow used: modern UA + nothing else.
    private val plainApiHeaders = mapOf("User-Agent" to UA)

    // ---------------- ALL genres ----------------
    override val mainPage = mainPageOf(
        "/movies/" to "Latest",
        // --- special / clip ---
        "/genre/xxx/" to "X Clip",
        "/genre/eng-sub/" to "Eng Sub",
        // --- countries ---
        "/genre/korea/" to "Korea",
        "/genre/japan/" to "Japan",
        "/genre/india/" to "India",
        "/genre/philippines/" to "Philippines",
        "/genre/thailand/" to "Thailand",
        "/genre/china/" to "China",
        "/genre/taiwan/" to "Taiwan",
        "/genre/indonesia/" to "Indonesia",
        "/genre/asian/" to "Asian",
        "/genre/usa/" to "USA",
        "/genre/uk/" to "UK",
        "/genre/australia/" to "Australia",
        "/genre/canada/" to "Canada",
        "/genre/france/" to "France",
        "/genre/germany/" to "Germany",
        "/genre/italy/" to "Italy",
        "/genre/spain/" to "Spain",
        "/genre/russia/" to "Russia",
        "/genre/poland/" to "Poland",
        "/genre/netherlands/" to "Netherlands",
        "/genre/belgium/" to "Belgium",
        "/genre/denmark/" to "Denmark",
        "/genre/switzerland/" to "Switzerland",
        "/genre/singapore/" to "Singapore",
        "/genre/latina/" to "Latina",
        // --- tags ---
        "/genre/sex/" to "Sex",
        "/genre/anal/" to "Anal",
        "/genre/big-boobs/" to "Big Boobs",
        "/genre/blowjob/" to "Blowjob",
        "/genre/masturbation/" to "Masturbation",
        "/genre/bbc/" to "BBC",
        "/genre/bwc/" to "BWC",
        "/genre/teen/" to "Teen",
        "/genre/petite/" to "Petite",
        "/genre/feet/" to "Feet",
        "/genre/fetish/" to "Fetish",
        "/genre/threesome/" to "Threesome",
        "/genre/striptease/" to "Striptease",
        "/genre/exclusive/" to "Exclusive"
    )

    private fun listUrl(data: String, page: Int): String =
        if (page <= 1) "$mainUrl$data" else "$mainUrl${data}page/$page/"

    // ---------------- HOME ----------------
    override suspend fun getMainPage(
        page: Int,
        request: MainPageRequest
    ): HomePageResponse {
        val url = listUrl(request.data, page)
        val doc = app.get(url, headers = headers, interceptor = cfKiller).document
        val items = doc.select("article.item").mapNotNull { toResult(it) }
        return newHomePageResponse(request.name, items, items.isNotEmpty())
    }

    // ---------------- card mapper ----------------
    private fun cleanImg(src: String?): String? {
        if (src.isNullOrBlank()) return null
        if (src.contains("px.gif") || src.startsWith("data:")) return null
        return src
    }

    private fun toResult(post: Element): SearchResponse? {
        val a = post.selectFirst("h3 a[href]") ?: post.selectFirst("a[href*=\"/movies/\"]")
        ?: return null
        val url = a.attr("href")
        if (url.isBlank()) return null

        val title = a.attr("title").takeIf { it.isNotBlank() }
            ?: a.text().takeIf { it.isNotBlank() }
            ?: post.selectFirst("img")?.attr("alt")?.takeIf { it.isNotBlank() }
            ?: return null

        val img = post.selectFirst(".poster img") ?: post.selectFirst("img")
        val poster = cleanImg(img?.attr("src"))
            ?: cleanImg(img?.attr("data-src"))
            ?: cleanImg(img?.attr("data-litespeed-src"))

        val year = post.selectFirst(".metadata span")?.text()?.trim()?.toIntOrNull()
            ?: Regex("(19|20)\\d{2}").find(post.selectFirst(".data span")?.text() ?: "")?.value?.toIntOrNull()

        return newMovieSearchResponse(title, url, TvType.NSFW) {
            this.posterUrl = poster
            this.year = year
        }
    }

    // ---------------- SEARCH ----------------
    override suspend fun search(query: String, page: Int): SearchResponseList {
        if (query.isBlank()) return newSearchResponseList(emptyList(), false)
        val enc = URLEncoder.encode(query, "UTF-8")

        val candidates = if (page <= 1) {
            listOf("$mainUrl/?s=$enc", "$mainUrl/search/${URLEncoder.encode(query, "UTF-8").replace("+", "-")}/")
        } else {
            listOf("$mainUrl/page/$page/?s=$enc", "$mainUrl/?s=$enc&paged=$page")
        }

        for (u in candidates) {
            try {
                val res = app.get(u, headers = headers, interceptor = cfKiller)
                if (!res.text.contains("<article")) continue
                val doc = res.document
                val items = doc.select("article.item").mapNotNull { toResult(it) }
                if (items.isEmpty()) continue
                val hasNext = doc.selectFirst("a[rel=next], .pagination .arrow i + a, .pagination a") != null ||
                    items.size >= 30
                return newSearchResponseList(items, hasNext)
            } catch (e: Exception) {
                // try next candidate
            }
        }
        return newSearchResponseList(emptyList(), false)
    }

    // ---------------- LOAD ----------------
    /** one entry of the post's Dooplay player options list */
    private data class PlayerOption(val nume: Int, val title: String, val server: String)

    override suspend fun load(url: String): LoadResponse {
        val doc = app.get(url, headers = headers, interceptor = cfKiller).document

        val title = doc.selectFirst("meta[property=\"og:title\"]")?.attr("content")
            ?.replace(Regex("\\s*\\|.*$"), "")
            ?.trim()
            ?: doc.selectFirst(".data h1")?.text()?.trim()
            ?: doc.selectFirst("h1")?.text()
            ?: "Krx18 Movie"

        val poster = doc.selectFirst("meta[property=\"og:image\"]")?.attr("content")
            ?: cleanImg(doc.selectFirst(".poster img, article img")?.attr("src"))

        val plot = doc.selectFirst("meta[property=\"og:description\"]")?.attr("content")
            ?: doc.selectFirst("[itemprop=description]")?.text()?.trim()?.takeIf { it.isNotBlank() }
            ?: doc.selectFirst(".wp-content p, .description p")?.text()

        // v6: the live page carries the date in .extra .date ("Dec. 08, 2026");
        // the old .metadata span list does not exist on Dooplay 2.5.22.F posts.
        val dateStr = doc.selectFirst(".extra .date, .extra span[itemprop=dateCreated]")?.text()?.trim()
        val meta = doc.select(".metadata span").map { it.text().trim() }
        val year = dateStr?.let { Regex("(19|20)\\d{2}").find(it)?.value?.toIntOrNull() }
            ?: meta.firstOrNull { Regex("^(19|20)\\d{2}$").matches(it) }?.toIntOrNull()
        val duration = meta.firstOrNull { it.contains("min") }
            ?.let { Regex("(\\d+)").find(it)?.groupValues?.get(1)?.toIntOrNull() }

        // v7: genres + post tags merged — the site's /tag/ links carry the
        // full act/actress tag list (AnnaPlusOne, Doggystyle POV, Facial …)
        val tags = (
            doc.select("nav.genres a, .genres a, .sgeneros a").map { it.text().trim() } +
                doc.select("a[href*=\"/tag/\"]").map { it.text().trim() }
            )
            .filter { it.isNotBlank() && !it.equals("Genre:", true) }
            .distinct()

        val rating = doc.selectFirst(".rating, .dt_rating_vgs")?.text()
            ?.trim()?.takeIf { it.isNotBlank() }
        val score = rating?.replace(Regex("[^0-9.]"), "")?.toFloatOrNull()
            ?.takeIf { it in 1f..10f }?.let { Score.from10(it) }

        // v6: full cast with roles (placeholder no/cast.png filtered out)
        val actors = doc.select("#cast .person[itemprop=actor]").mapNotNull { p ->
            val name = p.selectFirst("meta[itemprop=name]")?.attr("content")?.trim().orEmpty()
                .ifBlank { p.selectFirst(".name a")?.text()?.trim().orEmpty() }
            if (name.isBlank()) null
            else ActorData(
                actor = Actor(
                    name,
                    p.selectFirst("img")?.attr("src")?.takeUnless { it.contains("no/cast.png") }
                ),
                roleString = p.selectFirst(".caracter")?.text()?.trim()?.takeIf { it.isNotBlank() },
            )
        }
        val directors = doc.select("#cast .person[itemprop=director]").mapNotNull { p ->
            val name = p.selectFirst("meta[itemprop=name]")?.attr("content")?.trim().orEmpty()
                .ifBlank { p.selectFirst(".name a")?.text()?.trim().orEmpty() }
            if (name.isBlank()) null
            else ActorData(Actor(name, null), roleString = "Director")
        }

        // v6: real server labels from the player options list
        val playerOptions = doc.select("li.dooplay_player_option").mapNotNull { li ->
            val nume = li.attr("data-nume").toIntOrNull() ?: return@mapNotNull null
            val t = li.selectFirst("span.title")?.text()?.trim().orEmpty()
            val s = li.selectFirst("span.server")?.text()?.trim().orEmpty()
            PlayerOption(nume, t, s)
        }

        // v6: Dooplay "Similar titles" -> watch-next row (explicit if/else,
        // a `?.let` on jspecify-annotated selectFirst breaks inference here)
        val recommendations: List<SearchResponse> = run {
            val rel = doc.selectFirst("#single_relacionados")
            if (rel == null) emptyList()
            else try {
                Jsoup.parse(rel.outerHtml()).select("article").mapNotNull { toResult(it) }.take(12)
            } catch (e: Exception) {
                emptyList()
            }
        }

        // postid from body class, fallback to the ajax player options list
        val postid = Regex("postid-(\\d+)")
            .find(doc.body().attr("class") ?: "")?.groupValues?.get(1)
            ?: doc.selectFirst("li.dooplay_player_option[data-post]")?.attr("data-post")

        // data: url##postid##nume:Title:server|nume:Title:server…
        val serversData = playerOptions.joinToString("|") { "${it.nume}:${it.title}:${it.server}" }
        val data = "$url##${postid ?: ""}##$serversData"

        return newMovieLoadResponse(title, url, TvType.NSFW, data) {
            this.posterUrl = poster
            this.backgroundPosterUrl = poster
            this.plot = plot
            this.tags = tags.ifEmpty { listOf("Krx18") }
            this.year = year
            this.duration = duration
            this.actors = directors + actors
            this.recommendations = recommendations
            score?.let { this.score = it }
        }
    }

    // ---------------- crypto helpers (AES-GCM, mirrors the site's appv1.js) ----------------
    private fun aesGcmDecryptToText(b64: String, keyStr: String, ivStr: String): String? {
        return try {
            val key = SecretKeySpec(keyStr.toByteArray(Charsets.UTF_8), "AES")
            val spec = GCMParameterSpec(128, ivStr.toByteArray(Charsets.UTF_8))
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, spec)
            val plain = cipher.doFinal(android.util.Base64.decode(b64, android.util.Base64.DEFAULT))
            String(plain, Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }

    private fun aesGcmEncryptToB64(text: String, keyStr: String, ivStr: String): String? {
        return try {
            val key = SecretKeySpec(keyStr.toByteArray(Charsets.UTF_8), "AES")
            val spec = GCMParameterSpec(128, ivStr.toByteArray(Charsets.UTF_8))
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, spec)
            // Java GCM appends the 128-bit tag -> ciphertext||tag, same as WebCrypto
            val ct = cipher.doFinal(text.toByteArray(Charsets.UTF_8))
            android.util.Base64.encodeToString(ct, android.util.Base64.NO_WRAP)
        } catch (e: Exception) {
            null
        }
    }

    // ---------------- player JSON helpers (org.json: no reflection) ----------------
    private fun parseEmbedUrl(txt: String): String? {
        return try {
            val t = txt.trim()
            if (!t.startsWith("{")) return null
            JSONObject(t).optString("embed_url", "").trim().takeIf { it.startsWith("http") }
        } catch (e: Exception) {
            null
        }
    }

    private fun extractIframeSrc(html: String): List<String> {
        val out = mutableListOf<String>()
        Regex("iframe[^>]+src=[\"'\\x60]([^\"'\\x60]+)", RegexOption.IGNORE_CASE).findAll(html).forEach {
            out.add(it.groupValues[1])
        }
        if (out.isEmpty() && html.startsWith("http")) out.add(html.trim())
        return out
    }

    /** Embed page html: plain fetch first, then CloudflareKiller + referer retry. */
    private suspend fun fetchEmbedPage(embedUrl: String): String? {
        try {
            val t = app.get(embedUrl, headers = plainApiHeaders).text
            if (t.contains("idfile_enc")) return t
        } catch (e: Exception) {
        }
        return try {
            app.get(
                embedUrl,
                headers = plainApiHeaders + mapOf("Referer" to "$mainUrl/"),
                interceptor = cfKiller
            ).text
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Resolve a play.playkrx18.site (9stream) embed page to a final HLS url.
     * Chain: embed page -> decrypt idfile/idUser -> AES-GCM payload -> getplay -> decrypt response.
     */
    private suspend fun resolveNineStream(embedUrl: String): String? {
        return try {
            val embedHtml = fetchEmbedPage(embedUrl) ?: return null

            val idfileEnc = Regex("idfile_enc\\s*=\\s*[\"']([^\"']+)[\"']").find(embedHtml)?.groupValues?.get(1)
                ?: return null
            val idUserEnc = Regex("idUser_enc\\s*=\\s*[\"']([^\"']+)[\"']").find(embedHtml)?.groupValues?.get(1)
                ?: return null

            val idfile = aesGcmDecryptToText(idfileEnc, K_IDFILE, IV_IDFILE)?.trim() ?: return null
            val iduser = aesGcmDecryptToText(idUserEnc, K_IDUSER, IV_IDUSER)?.trim() ?: return null

            val payload = JSONObject().apply {
                put("idfile", idfile)
                put("iduser", iduser)
                put("domain_play", mainUrl)
                put("unixTimestamp", System.currentTimeMillis() / 1000)
            }.toString()

            val dataB64 = aesGcmEncryptToB64(payload, K_PAYLOAD, IV_PAYLOAD) ?: return null

            // CRITICAL: NiceHttp's post(data = map) builds the form body with
            // FormBody.Builder().addEncoded(k, v) - i.e. values are sent AS-IS.
            // Raw base64 contains '+' '/' '=' and PHP's form parser turns '+' into
            // a space, corrupting the AES-GCM payload -> getplay always failed.
            // URL-encode the value ourselves so it survives addEncoded untouched.
            val dataEncoded = URLEncoder.encode(dataB64, "UTF-8")

            val apiHeaders = mapOf(
                "User-Agent" to UA,
                "Content-Type" to "application/x-www-form-urlencoded",
                "Origin" to "https://play.playkrx18.site",
                "Referer" to embedUrl,
                "Accept" to "application/json, text/javascript, */*; q=0.01"
            )
            val respTxt = app.post(
                NINE_STREAM_API,
                data = mapOf("data" to dataEncoded),
                headers = apiHeaders
            ).text.trim()

            if (!respTxt.startsWith("{")) return null
            val resp = JSONObject(respTxt)
            if (resp.optString("status", "") != "success") return null
            val blob = resp.optString("data", "")
            if (blob.isEmpty()) return null

            if (resp.optString("type", "") == "url-m3u8-encv1") {
                aesGcmDecryptToText(blob, K_RESPONSE, IV_RESPONSE)?.trim()?.takeIf { it.startsWith("http") }
            } else {
                blob.takeIf { it.startsWith("http") }
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Try every known extraction path for one embed url; returns true if a link was emitted. */
    private suspend fun handleEmbed(
        embed: String,
        server: String,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        if (embed.isBlank() || embed.contains("youtube") || embed.contains("doubleclick")) return false

        // 0) mov18plus.cloud / abyss.to "SoTrym" players: browser-locked by design.
        //    Playback runs through a Service Worker with per-range signed /sora/ URLs
        //    (hash = dbl-b64 of AES-CTR(md5(size)) over path+range) and the first
        //    partSize bytes are AES-CTR encrypted client-side. The aggregating
        //    /chunk/ route only exists inside the service worker (server 404s it).
        //    CloudStream can only hand ExoPlayer a plain URL, so this host can
        //    never play natively - skip it without wasting network round-trips.
        if (embed.contains("mov18plus.cloud") || embed.contains("abyss.to")) return false

        // 1) 9stream self-hosted player (play.playkrx18.site) -> direct HLS
        if (embed.contains("playkrx18.site")) {
            val m3u8 = resolveNineStream(embed)
            if (!m3u8.isNullOrEmpty()) {
                // v6: the file's native quality sits in /hls/<q>/ (one signed
                // rendition per file — verified live: one post 720, another 1080)
                val q = Regex("/hls/(\\d{3,4})/").find(m3u8)?.groupValues?.get(1)?.toIntOrNull()
                    ?: Qualities.Unknown.value
                val qLabel = if (q > 0) " · ${q}p" else ""
                callback(
                    newExtractorLink(
                        source = this.name,
                        name = "$name · $server$qLabel",
                        url = m3u8
                    ) {
                        this.referer = ""
                        this.quality = q
                        this.type = ExtractorLinkType.M3U8
                        this.headers = mapOf("User-Agent" to UA)
                    }
                )
                return true
            }
            // fall through to generic handling if the crypto chain failed
        }

        // 2) direct media url
        val isDirect = Regex("\\.(mp4|m3u8|mkv)(\\?|$)", RegexOption.IGNORE_CASE)
            .containsMatchIn(embed)
        if (isDirect) {
            callback(
                newExtractorLink(
                    source = this.name,
                    name = "$name - $server",
                    url = embed
                ) {
                    this.referer = "$mainUrl/"
                    this.quality = Qualities.Unknown.value
                    this.headers = mapOf("User-Agent" to UA, "Referer" to "$mainUrl/")
                }
            )
            return true
        }

        // 3) registered extractors (abyss.to, streamtape, dood, ...)
        return try {
            loadExtractor(embed, "$mainUrl/", subtitleCallback, callback)
        } catch (e: Exception) {
            false
        }
    }

    /** One dooplayer REST call: plain verified headers first, then xhr + CloudflareKiller. */
    private suspend fun dooPlayerGet(postid: String, nume: Int): String {
        try {
            val t = app.get(
                "$mainUrl/wp-json/dooplayer/v2/$postid/movie/$nume",
                headers = plainApiHeaders
            ).text.trim()
            if (t.isNotEmpty()) return t
        } catch (e: Exception) {
        }
        return try {
            app.get(
                "$mainUrl/wp-json/dooplayer/v2/$postid/movie/$nume",
                headers = xhrHeaders,
                interceptor = cfKiller
            ).text.trim()
        } catch (e: Exception) {
            ""
        }
    }

    /** All embed/direct sources found for a post, from every known Dooplay endpoint */
    private suspend fun fetchEmbedUrls(
        pageUrl: String,
        postid: String?,
        serverLabels: Map<Int, String> = emptyMap(),
    ): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()

        // 1) dooplayer/v2 REST API - Dooplay 2.5.x route: /{postid}/{type}/{nume}
        if (!postid.isNullOrBlank()) {
            for (nume in 1..4) {
                val txt = dooPlayerGet(postid, nume)
                if (txt.isEmpty() || !txt.startsWith("{")) break
                val embed = parseEmbedUrl(txt)
                if (embed == null) break
                out.add(embed to serverLabel(nume, serverLabels))
            }
        }

        // 2) admin-ajax doo_player_ajax (fallback; same {type, embed_url} response)
        if (out.isEmpty() && !postid.isNullOrBlank()) {
            for (nume in 1..3) {
                try {
                    val txt = app.post(
                        "$mainUrl/wp-admin/admin-ajax.php",
                        data = mapOf(
                            "action" to "doo_player_ajax",
                            "post" to postid,
                            "nume" to "$nume",
                            "type" to "movie"
                        ),
                        headers = xhrHeaders,
                        interceptor = cfKiller
                    ).text
                    if (txt.isBlank() || txt.contains("error code:") || txt.contains("Just a moment")) continue
                    val trimmed = txt.trim()
                    if (!trimmed.startsWith("{")) continue
                    val obj = JSONObject(trimmed)
                    val raw = obj.optString("embed_url", "") + "\n" + obj.optString("data", "")
                    val found = extractIframeSrc(raw)
                    if (found.isEmpty()) break
                    found.forEach { src -> out.add(src to serverLabel(nume, serverLabels)) }
                    break
                } catch (e: Exception) {
                }
            }
        }

        return out.distinctBy { it.first }
    }

    /** "Server 1 · playkrx18.site" from the parsed player options, else "Server N" */
    private fun serverLabel(nume: Int, labels: Map<Int, String>): String {
        val v = labels[nume]
        return if (v.isNullOrBlank()) "Server $nume" else v
    }

    // ---------------- LINKS ----------------
    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        if (data.isBlank()) return false

        val parts = data.split("##")
        val pageUrl = parts.getOrNull(0)?.trim().orEmpty()
        val postid = parts.getOrNull(1)?.trim().takeUnless { it.isNullOrEmpty() }

        // v6: real server labels carried from load()
        // ("nume:Title:server|…" — "Server 1:playkrx18.site" etc.)
        val serverLabels: Map<Int, String> = parts.getOrNull(2)?.split("|")?.mapNotNull { entry ->
            val seg = entry.split(":")
            val nume = seg.getOrNull(0)?.trim()?.toIntOrNull() ?: return@mapNotNull null
            val title = seg.getOrNull(1)?.trim().orEmpty()
            val host = seg.getOrNull(2)?.trim().orEmpty()
            val label = listOf(title, host).filter { it.isNotBlank() }.joinToString(" · ")
            nume to label
        }?.toMap() ?: emptyMap()

        var found = false

        // 1) Dooplay player APIs -> embed urls
        val embeds = fetchEmbedUrls(pageUrl, postid, serverLabels)
        for ((embed, server) in embeds) {
            try {
                if (handleEmbed(embed, server, subtitleCallback, callback)) found = true
            } catch (e: Exception) {
            }
        }

        // 2) fallback: scan the page itself for iframes / direct media
        if (!found && pageUrl.isNotBlank()) {
            try {
                val doc = app.get(pageUrl, headers = headers, interceptor = cfKiller).document
                val candidates = mutableListOf<String>()
                doc.select("iframe[src]").forEach { candidates.add(it.attr("src")) }
                doc.select("[data-litespeed-src]").forEach { candidates.add(it.attr("data-litespeed-src")) }
                Regex("https?://[^\"'\\s]+\\.(?:mp4|m3u8)[^\"'\\s]*").findAll(doc.html()).forEach {
                    candidates.add(it.value)
                }
                for ((idx, c) in candidates.distinct().withIndex()) {
                    try {
                        if (handleEmbed(c, "Direct ${idx + 1}", subtitleCallback, callback)) found = true
                    } catch (e: Exception) {
                    }
                }
            } catch (e: Exception) {
            }
        }

        return found
    }
}
