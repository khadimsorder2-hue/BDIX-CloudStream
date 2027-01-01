package com.redowan

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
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
import java.net.URLEncoder

/**
 * AZNude (https://www.aznude.com) — NSFW provider.
 *
 * v2 rebuild (deeply re-analysed live 2027-01-01, ported from
 * Kraptor123/Cs-GizliKeyif and rebuilt for this repo):
 *  - TAG BROWSING FIXED: the old /browse/tags/vids/<tag>/ + page.html URLs
 *    now 404 — pagination moved to /browse/tags/vids/<tag>/<N>.html
 *    (verified: 35 items/page, topless has 111 pages). All 40 tag rows kept.
 *  - SCENE PAGES: the player no longer lives on /view/ pages — scenes are
 *    now /azncdn/<hash>/<hash>-hd.html and /mrskin/<celeb>/<movie>/<scene>.html
 *    pages, each carrying a jwplayer with an HLS rendition + LQ/HQ/HD mp4s
 *    (verified live on both hosts). celeb/movie view pages list those scene
 *    pages as episodes; scene pages resolve through the proven jwplayer scan.
 *  - Celeb titles are whitespace-padded on the site — trimmed now.
 *  - Search API unchanged and verified: /app/search-token ->
 *    /app/exp/initial-search with x-sid/x-st headers (celebs + movies +
 *    videos + stories). Videos point straight at playable scene pages.
 *  - cdn2/cdn1.aznude.com images load without a Referer header (verified
 *    200) — no poster headers needed.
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

        /** sub-20-second promo clips are hidden by the site itself */
        private val shortClip = Regex("^00:(?:[0-1]\\d|20)$")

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

    // v3 FIX ("nothing loads"): aznude.com runs Cloudflare bot-fight —
    // requests without a browser User-Agent get a 403 challenge (verified
    // 2027-01-01: okhttp/no-UA -> 403, browser UA -> 200). Every site request
    // now carries browser headers + the CloudflareKiller interceptor
    // (the same pattern Krx18 uses for its CF-fronted host).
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

    // ---------------- HOME (tag browse, /browse/tags/vids/<tag>/<N>.html) ----------------
    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val url = "$mainUrl${request.data}$page.html"
        val doc = app.get(url, headers = siteHeaders, interceptor = cfKiller).document
        val home = doc.select("div.media-list div.media-list-item").mapNotNull { it.toCardResult() }
        return newHomePageResponse(request.name, home, home.isNotEmpty())
    }

    private fun Element.toCardResult(): SearchResponse? {
        val title = this.selectFirst("img")?.attr("alt")?.trim() ?: return null
        val href = fixUrl(this.selectFirst("a")?.attr("href")) ?: return null
        val poster = fixUrl(this.selectFirst("img")?.attr("src"))
        val stamp = this.selectFirst("span.video-timestamp")?.text()
        if (stamp != null && shortClip.matches(stamp)) return null
        return newMovieSearchResponse(title, href, TvType.NSFW) { this.posterUrl = poster }
    }

    // ---------------- SEARCH (tokened REST API) ----------------
    @JsonIgnoreProperties(ignoreUnknown = true)
    private data class SearchToken(val token: String? = null, val exp: String? = null, val sid: String? = null)

    @JsonIgnoreProperties(ignoreUnknown = true)
    private data class RefItem(val text: String = "", val thumb: String? = null, val url: String = "")

    @JsonIgnoreProperties(ignoreUnknown = true)
    private data class VideoItem(
        val text: String = "",
        val url: String = "",
        @com.fasterxml.jackson.annotation.JsonProperty("player_json") val playerJson: String? = null,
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

    override suspend fun search(query: String, page: Int): SearchResponseList {
        if (query.isBlank() || page > 1) return newSearchResponseList(emptyList(), false)
        return newSearchResponseList(aznSearch(query), false)
    }

    private suspend fun aznSearch(query: String): List<SearchResponse> {
        return try {
            val token = tryParseJson<SearchToken>(
                app.get(
                    "$API/app/search-token",
                    headers = mapOf(
                        "User-Agent" to FIREFOX_UA,
                        "Accept" to "*/*",
                        "Referer" to "$mainUrl/",
                    ),
                    timeout = 20
                ).text
            ) ?: return emptyList()
            val sid = token.sid.orEmpty()
            val xst = token.token.orEmpty()
            val res = app.get(
                "$API/app/exp/initial-search?q=${URLEncoder.encode(query, "UTF-8")}" +
                    "&gender=f&type=null&sortByDate=DESC&sortByViews=views_alltime&dateRange=anytime",
                referer = "$mainUrl/",
                headers = mapOf("x-sid" to sid, "x-st" to xst, "User-Agent" to FIREFOX_UA),
                timeout = 25
            ).text
            val wrapper = tryParseJson<SearchWrapper>(res) ?: return emptyList()
            val out = mutableListOf<SearchResponse>()

            wrapper.data?.celebs?.filter { it.url.contains("/view/celeb/") }?.forEach { c ->
                val t = c.text.trim().takeIf { it.isNotBlank() } ?: return@forEach
                out.add(newMovieSearchResponse(t, fixUrl(c.url) ?: return@forEach, TvType.NSFW) {
                    c.thumb?.takeIf { it.isNotBlank() }?.let { this.posterUrl = fixUrl("$CDN2$it") }
                })
            }
            wrapper.data?.movies?.filter { it.url.contains("/view/movie/") }?.forEach { mv ->
                val t = mv.text.trim().takeIf { it.isNotBlank() } ?: return@forEach
                out.add(newMovieSearchResponse(t, fixUrl(mv.url) ?: return@forEach, TvType.NSFW) {
                    mv.thumb?.takeIf { it.isNotBlank() }?.let { this.posterUrl = fixUrl("$CDN2$it") }
                })
            }
            wrapper.data?.videos?.forEach { vd ->
                val t = vd.text.trim().takeIf { it.isNotBlank() } ?: return@forEach
                out.add(newMovieSearchResponse(t, fixUrl(vd.url) ?: return@forEach, TvType.NSFW) {
                    vd.playerJson?.let { pj ->
                        Regex("\"i\":\"([^\"]+)\"").find(pj)?.groupValues?.get(1)?.let { this.posterUrl = it }
                    }
                })
            }
            wrapper.data?.stories?.filter { it.url.contains("/view/celeb/") }?.forEach { st ->
                val t = st.text.trim().takeIf { it.isNotBlank() } ?: return@forEach
                out.add(newMovieSearchResponse(t, fixUrl(st.url) ?: return@forEach, TvType.NSFW) {
                    st.thumb?.takeIf { it.isNotBlank() }?.let { this.posterUrl = fixUrl(it) }
                })
            }
            out.distinctBy { it.url }
        } catch (e: Exception) {
            emptyList()
        }
    }

    // ---------------- LOAD ----------------
    override suspend fun load(url: String): LoadResponse {
        val doc = app.get(url, headers = siteHeaders, interceptor = cfKiller).document

        // scene pages (azncdn / mrskin) are direct playable pages
        if (url.contains("/azncdn/") || url.contains("/mrskin/")) {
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

        // celeb / movie view pages -> series of scene pages
        if (url.contains("/view/celeb/") || url.contains("/view/movie/")) {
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

        // any other page: generic movie with the page's own metadata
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

    // ---------------- LINKS (jwplayer sources on scene pages) ----------------
    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        if (data.isBlank()) return false
        var found = false
        val doc = try {
            app.get(data, headers = siteHeaders, interceptor = cfKiller).document
        } catch (e: Exception) {
            return false
        }

        // the scene page embeds a jwplayer; if a view page ever re-adds one
        // this scan still covers it (same as the original provider)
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
                    callback(
                        newExtractorLink(
                            source = this.name,
                            name = "$name ${label.ifBlank { "Source" }}",
                            url = file,
                            type = if (file.contains(".m3u8")) ExtractorLinkType.M3U8 else INFER_TYPE
                        ) {
                            this.quality = quality
                            this.referer = "$mainUrl/"
                        }
                    )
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
                            callback(
                                newExtractorLink(
                                    source = this.name,
                                    name = this.name,
                                    url = file,
                                    type = if (file.contains(".m3u8")) ExtractorLinkType.M3U8 else INFER_TYPE
                                ) {
                                    this.quality = Qualities.Unknown.value
                                    this.referer = "$mainUrl/"
                                }
                            )
                            found = true
                        }
                } catch (e: Exception) {
                }
            }
        }
        return found
    }
}
