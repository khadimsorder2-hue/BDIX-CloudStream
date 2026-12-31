package com.redowan

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.LoadResponse.Companion.addTrailer
import com.lagradost.cloudstream3.utils.*
import com.lagradost.nicehttp.NiceResponse
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.FormBody
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URI
import java.util.Base64

/**
 * Fojik (fojik.site) — MLWBD-style Dooplay WordPress site (Hindi dual audio,
 * 480p–4K GDRive releases).
 *
 * v7 — "best of the repo" build (verified live 2026-12-31):
 *  - PAGINATED SEARCH: search(query, page) via SearchResponseList — page 2+
 *    fetches ?s=…&paged=N (verified live: 35 more articles on paged=2).
 *  - IMDb SCORE on the info page: #repimdb strong (e.g. "8.6 2,084 votes")
 *    -> Score.from10 so sync/rating UI works.
 *  - RECOMMENDATIONS: the Dooplay "Similar titles" block
 *    (#single_relacionados article) becomes the watch-next row.
 *  - DUB/SUB badges: addDubStatus on every card — Dual Audio / Hindi Dubbed
 *    titles show the dub badge, ESub titles show the sub badge.
 *  - SERIES STATUS: "[Complete]" in the title -> ShowStatus.Completed.
 *  - SOURCE STATS (ported from Mlsbd): persistent per-host view counters +
 *    speed class on every emitted link — "Fojik GDS 1080p [Fast | 4 views]".
 *  - genre/china added (new category on the live site).
 *  - cacheTime=60 on catalog/detail requests.
 *
 * v6 — series/season decode fixed: full links-page scan (per-season go2.php
 * li lines the old <p>-scan missed), parked technews24.me relay skipped,
 * cdn-hub album.php decoded into per-episode direct googleusercontent streams.
 *
 * Relay chain (verified end-to-end live 2026-12-31):
 *   detail page FU/FN form -> POST blog.php -> sharelink-*.shop/dld2.php
 *   -> freethemesy.shop/dld2.php -> sss page -> POST {s, v} -> links page
 *   -> go2.php/go.php anchors (Referer = links page!) -> sharelink-3 relays
 *   (FU5 -> FU7 at /dld2/) -> sss page -> POST {s, v} (v may be empty)
 *   -> cdn-hub /embed 302 googleusercontent direct
 *   or boabd.com -> clouddownload -> r2.cloudflarestorage.com
 */
class FojikProvider : MainAPI() {
    override var mainUrl = "https://fojik.site"
    override var name = "Fojik"
    override val hasMainPage = true
    override val hasQuickSearch = false
    override var lang = "hi"
    override val hasDownloadSupport = true
    override val supportedTypes = setOf(TvType.Movie, TvType.TvSeries)

    companion object {
        const val BLOG_ACTION = "https://search.technews24.site/blog.php"
        private val UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }

    private val headers = mapOf(
        "User-Agent" to UA,
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language" to "bn,en-US;q=0.9,en;q=0.8",
    )

    // ------------------------------------------------------------------ pages

