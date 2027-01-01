package com.redowan

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty
import com.lagradost.cloudstream3.Actor
import com.lagradost.cloudstream3.ActorData
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.Score
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.mainPageOf
import com.lagradost.cloudstream3.network.CloudflareKiller
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newSearchResponseList
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.AppUtils.tryParseJson
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.INFER_TYPE
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.newExtractorLink
import org.jsoup.nodes.Element
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * AZNude (https://www.aznude.com) — NSFW provider.
 *
 * v4 rebuild ("still not working" — CF-immune architecture, live-verified
 * 2027-01-02): the v3 fix was correct against the site, but EVERY page the
 * plugin fetched lives on www.aznude.com, which is behind Cloudflare. On
 * networks where Cloudflare challenges okhttp the whole provider dies even
 * with browser UA + CloudflareKiller (unsolvable headless). v4 moves
 * everything that can move off the CF zone:
 *  - Cloud Run JSON API (main-aq7es5tiuq-uc.a.run.app) has NO Cloudflare:
 *    /app/search-token + /app/exp/initial-search (tokened x-sid/x-st, ~25 min
 *    TTL, re-minted on failure). Verified: type=videos filter, sortByDate,
 *    page (videos cap at 18/page).
 *  - player_json in every API video carries the direct HLS url ("h") and the
 *    poster ("i"); every mp4 rendition is derivable from the poster base as
 *    <base>-lo/-hi/-hd.mp4 (verified live: 206 on both hash-style and named
 *    scenes). So a card created from API data carries its own playback info
 *    packed into the card URL (#AZN|<hls>|<mp4base>|<title>) and
 *    load()/loadLinks() need NO HTML fetch at all.
 *  - HOME: HTML tag browse (exact site order + real pagination) stays
 *    primary; when Cloudflare blocks it (or it comes back empty) the row
 *    falls back to the API query for that tag (18 newest videos).
 *  - SEARCH: API only. Celeb/movie cards carry the search query (#AZNQ=) so
 *    load() can rebuild their scene lists from the API when HTML is blocked.
 *  - Scene pages reached from HTML lists still resolve through the proven
 *    jwplayer scan (works whenever the HTML did).
 *  - v3's shortClip filter REMOVED: the site does NOT hide sub-20s clips —
 *    it filtered out 11 of 33 real scenes on the topless page (verified).
 *  - cdn2.aznude.com media loads with no Referer (verified 200/206).
 *
 * Marked pure NSFW: hidden from normal movie/TV sections — enable NSFW in
 * Settings > Providers > Preferred media type to see and use this provider.
 */
class AZNudeProvider : MainAPI() {
    override var mainUrl = "https://www.aznude.com"
    override var name = "AZNude"
    override val hasMainPage = true
    override var lang = "en"
    override val hasQuickSearch = false
    override val hasDownloadSupport = true
    override val supportedTypes = setOf(TvType.NSFW)

    companion object {
        private const val API = "https://main-aq7es5tiuq-uc.a.run.app"
        private const val CDN2 = "https://cdn2.aznude.com"
        private const val FIREFOX_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:144.0) Gecko/20100101 Firefox/144.0"

        /** packed playback info inside a card/episode URL: #AZN|<hls>|<mp4base>|<title> */
        private const val PACK_MARK = "#AZN|"

        /** packed search query inside a celeb/movie search card URL */
        private const val QUERY_MARK = "#AZNQ="

        private const val POSTER_SUFFIX = "-gigantic-4.jpg"
        private const val TOKEN_TTL_MS = 25L * 60L * 1000L

        /**
         * The API matches whole words, so compound tags like "breastfondling"
         * return nothing — these spaced queries verified live (2027-01-02).
         */
        private val TAG_QUERY = mapOf(
            "breastfondling" to "breast fondling",
            "groupnudity" to "group nudity",
            "outdoornudity" to "outdoor nudity",
            "publicnudity" to "public nudity",
            "reversecowgirl" to "reverse cowgirl",
            "bouncingboobs" to "bouncing boobs",
            "roughsex" to "rough sex",
            "skinnydip" to "skinny dip",
            "breastsucking" to "breast sucking",
            "strapon" to "strap on",
        )

        private val TAGS = listOf(
            "topless", "undressing", "black", "shower", "pokies", "missionary",
            "stripper", "latina", "breastfondling", "upskirt", "doggystyle",
            "threesome", "groupnudity", "cunnilingus", "bottomless", "bbw",
            "milf", "outdoornudity", "blowjob", "publicnudity", "reversecowgirl",
            "fingering", "labia", "bouncingboobs", "masturbating", "orgasm",
            "orgy", "indian", "dildo", "roughsex", "skinnydip", "scissoring",
            "breastsucking", "handjob", "spanking", "penetration", "strapon",
            "anus", "shaved", "cum",
        )
    }

    override val mainPage = mainPageOf(
        *TAGS.map { "/browse/tags/vids/$it/" to it }.toTypedArray()
    )

    // HTML requests keep browser headers + CloudflareKiller: harmless when
    // Cloudflare passes, and the only path when it presents a solvable one.
    private val cfKiller = CloudflareKiller()

    private val siteHeaders = mapOf(
        "User-Agent" to FIREFOX_UA,
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language" to "en-US,en;q=0.9",
    )

    /** v2: fixUrlNull is not available on this pinned API — local helper */
    private fun fixUrl(u: String?): String? {
        if (u.isNullOrBlank()) return null
        if (u.startsWith("http")) return u
        return mainUrl + (if (u.startsWith("/")) u else "/$u")
    }

    // ---------------- tokened REST API (Cloud Run — NO Cloudflare) ----------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    private data class SearchToken(val token: String? = null, val exp: String? = null, val sid: String? = null)

    @JsonIgnoreProperties(ignoreUnknown = true)
    private data class RefItem(val text: String = "", val thumb: String? = null, val url: String = "")

    @JsonIgnoreProperties(ignoreUnknown = true)
    private data class VideoItem(
        val text: String = "",
        val url: String = "",
        val thumb: String? = null,
        val duration: String? = null,
        @JsonProperty("player_json") val playerJson: String? = null,
        @JsonProperty("celeb_urls") val celebUrls: String? = null,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    private data class PlayerJson(
        val title: String? = null,
        @JsonProperty("i") val poster: String? = null,
        @JsonProperty("h") val hls: String? = null,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    private data class SearchData(
        val celebs: List<RefItem> = emptyList(),
        val movies: List<RefItem> = emptyList(),
        val stories: List<RefItem> = emptyList(),
        val videos: List<VideoItem> = emptyList(),
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    private data class SearchWrapper(val data: SearchData? = null)

    @Volatile private var cachedSid: String? = null
    @Volatile private var cachedSt: String? = null
    @Volatile private var cachedAt = 0L

    /** mints/reuses the x-sid/x-st pair (site tokens expire ~30 min) */
    private suspend fun getSearchToken(): Pair<String, String>? {
        cachedSt?.let { st ->
            cachedSid?.let { sid ->
                if (System.currentTimeMillis() - cachedAt < TOKEN_TTL_MS) return sid to st
            }
        }
        return try {
            val t = tryParseJson<SearchToken>(
                app.get(
                    "$API/app/search-token",
                    headers = mapOf(
                        "User-Agent" to FIREFOX_UA,
                        "Accept" to "*/*",
                        "Referer" to "$mainUrl/",
                    ),
                    timeout = 20
                ).text
            ) ?: return null
            if (t.sid.isNullOrBlank() || t.token.isNullOrBlank()) return null
            cachedSid = t.sid; cachedSt = t.token; cachedAt = System.currentTimeMillis()
            t.sid!! to t.token!!
        } catch (e: Exception) {
            null
        }
    }

    private suspend fun apiSearch(query: String, page: Int, type: String): SearchWrapper? {
        val (sid, st) = getSearchToken() ?: return null
        return try {
            val res = app.get(
                "$API/app/exp/initial-search?q=${URLEncoder.encode(query, "UTF-8")}" +
                    "&gender=f&type=$type&sortByDate=DESC&sortByViews=views_alltime&dateRange=anytime&page=$page",
                referer = "$mainUrl/",
                headers = mapOf("x-sid" to sid, "x-st" to st, "User-Agent" to FIREFOX_UA, "Accept" to "*/*"),
                timeout = 25
            ).text
            tryParseJson<SearchWrapper>(res)
        } catch (e: Exception) {
            null
        }
    }

    /** null wrapper usually means the token expired (401) — re-mint once and retry */
    private suspend fun apiSearchSafe(query: String, page: Int = 1, type: String = "null"): SearchWrapper? {
        var w = apiSearch(query, page, type)
        if (w == null) {
            cachedSid = null; cachedSt = null
            w = apiSearch(query, page, type)
        }
        return w
    }

    private suspend fun apiVideos(query: String, page: Int = 1): List<VideoItem> {
        val v = apiSearchSafe(query, page, type = "videos")?.data?.videos ?: emptyList()
        if (v.isNotEmpty()) return v
        // compound tags ("breastfondling") match only as spaced words
        val spaced = TAG_QUERY[query] ?: return v
        return apiSearchSafe(spaced, page, type = "videos")?.data?.videos ?: emptyList()
    }

    // ---------------- packing: playback info rides inside the card URL ----------------

    private fun packSceneUrl(sceneUrl: String, hls: String?, mp4Base: String?, title: String?): String {
        val payload = listOf(hls ?: "", mp4Base ?: "", title ?: "")
            .joinToString("|") { URLEncoder.encode(it, "UTF-8") }
        return sceneUrl + PACK_MARK + payload
    }

    private data class PackedScene(val sceneUrl: String, val hls: String?, val mp4Base: String?, val title: String?)

    private fun unpackSceneUrl(url: String): PackedScene? {
        val i = url.indexOf(PACK_MARK)
        if (i < 0) return null
        fun dec(s: String?): String = try {
            URLDecoder.decode(s ?: "", "UTF-8")
        } catch (e: Exception) {
            s ?: ""
        }
        val parts = url.substring(i + PACK_MARK.length).split("|")
        val hls = dec(parts.getOrNull(0)).takeIf { it.startsWith("http") }
        val base = dec(parts.getOrNull(1)).takeIf { it.startsWith("http") }
        val title = dec(parts.getOrNull(2)).takeIf { it.isNotBlank() }
        return PackedScene(url.substring(0, i), hls, base, title)
    }

    /** every mp4 rendition is <posterBase>-lo/-hi/-hd.mp4 (verified live) */
    private fun mp4BaseFromPoster(poster: String?): String? {
        val p = poster ?: return null
        return if (p.endsWith(POSTER_SUFFIX)) p.removeSuffix(POSTER_SUFFIX) else null
    }

    private fun PlayerJson?.posterUrl(): String? =
        this?.poster?.takeIf { it.startsWith("http") }

    private fun VideoItem.toPackedCard(): SearchResponse? {
        val title = text.trim().takeIf { it.isNotBlank() } ?: return null
        val sceneUrl = fixUrl(url) ?: return null
        val pj = playerJson?.let { runCatching { tryParseJson<PlayerJson>(it) }.getOrNull() }
        val hls = pj?.hls?.takeIf { it.startsWith("http") }
        val base = pj?.poster.let { mp4BaseFromPoster(it) }
        return newMovieSearchResponse(title, packSceneUrl(sceneUrl, hls, base, title), TvType.NSFW) {
            this.posterUrl = pj.posterUrl()
        }
    }

    private fun VideoItem.toEpisode(index: Int): Episode? {
        val title = text.trim().takeIf { it.isNotBlank() } ?: return null
        val sceneUrl = fixUrl(url) ?: return null
        val pj = playerJson?.let { runCatching { tryParseJson<PlayerJson>(it) }.getOrNull() }
        val hls = pj?.hls?.takeIf { it.startsWith("http") }
        val base = pj?.poster.let { mp4BaseFromPoster(it) }
        return newEpisode(data = packSceneUrl(sceneUrl, hls, base, title)) {
            this.name = title
            this.posterUrl = pj.posterUrl()
            this.episode = index
            this.season = 1
        }
    }

    // ---------------- HOME (tag browse, HTML primary / API fallback) ----------------

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val home = try {
            val url = "$mainUrl${request.data}$page.html"
            app.get(url, headers = siteHeaders, interceptor = cfKiller).document
                .select("div.media-list div.media-list-item")
                .mapNotNull { it.toCardResult() }
        } catch (e: Exception) {
            emptyList()
        }
        if (home.isNotEmpty()) return newHomePageResponse(request.name, home, true)

        // Cloudflare blocked the HTML (or it came back empty) — the CF-free
        // API serves the newest videos for this tag. (API ignores page for
        // videos, so only page 1 has content.)
        if (page > 1) return newHomePageResponse(request.name, emptyList(), false)
        val tag = request.data.trim('/').substringAfterLast('/')
        val cards = apiVideos(tag).mapNotNull { it.toPackedCard() }
        return newHomePageResponse(request.name, cards, false)
    }

    private fun Element.toCardResult(): SearchResponse? {
        val title = this.selectFirst("img")?.attr("alt")?.trim() ?: return null
        val href = fixUrl(this.selectFirst("a")?.attr("href")) ?: return null
        val poster = this.selectFirst("img")?.attr("src")?.takeIf { it.startsWith("http") }
        return newMovieSearchResponse(title, href, TvType.NSFW) { this.posterUrl = poster }
    }

    // ---------------- SEARCH (tokened REST API) ----------------

    override suspend fun search(query: String, page: Int): SearchResponseList {
        if (query.isBlank() || page > 1) return newSearchResponseList(emptyList(), false)
        val data = apiSearchSafe(query)?.data ?: return newSearchResponseList(emptyList(), false)
        val out = mutableListOf<SearchResponse>()

        // celebs/movies load through HTML normally; the query is packed into
        // the URL so load() can rebuild the scene list from the API when
        // Cloudflare blocks the HTML.
        data.celebs.filter { it.url.contains("/view/celeb/") }.forEach { c ->
            val t = c.text.trim().takeIf { it.isNotBlank() } ?: return@forEach
            val u = fixUrl(c.url) ?: return@forEach
            out.add(
                newMovieSearchResponse(t, "$u$QUERY_MARK${URLEncoder.encode(query, "UTF-8")}", TvType.NSFW) {
                    c.thumb?.takeIf { it.isNotBlank() }?.let { this.posterUrl = "$CDN2$it" }
                }
            )
        }
        data.movies.filter { it.url.contains("/view/movie/") }.forEach { mv ->
            val t = mv.text.trim().takeIf { it.isNotBlank() } ?: return@forEach
            val u = fixUrl(mv.url) ?: return@forEach
            out.add(
                newMovieSearchResponse(t, "$u$QUERY_MARK${URLEncoder.encode(query, "UTF-8")}", TvType.NSFW) {
                    mv.thumb?.takeIf { it.isNotBlank() }?.let { this.posterUrl = "$CDN2$it" }
                }
            )
        }
        // video results are directly playable via their packed player_json
        data.videos.forEach { vd -> vd.toPackedCard()?.let { out.add(it) } }

        return newSearchResponseList(out.distinctBy { it.url }, out.isNotEmpty())
    }

    // ---------------- LOAD ----------------

    override suspend fun load(url: String): LoadResponse {
        // 1. packed scene card — playback info rides in the URL, no HTML fetch
        unpackSceneUrl(url)?.let { p ->
            val data = if (p.hls == null && p.mp4Base == null) p.sceneUrl else url
            return newMovieLoadResponse(p.title ?: "AZNude Scene", p.sceneUrl, TvType.NSFW, data) {
                this.posterUrl = p.mp4Base?.plus(POSTER_SUFFIX)
            }
        }

        // 2. celeb/movie search card with packed query — HTML first, API fallback
        if (url.contains(QUERY_MARK)) {
            val real = url.substringBefore(QUERY_MARK)
            val q = try {
                URLDecoder.decode(url.substringAfter(QUERY_MARK), "UTF-8")
            } catch (e: Exception) {
                ""
            }
            val htmlError: Exception = try {
                return loadCelebOrMovieFromHtml(real)
            } catch (e: Exception) {
                e
            }
            // Cloudflare blocked the HTML: rebuild the scene list from the
            // CF-free API (celeb scenes matched by the celeb url slug).
            val slug = real.substringAfterLast('/').removeSuffix(".html")
            val videos = apiVideos(q.ifBlank { slug }).let { list ->
                if (real.contains("/view/celeb/") && slug.isNotBlank()) {
                    list.filter { it.celebUrls?.contains(slug) == true }.ifEmpty { list }
                } else {
                    list
                }
            }
            val episodes = videos.mapIndexedNotNull { idx, v -> v.toEpisode(idx + 1) }
            if (episodes.isEmpty()) throw htmlError
            return newTvSeriesLoadResponse(q.ifBlank { slug }, real, TvType.NSFW, episodes) {
                this.posterUrl = null
            }
        }

        // 3. scene pages (azncdn / mrskin) are direct playable pages
        if (url.contains("/azncdn/") || url.contains("/mrskin/")) {
            val doc = app.get(url, headers = siteHeaders, interceptor = cfKiller).document
            val title = doc.title().trim().substringBefore(" - AZNude").ifBlank { "AZNude Scene" }
            val poster = doc.selectFirst("link[rel=preload][as=image]")?.attr("href")
                ?.takeIf { it.startsWith("http") }
            val plot = doc.selectFirst("meta[name=description]")?.attr("content")?.trim()
            val tags = doc.select("a[href*=\"/tags/vids/\"]").map { it.text().trim() }
                .filter { it.isNotBlank() }.distinct().take(12).ifEmpty { null }
            return newMovieLoadResponse(title, url, TvType.NSFW, url) {
                this.posterUrl = poster
                this.plot = plot
                this.tags = tags
            }
        }

        // 4. celeb / movie view pages -> series of scene pages
        if (url.contains("/view/celeb/") || url.contains("/view/movie/")) {
            return loadCelebOrMovieFromHtml(url)
        }

        // 5. any other page: generic movie with the page's own metadata
        val doc = app.get(url, headers = siteHeaders, interceptor = cfKiller).document
        val title = doc.selectFirst("meta[name=title]")?.attr("content")?.trim()
            ?: doc.title().trim().substringBefore(" - AZNude").ifBlank { "AZNude" }
        val poster = doc.selectFirst("link[rel=preload][as=image]")?.attr("href")
            ?.takeIf { it.startsWith("http") }
        val plot = doc.selectFirst("meta[name=description]")?.attr("content")?.trim()
        val tags = doc.select(".single-video-tags a, .video-tags-container a, a[href*=\"/tags/vids/\"]")
            .map { it.text().trim() }.filter { it.isNotBlank() }.distinct().take(12).ifEmpty { null }
        val actors = doc.select("a[href*=\"/view/celeb/\"]").map { it.text().trim() }
            .filter { it.isNotBlank() }.distinct().take(8)
            .map { ActorData(Actor(it)) }

        return newMovieLoadResponse(title, url, TvType.NSFW, url) {
            this.posterUrl = poster
            this.plot = plot
            this.tags = tags
            this.actors = actors
        }
    }

    private suspend fun loadCelebOrMovieFromHtml(url: String): LoadResponse {
        val doc = app.get(url, headers = siteHeaders, interceptor = cfKiller).document
        val title = doc.selectFirst("h1")?.text()?.trim()?.ifBlank { null }
            ?: doc.title().trim().substringBefore(" - AZNude")

        // site markup: banner wrapper is gone — first scene thumb as poster
        val poster = doc.select("div.media-list-item.video-list-item img")
            .firstOrNull()?.attr("src")?.takeIf { it.startsWith("http") }
        val plot = doc.selectFirst("meta[name=description]")?.attr("content")?.trim()
        val tags = doc.select("a[href*=\"/tags/vids/\"]").map { it.text().trim() }
            .filter { it.isNotBlank() }.distinct().take(12).ifEmpty { null }
        val rating = doc.selectFirst("span.rating-score")?.text()?.trim()
            ?.replace(Regex("[^0-9.]"), "")?.toFloatOrNull()

        val episodes = mutableListOf<Episode>()
        for (el in doc.select("div.media-list-item.video-list-item")) {
            val a = el.selectFirst("a[href]") ?: continue
            val href = fixUrl(a.attr("href")) ?: continue
            if (!href.contains("/azncdn/") && !href.contains("/mrskin/")) continue
            val img = el.selectFirst("img")
            val name = img?.attr("alt")?.trim()?.takeIf { it.isNotBlank() }
                ?: a.attr("title")?.trim()?.takeIf { it.isNotBlank() }
                ?: "Scene ${episodes.size + 1}"
            val poster2 = img?.attr("src")?.takeIf { it.startsWith("http") }
            episodes.add(newEpisode(data = href) {
                this.name = name
                this.posterUrl = poster2
                this.episode = episodes.size + 1
                this.season = 1
            })
        }

        return newTvSeriesLoadResponse(title, url, TvType.NSFW, episodes) {
            this.posterUrl = poster
            this.plot = plot
            this.tags = tags
            rating?.takeIf { it in 1f..5f }?.let { this.score = Score.from5(it) }
        }
    }

    // ---------------- LINKS ----------------

    private suspend fun emitLink(
        url: String,
        label: String,
        quality: Int,
        isHls: Boolean,
        callback: (ExtractorLink) -> Unit
    ) {
        callback(
            newExtractorLink(
                source = this.name,
                name = "$name $label",
                url = url,
                type = if (isHls) ExtractorLinkType.M3U8 else INFER_TYPE
            ) {
                this.quality = quality
                this.referer = "$mainUrl/"
            }
        )
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        if (data.isBlank()) return false

        // packed playback info: HLS + derived mp4 renditions, zero requests
        val packed = unpackSceneUrl(data)
        if (packed != null && (packed.hls != null || packed.mp4Base != null)) {
            var found = false
            packed.hls?.let { hls ->
                emitLink(hls, "HLS", Qualities.P720.value, true, callback)
                found = true
            }
            packed.mp4Base?.let { base ->
                emitLink("$base-lo.mp4", "360p", Qualities.P360.value, false, callback)
                emitLink("$base-hi.mp4", "480p", Qualities.P480.value, false, callback)
                emitLink("$base-hd.mp4", "720p", Qualities.P720.value, false, callback)
                found = true
            }
            if (found) return true
        }

        val target = packed?.sceneUrl ?: data

        // scene page embeds a jwplayer; scan its scripts (proven v2/v3 path)
        val doc = try {
            app.get(target, headers = siteHeaders, interceptor = cfKiller).document
        } catch (e: Exception) {
            return false
        }

        var found = false
        for (script in doc.select("script")) {
            val sc = script.html()
            if (!sc.contains("jwplayer") || !sc.contains("setup")) continue
            val sourcesBlock = Regex("sources:\\s*\\[\\s*(.*?)\\s*\\]", RegexOption.DOT_MATCHES_ALL)
                .find(sc)?.groupValues?.get(1) ?: continue
            Regex("file:\\s*\"([^\"]+)\"(?:\\s*,\\s*label:\\s*\"([^\"]+)\")?")
                .findAll(sourcesBlock)
                .forEach { sm ->
                    val file = sm.groupValues[1]
                    if (file.isBlank() || !file.startsWith("http")) return@forEach
                    val label = sm.groupValues[2].uppercase()
                    val quality = when (label) {
                        "LQ" -> Qualities.P240.value
                        "HQ" -> Qualities.P480.value
                        "HD" -> Qualities.P720.value
                        "FHD" -> Qualities.P1080.value
                        "4K" -> Qualities.P2160.value
                        else -> Qualities.Unknown.value
                    }
                    emitLink(file, label.ifBlank { "Source" }, quality, file.contains(".m3u8"), callback)
                    found = true
                }
        }

        // scene pages on a /view/ page: fall through to the first scene page
        if (!found) {
            val scene = doc.select("a[href*=\"/azncdn/\"], a[href*=\"/mrskin/\"]")
                .firstOrNull()?.attr("abs:href")
            if (scene != null && scene.startsWith("http")) {
                try {
                    val sd = app.get(scene, headers = siteHeaders, interceptor = cfKiller).document
                    Regex("file:\\s*\"([^\"]+)\"")
                        .findAll(sd.html())
                        .map { it.groupValues[1] }
                        .filter { it.startsWith("http") }
                        .distinct()
                        .forEach { file ->
                            emitLink(file, "Source", Qualities.Unknown.value, file.contains(".m3u8"), callback)
                            found = true
                        }
                } catch (e: Exception) {
                }
            }
        }
        return found
    }
}