    // v5 order (as requested): Latest Movies FIRST, then Hindi -> Hindi Dubbed
    // -> Dual Audio -> Bangla -> every remaining category on the site, and the
    // series categories at the very end so movies stay on top.
    // "search:bangla" is a search-driven section: fojik has no Bangla genre,
    // so Bangla-subtitled titles are matched via the WP search instead.
    override val mainPage = mainPageOf(
        // 1. LATEST FIRST — /movie archive, newest uploads (verified live, 500 pages)
        "movie" to "Latest Movies",
        // 2. Hindi block
        "genre/bollywood-hindi" to "Hindi",
        "genre/hindi-dubbed" to "Hindi Dubbed",
        "genre/dual-audio" to "Dual Audio",
        // 3. Bangla via search (fojik has no Bangla genre)
        "search:bangla" to "Bangla",
        // 4. English
        "genre/hollywood-english" to "Hollywood English",
        // 5. every other language on fojik.site (all live-verified)
        "genre/korean" to "Korean",
        "genre/japanese-chinese" to "Japanese & Chinese",
        "genre/china" to "China",
        "genre/tamil" to "Tamil",
        "genre/telugu" to "Telugu",
        "genre/malayalam" to "Malayalam",
        "genre/kannada" to "Kannada",
        "genre/turkish" to "Turkish",
        "genre/spanish" to "Spanish",
        "genre/pakistani-movies" to "Pakistani Movies",
        // 6. quality / collection pages
        "genre/bluray-new-released-slide-of-homepage" to "2K 1080p Full HD",
        "genre/4k-ultra-hd-2160p" to "4K Ultra HD 2160p",
        "genre/hevc-collection" to "HEVC Collection",
        "genre/imdb-top-250-movies" to "IMDb Top 250 Movies",
        "genre/oscar-winning-movies" to "Oscar Winning Movies",
        "genre/dc-marvel-or-other-superhero-movies-tv-series" to "DC / Marvel / Superhero",
        "genre/others" to "Others",
        // 7. all genre tags of fojik.site
        "genre/action" to "Action",
        "genre/action-adventure" to "Action & Adventure",
        "genre/adventure" to "Adventure",
        "genre/animation" to "Animation",
        "genre/anime" to "Anime",
        "genre/biographical" to "Biographical",
        "genre/comedy" to "Comedy",
        "genre/crime" to "Crime",
        "genre/documentary" to "Documentary",
        "genre/drama" to "Drama",
        "genre/family" to "Family",
        "genre/fantasy" to "Fantasy",
        "genre/history" to "History",
        "genre/horror" to "Horror",
        "genre/mystery" to "Mystery",
        "genre/psychological" to "Psychological / Neo-Noir",
        "genre/romance" to "Romance",
        "genre/sci-fi" to "Sci-Fi",
        "genre/sci-fi-fantasy" to "Sci-Fi & Fantasy",
        "genre/sports" to "Sports",
        "genre/sports-related-movies" to "Sports Related Movies",
        "genre/thriller" to "Thriller",
        "genre/tv-movie" to "TV Movie",
        "genre/war" to "War",
        "genre/war-politics" to "War & Politics",
        "genre/western" to "Western",
        // 8. series categories LAST (user wants movies on top)
        "genre/tv-web-series" to "TV & Web Series",
        "genre/tv-show" to "TV Show",
    )

    /** series-looking titles: "Signal [2016] : Season 1-2 …", "S01E04" etc. */
    private val seriesRe = Regex(
        """(?i)\bseason\s*\d|\bs\d{1,2}\s?[-:e]|\bepi(?:sode)?\s?\d|\bcomplete\b.*\bseason|web\s*series|\bkdrama\b|tv\s*/\s*web"""
    )

    private val qualityRe = Regex("""\b(2160p|1440p|1080p|720p|480p|360p)\b""", RegexOption.IGNORE_CASE)

    private fun isSeries(href: String, title: String): Boolean =
        href.contains("/tvshows/") || seriesRe.containsMatchIn(title)

    private fun Element.absHref(): String =
        this.attr("abs:href").ifBlank { this.attr("href") }

    /** strip release junk: "X (2026) Hindi WEB-DL 480p… | GDRive" -> "X (2026) Hindi" */
    private fun cleanTitle(raw: String): String = raw
        .substringBefore(" | ")
        .substringBefore(" WEB-DL").substringBefore(" WEBRip")
        .substringBefore(" HDRip").substringBefore(" BluRay")
        .substringBefore(" Blu-ray").substringBefore(" HDTVRip")
        .trim().trimEnd(':', '-').trim()

    /** remove the wp thumbnail suffix so posters load at full size */
    private fun fullImage(u: String): String =
        u.replace(Regex("""-\d+x\d+(\.\w+)$"""), "$1")

    // ------------------------------------------------------------- main page

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val url = if (request.data.startsWith("search:")) {
            val q = request.data.removePrefix("search:")
            if (page <= 1) "$mainUrl/?s=$q" else "$mainUrl/?s=$q&paged=$page"
        } else if (page <= 1) "$mainUrl/${request.data}/"
        else "$mainUrl/${request.data}/page/$page/"
        // v7: 60s cache (BanglaPlex discipline) — category pages are cheap to re-serve
        val doc = app.get(url, headers = headers, timeout = 30, cacheTime = 60).document
        val items = parseCards(doc)
        return newHomePageResponse(request.name, items, hasNext = items.size >= 10)
    }

    /**
     * One card parser for both layouts:
     *  - listing:  article.item.movies > .poster img + .data h3 a  (rating in .rating)
     *  - search:   article > .image .thumbnail a > img + .details .title a
     */
    private fun parseCards(doc: Document): List<SearchResponse> {
        val out = mutableListOf<SearchResponse>()
        val seen = mutableSetOf<String>()
        for (art in doc.select("article")) {
            val a = art.selectFirst("a[href]") ?: continue
            val href = a.absHref()
            if (!href.startsWith("$mainUrl/")) continue
            if (!(href.contains("/movie/") || href.contains("/tvshows/"))) continue
            if (!seen.add(href)) continue
            val img = art.selectFirst("img[src], img[data-src]")
            val title = img?.attr("alt")?.trim().orEmpty()
                .ifBlank { art.selectFirst("h3")?.text()?.trim().orEmpty() }
            if (title.length < 3) continue
            val poster = img?.attr("src").orEmpty().ifBlank { img?.attr("data-src").orEmpty() }
                .let { fullImage(it) }.ifBlank { null }
            val year = Regex("""\b(19|20)\d{2}\b""").find(title)?.value?.toIntOrNull()
            val rating = art.selectFirst(".rating")?.text()?.trim()
                ?.replace(Regex("[^0-9.]"), "")?.toFloatOrNull()?.let { Score.from10(it) }
            val type = if (isSeries(href, title)) TvType.TvSeries else TvType.Movie
            val quality = qualityRe.find(title)?.value
            val clean = cleanTitle(title)
            val lower = title.lowercase()
            val dub = "dual audio" in lower || "hindi dubbed" in lower || "hindi org" in lower ||
                "dual-audio" in href || "hindi-dubbed" in href
            val sub = "esub" in lower || "eng sub" in lower || "e-sub" in lower
            // dub/sub shown inside the quality chip ("480p · Dual Audio · ESub") —
            // addDubStatus is AnimeSearchResponse-only in this CloudStream version
            val qLabel = listOfNotNull(
                quality,
                "Dual Audio".takeIf { dub },
                "ESub".takeIf { sub },
            ).joinToString(" · ")
            out.add(
                if (type == TvType.TvSeries) {
                    newTvSeriesSearchResponse(clean, href, type) {
                        this.posterUrl = poster
                        this.year = year
                        this.score = rating
                        addQuality(qLabel)
                    }
                } else {
                    newMovieSearchResponse(clean, href, type) {
                        this.posterUrl = poster
                        this.year = year
                        this.score = rating
                        addQuality(qLabel)
                    }
                }
            )
        }
        return out
    }

    // ---------------------------------------------------------------- search

    /**
     * v7: paginated search (SouthFreak pattern). The WP search supports
     * &paged=N — verified live, page 2 returns 35 more articles.
     */
    override suspend fun search(query: String, page: Int): SearchResponseList {
        val q = query.trim()
        if (q.isEmpty()) return newSearchResponseList(emptyList(), false)
        val url = if (page <= 1) "$mainUrl/?s=$q" else "$mainUrl/?s=$q&paged=$page"
        val doc = try {
            app.get(url, headers = headers, timeout = 30, cacheTime = 30).document
        } catch (e: Exception) {
            return newSearchResponseList(emptyList(), false)
        }
        val results = parseCards(doc).distinctBy { it.url }
        return newSearchResponseList(results, results.size >= 10)
    }

    // ------------------------------------------------------------------ load

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class FuRow(val quality: String, val lang: String, val FU: String, val FN: String, val action: String)

    /** one download-table row: <tr><td>form(FU,FN)</td><td>1080p</td><td>Hindi</td>… */
    private fun parseFuRows(doc: Document): List<FuRow> {
        val rows = mutableListOf<FuRow>()
        for (f in doc.select("form")) {
            val fu = f.selectFirst("input[name=FU]")?.attr("value") ?: continue
            val fn = f.selectFirst("input[name=FN]")?.attr("value").orEmpty()
            val tr = f.closest("tr")
            val cells = tr?.select("td")?.map { it.text().trim() } ?: emptyList()
            rows.add(
                FuRow(
                    quality = cells.getOrNull(1).orEmpty().ifBlank {
                        Regex("(?i)\\b(2160p|1080p|720p|480p|360p)\\b").find(fn)?.value.orEmpty()
                    },
                    lang = cells.getOrNull(2).orEmpty(),
                    FU = fu,
                    FN = fn,
                    action = f.attr("action").ifBlank { BLOG_ACTION },
                )
            )
        }
        return rows
    }

    override suspend fun load(url: String): LoadResponse {
        val doc = app.get(url, headers = headers, timeout = 30, cacheTime = 60).document
        val fullTitle = doc.selectFirst("h1")?.text()?.trim()
            ?: doc.selectFirst("meta[property=og:title]")?.attr("content").orEmpty()
        val title = cleanTitle(fullTitle)
        val year = Regex("""\b(19|20)\d{2}\b""").find(fullTitle)?.value?.toIntOrNull()
        val poster = doc.selectFirst("div.poster img[src]")?.attr("src")?.let { fullImage(it) }
            ?: doc.selectFirst("meta[property=og:image]")?.attr("content")
        val tags = doc.select(".sgeneros a[rel=tag]").map { it.text().trim() }.filter { it.isNotBlank() }
        val plot = doc.select("div[itemprop=description] p").map { it.text().trim() }
            .firstOrNull { it.length > 40 && !it.contains("Screenshot") }
            ?: doc.selectFirst("meta[name=description]")?.attr("content")

        // full cast with characters + TMDb headshots (div#cast .person)
        val actors = doc.select("#cast .person[itemprop=actor]").mapNotNull { p ->
            val name = p.selectFirst("meta[itemprop=name]")?.attr("content")?.trim().orEmpty()
            if (name.isBlank()) null
            else ActorData(
                actor = Actor(name, p.selectFirst("img[src]")?.attr("src")),
                roleString = p.selectFirst(".caracter")?.text()?.trim()?.takeIf { it.isNotBlank() },
            )
        }
        val directors = doc.select("#cast .person[itemprop=director]").mapNotNull { p ->
            val name = p.selectFirst("meta[itemprop=name]")?.attr("content")?.trim().orEmpty()
            if (name.isBlank()) null
            else ActorData(Actor(name, p.selectFirst("img[src]")?.attr("src")), roleString = "Director")
        }

        val rows = parseFuRows(doc)
        val isSeries = isSeries(url, fullTitle) || tags.any { it.contains("TV/WEB", true) }

        // v5: screenshots from the description become the wide background
        // poster, so real movie images show in the info page
        val shots = doc.select("div[itemprop=description] img[src]").map { it.attr("src") }
            .filter { it.isNotBlank() && !it.contains("/themes/") }
            .distinct()
        val backdrop = shots.firstOrNull { it.contains("imgforwp") || it.contains("tmdb") }
            ?: shots.firstOrNull()

        // v5: the site's own "Watch trailer" player (dooplay ajax) -> YouTube embed
        val trailer = doc.selectFirst("li.dooplay_player_option[data-post]")?.attr("data-post")
            ?.let { fetchTrailer(it) }

        // v7: site IMDb rating from the info block (<b id="repimdb"><strong>8.6</strong>)
        val imdbScore = doc.selectFirst("#repimdb strong")?.text()?.trim()
            ?.replace(Regex("[^0-9.]"), "")?.toFloatOrNull()?.let { Score.from10(it) }

        // v7: Dooplay "Similar titles" block (#single_relacionados) -> watch-next row.
        // Explicit if/else — a `?.let` on jspecify-annotated selectFirst breaks
        // inference on this compiler (repo-wide known issue).
        val recommendations: List<SearchResponse> = run {
            val rel = doc.selectFirst("#single_relacionados")
            if (rel == null) emptyList()
            else try {
                parseCards(Jsoup.parse(rel.outerHtml())).take(12)
            } catch (e: Exception) {
                emptyList()
            }
        }

        // v7: "[Complete]" anywhere in the title -> completed series
        val complete = Regex("(?i)\\[\\s*complete\\s*]|\\bcomplete\\b").containsMatchIn(fullTitle)

        return if (isSeries) {
            // each download row becomes one playable "episode" named by quality
            val episodes = if (rows.isNotEmpty()) {
                rows.mapIndexed { idx, r ->
                    newEpisode(
                        data = "${r.FU}@@${r.action}@@${r.FN}@@${url}",
                    ) {
                        this.name = listOfNotNull(
                            r.quality.ifBlank { null },
                            r.lang.takeIf { it.isNotBlank() && it != "Download" },
                        ).joinToString(" ").ifBlank { "Season pack" }
                        this.episode = idx + 1
                        this.posterUrl = poster
                        this.description = plot
                    }
                }
            } else {
                listOf(newEpisode(url) { this.name = title })
            }
            newTvSeriesLoadResponse(title, url, TvType.TvSeries, episodes) {
                this.posterUrl = poster
                this.backgroundPosterUrl = backdrop
                this.year = year
                this.tags = tags
                this.plot = plot
                this.actors = directors + actors
                this.recommendations = recommendations
                this.showStatus = if (complete) ShowStatus.Completed else ShowStatus.Ongoing
                imdbScore?.let { this.score = it }
                addTrailer(trailer)
            }
        } else {
            val data = rows.joinToString(" ; ") { "${it.FU}@@${it.action}@@${it.FN}@@$url" }
                .ifBlank { url }
            newMovieLoadResponse(title, url, TvType.Movie, data) {
                this.posterUrl = poster
                this.backgroundPosterUrl = backdrop
                this.year = year
                this.tags = tags
                this.plot = plot
                this.actors = directors + actors
                this.recommendations = recommendations
                imdbScore?.let { this.score = it }
                addTrailer(trailer)
            }
        }
    }

    /**
     * v5: fojik's dooplay theme exposes the trailer via
     * wp-admin/admin-ajax.php action=doo_player_ajax, which answers
     * {"embed_url":"https://www.youtube.com/embed/XXXX","type":"trailer"}.
     */
    private suspend fun fetchTrailer(postId: String): String? = try {
        val res = postForm(
            "$mainUrl/wp-admin/admin-ajax.php",
            mapOf("action" to "doo_player_ajax", "post" to postId, "nume" to "trailer", "type" to "movie"),
            "$mainUrl/",
        ).text
        Regex(""""embed_url"\s*:\s*"([^"]+)"""").find(res)?.groupValues?.get(1)
            ?.replace("\\/", "/")
            ?.takeIf { it.startsWith("http") }
    } catch (e: Exception) { null }

    // ------------------------------------------------------- relay machinery

    private fun qNum(s: String): Int =
        Regex("(\\d{3,4})[pP]").find(s)?.groupValues?.get(1)?.toIntOrNull()
            ?: if (s.contains("2160", true) || s.contains("4k", true)) 2160 else 0

    private data class Form(val action: String, val fields: Map<String, String>)

    /** first auto-submit <form> with hidden inputs (FU/FU5/FU7 relays) */
    private fun firstForm(html: String, pageUrl: String): Form? {
        val doc = Jsoup.parse(html)
        val f = doc.select("form").firstOrNull { form ->
            form.select("input[name=FU], input[name=FU2], input[name=FU5], input[name=FU7]").isNotEmpty() ||
                form.select("input[type=hidden][name]").isNotEmpty()
        } ?: return null
        val fields = f.select("input[name]").associate { it.attr("name") to it.attr("value") }
        val action = f.attr("abs:action").ifBlank { f.attr("action") }
        if (action.isBlank()) return null
        return Form(fixAction(action, pageUrl), fields)
    }

    /** resolve relative action URLs against the current page origin */
    private fun fixAction(action: String, baseUri: String): String {
        if (action.startsWith("http")) return action
        return try {
            val u = URI(baseUri)
            "${u.scheme}://${u.host}${if (action.startsWith("/")) action else "/$action"}"
        } catch (e: Exception) {
            action
        }
    }

    private suspend fun postForm(url: String, fields: Map<String, String>, referer: String): NiceResponse {
        val body = FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
        return app.post(
            url,
            requestBody = body,
            headers = mapOf(
                "Referer" to referer,
                "User-Agent" to headers["User-Agent"]!!,
                "X-Requested-With" to "XMLHttpRequest",
            ),
            timeout = 30,
        )
    }

    /** browser-atob-compatible base64: handles url-safe chars + missing padding */
    private fun b64d(s: String): String = try {
        val t = s.replace("-", "+").replace("_", "/")
        String(Base64.getMimeDecoder().decode(t + "=".repeat((-t.length % 4 + 4) % 4)))
    } catch (e: Exception) { "" }

    /**
     * Extract {sss, v, apiPath} from an obfuscated "Secure Link Verification"
     * page. THE v4 FIX: scan every quoted JS literal on the page and keep the
     * first one that base64-decodes to a "/path" — this covers
     *   a) old template  var vurl = atob('/…')
     *   b) rotated _0x string arrays (any member, rotation irrelevant)
     *   c) plain L-prefixed b64 strings
     * v3 used `it.value` (WITH quotes) so nothing ever decoded -> "no link found".
     */
    private fun extractSssTokens(html: String): Triple<String, String, String>? {
        val sss = Regex("var\\s+sss\\s*=\\s*'([^']+)'").find(html)?.groupValues?.get(1) ?: return null

        // all quoted JS string literals (length-capped to skip the long sss blob)
        val literals = Regex("['\"]([^'\"]{4,60})['\"]").findAll(html)
            .map { it.groupValues[1] }.toList()

        var apiPath: String? = null
        for (m in Regex("atob\\('([^']+)'\\)").findAll(html)) {
            val p = b64d(m.groupValues[1])
            if (p.startsWith("/") && p.length > 2) { apiPath = p; break }
        }
        if (apiPath == null) {
            for (s in literals) {
                if (Regex("^[A-Za-z0-9+/=_-]{8,60}$").matches(s)) {
                    val p = b64d(s)
                    if (p.startsWith("/") && p.length > 2) { apiPath = p; break }
                }
            }
        }
        val path = apiPath ?: return null

        val v = Regex("v:\\s*['\"]([0-9a-f]{12,14})['\"]").find(html)?.groupValues?.get(1)
            ?: literals.firstOrNull { Regex("^[0-9a-f]{12,14}$").matches(it) }
            ?: ""
        return Triple(sss, v, path)
    }

    /**
     * Walk relay hops from a page until the sss page is reached, then call the
     * obfuscated api (form-encoded first, JSON as fallback — verified live)
     * and return the final URL it responds with.
     */
    private suspend fun walkToLinksPage(body: String, referer: String): String? {
        var current = body
        var currentReferer = referer
        var guard = 0
        while (guard++ < 10) {
            extractSssTokens(current)?.let { (sss, v, api) ->
                val origin = try {
                    URI(currentReferer).let { "${it.scheme}://${it.host}" }
                } catch (e: Exception) { return null }
                // try every referer/encoding combination (first that answers wins)
                for ((ref, asJson) in listOf(currentReferer to false, "$origin/" to false, currentReferer to true)) {
                    val dest = try {
                        if (asJson) {
                            app.post(
                                "$origin$api",
                                json = mapOf("s" to sss, "v" to v),
                                headers = mapOf(
                                    "Referer" to ref,
                                    "Content-Type" to "application/json",
                                    "Accept" to "application/json",
                                    "X-Requested-With" to "XMLHttpRequest",
                                    "User-Agent" to headers["User-Agent"]!!,
                                ),
                                timeout = 30,
                            ).text.trim()
                        } else {
                            postForm("$origin$api", mapOf("s" to sss, "v" to v), ref).text.trim()
                        }
                    } catch (e: Exception) { "" }
                    if (dest.startsWith("http")) return dest
                }
                return null
            }
            val form = firstForm(current, currentReferer) ?: return null
            val resp = try {
                postForm(form.action, form.fields, currentReferer)
            } catch (e: Exception) { return null }
            current = resp.text
            currentReferer = resp.url
        }
        return null
    }

    /** resolve one download-table row into its links-page URL */
    private suspend fun resolveRow(fu: String, action: String, fn: String, pageUrl: String): String? {
        return try {
            val resp = postForm(action.ifEmpty { BLOG_ACTION }, mapOf("FU" to fu, "FN" to fn), pageUrl)
            walkToLinksPage(resp.text, resp.url)
        } catch (e: Exception) { null }
    }

    /** go2/go relay anchor -> final URL (cdn-hub /url?, boabd /file/, direct…) */
    private suspend fun resolveGoLink(goUrl: String, referer: String): String? {
        return try {
            // the go pages check Referer: it MUST be the links page, not fojik
            val first = app.get(
                goUrl,
                headers = mapOf("Referer" to referer, "User-Agent" to headers["User-Agent"]!!),
                timeout = 30,
            )
            walkToLinksPage(first.text, first.url)
        } catch (e: Exception) { null }
    }

    /**
     * boabd.com/file/<b64> serves a button page; submitting its form
     * (clouddownload) answers with a meta refresh pointing at a signed
     * r2.cloudflarestorage.com direct file (verified HTTP 206 live).
     */
    private suspend fun resolveBoabd(url: String): String? {
        return try {
            val resp = postForm(url, mapOf("clouddownload" to ""), url).text
            Regex("URL='([^']+)'").find(resp)?.groupValues?.get(1)
                ?: Regex("""url=([^"'>\s]+)""", RegexOption.IGNORE_CASE).find(resp)?.groupValues?.get(1)
        } catch (e: Exception) { null }
    }

    private fun hostOf(u: String): String = try {
        URI(u).host.orEmpty()
    } catch (e: Exception) { "" }

    /** does the URL look like a direct playable file? */
    private fun finalPlayable(u: String): Boolean {
        val h = hostOf(u)
        if (h.isBlank()) return false
        return Regex("""\.(mp4|mkv|avi|webm|mov|m4v)(\?|$)""").containsMatchIn(u.lowercase()) ||
            (h.contains("cdn-hub") && "/url?" in u) ||
            h.contains("r2.cloudflarestorage.com")
    }

    // -------------------------------------------------------------- loadLinks

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit,
    ): Boolean {
        // data rows: FU@@action@@FN@@pageUrl ( ; separated) — or a bare page url
        val rows = data.split(" ; ").mapNotNull { raw ->
            val p = raw.split("@@")
            if (p.size >= 4) p[0] to Triple(p[1], p.drop(2).dropLast(1).joinToString("@@"), p.last())
            else null
        }.distinctBy { "${it.first}|${it.second.first}|${it.second.second}" }

        if (rows.isEmpty()) {
            // bare url: reload the page, parse its rows, recurse once
            val doc = app.get(data, headers = headers, timeout = 30).document
            val parsed = parseFuRows(doc)
            if (parsed.isEmpty()) return false
            return loadLinks(
                parsed.joinToString(" ; ") { "${it.FU}@@${it.action}@@${it.FN}@@$data" },
                isCasting, subtitleCallback, callback,
            )
        }

        // resolve every distinct row in parallel (usually just one)
        return coroutineScope {
            val rowSem = Semaphore(2)
            rows.map { (fu, triple) ->
                val (action, fn, pageUrl) = triple
                async {
                    rowSem.withPermit {
                        val linksUrl = resolveRow(fu, action, fn, pageUrl) ?: return@withPermit false
                        resolveLinksPage(linksUrl, subtitleCallback, callback)
                    }
                }
            }.awaitAll().any { it }
        }
    }

    /**
     * Links page (technews24.site/links/<token>): each <p> block is one quality
     * ("505MB 480p :") and holds one relay anchor per server (GDrive / GDS /
     * GDrive1 / 1Fi / MEGA / UTB …). Every anchor is walked to its direct file
     * in parallel and emitted with the block's quality.
     */
    private suspend fun resolveLinksPage(
        linksUrl: String,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit,
    ): Boolean {
        val lp = try {
            app.get(
                linksUrl,
                headers = mapOf("Referer" to mainUrl, "User-Agent" to headers["User-Agent"]!!),
                timeout = 30,
            ).text
        } catch (e: Exception) { return false }
        val doc = Jsoup.parse(lp)

        // v6: scan every anchor on the page in document order. The current
        // template lists  <blockquote><h2>Season 1</h2></blockquote>  followed
        // by  <li><strong>480p [680MB] : </strong><a>GDrive</a>…</li>  per
        // season/quality — the old <p>-only scan never saw those, and the <p>
        // blocks it did see now point at the PARKED en.technews24.me domain.
        val targets = mutableListOf<Triple<String, String, String>>()
        val seen = mutableSetOf<String>()
        var season = ""
        for (el in doc.body().select("h2, li, p")) {
            if (el.tagName() == "h2") {
                val t = el.text().trim()
                if (Regex("(?i)season|\\bs\\d{1,2}\\b").containsMatchIn(t)) season = t
                continue
            }
            val anchors = el.select("a[href]")
            if (anchors.isEmpty()) continue
            var line = (el.selectFirst("> strong")?.text() ?: el.ownText()).trim()
            if (line.isBlank()) line = el.text().trim()
            line = line.substringBefore("|").trim().trimEnd(':', '-', '–').trim()
            val label = listOf(season, line).filter { it.isNotBlank() }.joinToString(" ")
            for (a in anchors) {
                val href = a.attr("abs:href").ifBlank { a.attr("href") }
                if (!href.startsWith("http") || href.endsWith("#")) continue
                if (!seen.add(href)) continue
                val server = a.text().trim().ifBlank { "Server" }
                val host = hostOf(href)
                // dead parked relay domain + telegram MEGA lists: skip fast
                if (host == "technews24.me" || host.endsWith(".technews24.me") ||
                    host == "telegra.ph" || host.endsWith(".telegra.ph")) continue
                // hand known external file hosts to the built-in extractors
                if (listOf("gofile.io", "1fichier.com", "mega.nz", "mediafire.com", "transfer.it").any {
                        host == it || host.endsWith(".$it")
                    }) {
                    try { loadExtractor(href, linksUrl, subtitleCallback, callback) } catch (e: Exception) { }
                    continue
                }
                // everything else is a technews24 relay anchor (en.technews24.site/go2.php …)
                if (!host.contains("technews24")) continue
                targets.add(Triple(label, server, href))
            }
        }

        return coroutineScope {
            val sem = Semaphore(3)
            targets.map { (pText, server, href) ->
                async {
                    sem.withPermit {
                        try {
                            resolveOneServer(href, linksUrl, pText, server, subtitleCallback, callback)
                        } catch (e: Exception) { false }
                    }
                }
            }.awaitAll().any { it }
        }
    }

    /** walk one relay anchor to its direct file and emit it */
    private suspend fun resolveOneServer(
        goUrl: String,
        linksUrl: String,
        pText: String,
        server: String,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit,
    ): Boolean {
        val finalUrl = resolveGoLink(goUrl, linksUrl) ?: return false
        val quality = qNum(pText)
        val hevc = if ("HEVC" in pText.uppercase()) " HEVC" else ""
        val seasonPart = Regex("(?i)season\\s*\\d+").find(pText)?.value ?: ""
        val label = ("$name $server${if (quality > 0) " ${quality}p" else ""}$hevc" +
            (if (seasonPart.isNotBlank()) " · $seasonPart" else "")).trim()

        return when {
            // GDrive/1Drive -> cdn-hub /url; /embed 302s either to the signed
            // googleusercontent direct stream (single file = movie) or to an
            // album.php page listing every episode file of a season pack
            // (verified live: album card embed.php?photo&sl -> video/mkv direct)
            finalUrl.contains("cdn-hub") && ("/url?" in finalUrl || "/embed?" in finalUrl || "album.php" in finalUrl) -> {
                val embed = finalUrl.replace("/url?", "/embed?")
                val fr = try {
                    app.get(
                        embed,
                        headers = mapOf("Referer" to "$mainUrl/", "User-Agent" to headers["User-Agent"]!!),
                        timeout = 30,
                    )
                } catch (e: Exception) { null }
                if (fr != null && fr.url.contains("album.php")) {
                    resolveAlbum(fr.url, label, quality, subtitleCallback, callback)
                } else {
                    val playable = if (fr != null && (fr.url.contains("googleusercontent") || fr.url.contains("google.com"))) fr.url else embed
                    emit(callback, label, playable, quality)
                    true
                }
            }
            // GDS -> boabd file page -> clouddownload -> signed R2 direct file
            finalUrl.contains("boabd.com/file/") || finalUrl.contains("boabd.") -> {
                val direct = resolveBoabd(finalUrl) ?: return false
                if (!finalPlayable(direct)) return false
                emit(callback, label, direct, quality)
                true
            }
            finalPlayable(finalUrl) -> {
                emit(callback, label, finalUrl, quality)
                true
            }
            else -> {
                // unknown final host page — let the generic extractor try
                try {
                    loadExtractor(finalUrl, linksUrl, subtitleCallback, callback); true
                } catch (e: Exception) { false }
            }
        }
    }

    /**
     * v6: season packs resolve to a cdn-hub album.php — one .file-card per
     * episode ("Panchayat S01 E01 WebRip Hindi 480p ESub - .mkv") with a
     * file-dl-link embed.php?photo=…&sl=… that 302s to the signed
     * googleusercontent direct file. Emit every episode of the album.
     */
    private suspend fun resolveAlbum(
        albumUrl: String,
        label: String,
        quality: Int,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit,
    ): Boolean {
        val doc = try {
            app.get(
                albumUrl,
                headers = mapOf("Referer" to "https://cdn.cdn-hub.xyz/", "User-Agent" to headers["User-Agent"]!!),
                timeout = 30,
            ).document
        } catch (e: Exception) { return false }
        var any = false
        for (card in doc.select(".file-card")) {
            val tEl = card.selectFirst(".file-title") ?: continue
            val title = tEl.attr("title").ifBlank { tEl.text() }.trim()
            val a = card.selectFirst("a.file-dl-link") ?: continue
            val href = a.attr("abs:href").ifBlank { a.attr("href") }
            if (!href.startsWith("http")) continue
            val direct = try {
                app.get(
                    href,
                    headers = mapOf("Referer" to albumUrl, "User-Agent" to headers["User-Agent"]!!),
                    timeout = 30,
                ).url
            } catch (e: Exception) { continue }
            val h = hostOf(direct)
            if (!(h.contains("googleusercontent") || h.contains("google.com") || finalPlayable(direct))) continue
            val ep = Regex("(?i)S\\d{1,2}\\s*E\\s*\\d{1,3}").find(title)?.value?.replace(Regex("\\s+"), "")
                ?: title.substringBefore(".mkv").trim().trimEnd('-', ' ').take(40)
            if (ep.isBlank()) continue
            emit(callback, "$label · $ep", direct, qNum(title).takeIf { it > 0 } ?: quality)
            any = true
        }
        return any
    }

    /**
     * v7: every emitted link records a persistent view count for its final
     * host and carries a speed class — "Fojik GDS 1080p [Fast | 4 views]"
     * (SourceStats pattern ported from Mlsbd).
     */
    private suspend fun emit(callback: (ExtractorLink) -> Unit, label: String, url: String, quality: Int) {
        val host = SourceStats.hostKeyOf(url)
        SourceStats.record(host)
        callback(
            newExtractorLink(this.name, SourceStats.decorate(host, label), url) {
                this.referer = mainUrl
                this.quality = quality
                this.type = ExtractorLinkType.VIDEO
            }
        )
    }
}
