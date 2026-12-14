package com.redowan

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.LoadResponse.Companion.addTrailer
import com.lagradost.cloudstream3.utils.*
import com.lagradost.nicehttp.NiceResponse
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
 * v3 — full rewrite (verified live 2026-12-14):
 *  - Main page: 18 sections incl. IMDb Top 250 / Oscar winners / 4K UHD.
 *  - Search: WordPress ?s= (result-item cards), poster + IMDb rating.
 *  - Detail: poster, year, TMDb rating, genres, synopsis, screenshots skipped,
 *    full cast (div#cast .person) with characters, director, trailer tab.
 *  - Series posts (Dooplay "movie" posts that carry season/episode titles)
 *    expose every download row as a quality-named episode entry.
 *  - Links: EVERY download-table row resolves through the relay chain into a
 *    links page; EVERY server anchor (GDrive / GDS / GDrive1 / 1Fi / MEGA /
 *    UTB / gofile …) is walked to its direct file. cdn-hub /url? -> /embed?
 *    yields a long-lived googleusercontent direct stream.
 *
 * Relay chain (all pages parsed generically — no hardcoded host except entry):
 *   1) POST {FU, FN}            -> search.technews24.site/blog.php
 *   2) auto-submit <form> hops  -> sharelink-*.shop/dld2.php, freethemesy.shop
 *   3) sss page: obfuscated api — supports BOTH the old template
 *      (var vurl = atob('..'), v: 'hex') and the NEW rotated string-array
 *      template (_0x3073() array + checksum rotation, decoded generically by
 *      brute-forcing the rotation until a member base64-decodes to /path).
 *   4) POST {s, v} (form or JSON) -> <origin><api> -> links-page URL
 *   5) links page: every anchor -> go2.php relays (FU5/FU7) -> direct file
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

    override val mainPage = mainPageOf(
        "movie" to "Latest Movies",
        "genre/imdb-top-250-movies" to "IMDb Top 250 Movies",
        "genre/oscar-winning-movies" to "Oscar Winners",
        "genre/4k-ultra-hd-2160p" to "4K Ultra HD",
        "genre/hollywood-english" to "Hollywood English",
        "genre/bollywood-hindi" to "Bollywood Hindi",
        "genre/hindi-dubbed" to "Hindi Dubbed",
        "genre/dual-audio" to "Dual Audio",
        "genre/tv-web-series" to "TV & Web Series",
        "genre/hevc-collection" to "HEVC Collection",
        "genre/korean" to "Korean",
        "genre/anime" to "Anime",
        "genre/action" to "Action",
        "genre/thriller" to "Thriller",
        "genre/comedy" to "Comedy",
        "genre/drama" to "Drama",
        "genre/horror" to "Horror",
        "genre/sci-fi" to "Sci-Fi",
        "genre/romance" to "Romance",
    )

    /** series-looking titles: "Signal [2016] : Season 1-2 …", "S01E04" etc. */
    private val seriesRe = Regex(
        """(?i)\bseason\s*\d|\bs\d{1,2}\s?[-:e]|\bepi(?:sode)?\s?\d|\bcomplete\b.*\bseason|web\s*series|\bkdrama\b|tv\s*/\s*web"""
    )

    private fun isSeries(href: String, title: String): Boolean =
        href.contains("/tvshows/") || seriesRe.containsMatchIn(title)

    private fun Element.absHref(): String =
        this.attr("abs:href").ifBlank { this.attr("href") }

    // ------------------------------------------------------------- main page

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val url = if (page <= 1) "$mainUrl/${request.data}/"
        else "$mainUrl/${request.data}/page/$page/"
        val doc = app.get(url, headers = headers, timeout = 30).document
        val items = parseListCards(doc)
        return newHomePageResponse(request.name, items, hasNext = items.size >= 10)
    }

    /** genre/movie listing cards: div.items > article.item.movies */
    private fun parseListCards(doc: Document): List<SearchResponse> {
        val out = mutableListOf<SearchResponse>()
        val seen = mutableSetOf<String>()
        for (art in doc.select("article.item")) {
            val a = art.selectFirst(".data h3 a[href], h3 a[href]") ?: art.selectFirst("a[href]")
            val href = a?.absHref().orEmpty()
            if (!href.contains("$mainUrl/") && !href.startsWith("https://fojik.site/")) continue
            if (!seen.add(href)) continue
            val img = art.selectFirst("img[src]")
            val title = art.selectFirst("h3")?.text()?.trim()
                ?: img?.attr("alt")?.trim().orEmpty()
            if (title.length < 3) continue
            val poster = img?.attr("src").orEmpty().ifBlank { img?.attr("data-src").orEmpty() }
            val rating = art.selectFirst(".rating")?.text()?.trim()
                ?.replace(Regex("[^0-9.]"), "")?.toFloatOrNull()?.let { Score.from10(it) }
            val year = art.selectFirst(".data span")?.text()?.trim()
                ?.let { Regex("\\b(19|20)\\d{2}\\b").find(it)?.value?.toIntOrNull() }
            val type = if (isSeries(href, title)) TvType.TvSeries else TvType.Movie
            val quality = art.selectFirst(".quality")?.text()?.trim()
            out.add(
                if (type == TvType.TvSeries) {
                    newTvSeriesSearchResponse(title, href, type) {
                        this.posterUrl = poster.ifBlank { null }
                        this.year = year
                        this.score = rating
                        addQuality(quality ?: "")
                    }
                } else {
                    newMovieSearchResponse(title, href, type) {
                        this.posterUrl = poster.ifBlank { null }
                        this.year = year
                        this.score = rating
                        addQuality(quality ?: "")
                    }
                }
            )
        }
        return out
    }

    // ---------------------------------------------------------------- search

    override suspend fun search(query: String): List<SearchResponse> {
        val doc = app.get("$mainUrl/?s=${query.trim()}", headers = headers, timeout = 30).document
        val out = mutableListOf<SearchResponse>()
        val seen = mutableSetOf<String>()
        // search result cards: article > .result-item
        for (art in doc.select("article")) {
            val a = art.selectFirst("a[href]") ?: continue
            val href = a.absHref()
            if (!href.startsWith("https://fojik.site/") || !seen.add(href)) continue
            val img = art.selectFirst("img")
            val title = img?.attr("alt")?.trim().orEmpty()
                .ifBlank { art.selectFirst(".title a")?.text()?.trim().orEmpty() }
                .ifBlank { a.attr("title").trim() }
            if (title.length < 3) continue
            val poster = img?.attr("src").orEmpty().ifBlank { img?.attr("data-src").orEmpty() }
            val year = art.selectFirst(".meta span")?.text()?.trim()
                ?.let { Regex("\\b(19|20)\\d{2}\\b").find(it)?.value?.toIntOrNull() }
            val type = if (isSeries(href, title)) TvType.TvSeries else TvType.Movie
            out.add(
                if (type == TvType.TvSeries) {
                    newTvSeriesSearchResponse(title, href, type) {
                        this.posterUrl = poster.ifBlank { null }
                        this.year = year
                    }
                } else {
                    newMovieSearchResponse(title, href, type) {
                        this.posterUrl = poster.ifBlank { null }
                        this.year = year
                    }
                }
            )
        }
        if (out.isEmpty()) return parseListCards(doc)
        return out
    }

    // ------------------------------------------------------------------ load

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class FuRow(val quality: String, val lang: String, val FU: String, val FN: String, val action: String)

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
                        // fall back: quality from the FN title itself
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
        val doc = app.get(url, headers = headers, timeout = 30).document
        val fullTitle = doc.selectFirst("h1")?.text()?.trim()
            ?: doc.selectFirst("meta[property=og:title]")?.attr("content").orEmpty()
        // clean title: cut release junk after the year/quality block
        val title = fullTitle.substringBefore(" WEB-DL").substringBefore(" BluRay")
            .substringBefore(" HDRip").substringBefore(" WEBRip")
            .substringBefore(" | ").trim().ifBlank { fullTitle }
        val year = Regex("\\[?(19|20)\\d{2}\\]?").find(fullTitle)?.value?.trim('[', ']')?.toIntOrNull()
        val poster = doc.selectFirst("div.poster img[src], .poster img[src]")?.attr("src")
            ?: doc.selectFirst("meta[property=og:image]")?.attr("content")
        val rating = doc.selectFirst(".custom_fields .valor strong")?.text()
            ?.trim()?.toFloatOrNull()?.let { Score.from10(it) }
        val tags = doc.select(".sgeneros a[rel=tag]").map { it.text().trim() }.filter { it.isNotBlank() }
        val plot = doc.select("div[itemprop=description] p")
            .map { it.text().trim() }
            .firstOrNull { it.length > 40 && !it.contains("Screenshot") }
            ?: doc.selectFirst("meta[name=description]")?.attr("content")

        // cast with characters + headshots (div#cast .person)
        val actors = doc.select("#cast .person[itemprop=actor]").mapNotNull { p ->
            val name = p.selectFirst("meta[itemprop=name]")?.attr("content")?.trim().orEmpty()
            if (name.isBlank()) null
            else ActorData(
                actor = Actor(name, p.selectFirst("img[src]")?.attr("src")),
                roleString = p.selectFirst(".caracter")?.text()?.trim()?.takeIf { it.isNotBlank() },
            )
        }
        // directors join the actor list at the top, role-labeled
        val directors = doc.select("#cast .person[itemprop=director]").mapNotNull { p ->
            val name = p.selectFirst("meta[itemprop=name]")?.attr("content")?.trim().orEmpty()
            if (name.isBlank()) null
            else ActorData(Actor(name, p.selectFirst("img[src]")?.attr("src")), roleString = "Director")
        }

        // trailer tab (dooplay #m-trailer iframe)
        val trailer = doc.selectFirst("#m-trailer iframe[src]")?.attr("src")
            ?.let { if (it.startsWith("//")) "https:$it" else it }

        val rows = parseFuRows(doc)
        val isSeries = isSeries(url, fullTitle) || tags.any { it.equals("TV/WEB Series", true) }

        return if (isSeries) {
            // each download row becomes one playable "episode" named by quality
            val episodes = if (rows.isNotEmpty()) {
                rows.mapIndexed { idx, r ->
                    newEpisode(
                        data = if (rows.size > 1) "${r.FU}@@${r.action}@@${r.FN}@@${url}"
                        else "${r.FU}@@${r.action}@@${r.FN}@@${url}"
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
                this.year = year
                this.score = rating
                this.tags = tags
                this.plot = plot
                this.actors = directors + actors
                if (!trailer.isNullOrBlank()) addTrailer(trailer)
            }
        } else {
            val data = rows.joinToString(" ; ") { "${it.FU}@@${it.action}@@${it.FN}@@$url" }
                .ifBlank { url }
            newMovieLoadResponse(title, url, TvType.Movie, data) {
                this.posterUrl = poster
                this.year = year
                this.score = rating
                this.tags = tags
                this.plot = plot
                this.actors = directors + actors
                if (!trailer.isNullOrBlank()) addTrailer(trailer)
            }
        }
    }

    // ------------------------------------------------------- relay machinery

    private fun qNum(s: String): Int =
        Regex("(\\d{3,4})p").find(s)?.groupValues?.get(1)?.toIntOrNull() ?: 0

    private data class Form(val action: String, val fields: Map<String, String>)

    /** first auto-submit <form> with hidden inputs (FU2/FU5/FU7 relays) */
    private fun firstForm(html: String): Form? {
        val doc = Jsoup.parse(html)
        val f = doc.select("form").firstOrNull { form ->
            form.select("input[name=FU2], input[name=FU], input[name=FU5], input[name=FU7]").isNotEmpty() ||
                form.select("input[type=hidden][name]").isNotEmpty()
        } ?: return null
        val fields = f.select("input[name]").associate { it.attr("name") to it.attr("value") }
        val action = f.attr("abs:action").ifBlank { f.attr("action") }
        if (action.isBlank()) return null
        return Form(fixAction(action, f.baseUri()), fields)
    }

    /** resolve relative / action against the current page origin */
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
            timeout = 25000L,
        )
    }

    private fun b64d(s: String): String = try {
        String(Base64.getMimeDecoder().decode(s + "=".repeat((-s.length % 4 + 4) % 4)))
    } catch (e: Exception) { "" }

    /**
     * Extract {sss, v, apiPath} from an obfuscated "Secure Link Verification"
     * page. Supports:
     *  a) old template:  var vurl = atob('..')  +  v: 'hex'
     *  b) new template:  rotated _0x string array — find the array, brute-force
     *     the rotation, then locate the member that base64-decodes to "/path"
     *     plus the 12-14 hex member used as the v token.
     */
    private fun extractSssTokens(html: String): Triple<String, String, String>? {
        val sss = Regex("var\\s+sss\\s*=\\s*'([^']+)'").find(html)?.groupValues?.get(1)
            ?: return null

        // (a) old literal template
        Regex("var\\s+vurl\\s*=\\s*atob\\('([^']+)'\\)").find(html)?.let { m ->
            val path = b64d(m.groupValues[1])
            if (path.startsWith("/")) {
                val v = Regex("v:\\s*'([^']+)'").find(html)?.groupValues?.get(1).orEmpty()
                return Triple(sss, v, path)
            }
        }

        // (b) rotated string array: function _0xNN(){var _0xNN=[ 'a','b',... ];}
        val arrM = Regex("function\\s+_0x[0-9a-f]+\\(\\)\\{var\\s+_0x[0-9a-f]+\\s*=\\s*\\[(.*?)]\\s*;")
            .find(html) ?: return null
        val arr = Regex("'([^']*)'").findAll(arrM.groupValues[1]).map { it.value }.toList()
        if (arr.isEmpty()) return null

        // candidates: base64 members that decode to /paths; v: hex members
        for (shift in arr.indices) {
            val rot = arr.drop(shift) + arr.take(shift)
            val path = rot.firstNotNullOfOrNull { item ->
                if (item.length >= 8 && item.length <= 40 && Regex("^[A-Za-z0-9+/]+={0,2}$").matches(item)) {
                    val p = b64d(item)
                    if (p.startsWith("/") && p.length > 2) p else null
                } else null
            } ?: continue
            val v = rot.firstOrNull { Regex("^[0-9a-f]{12,14}$").matches(it) } ?: ""
            return Triple(sss, v, path)
        }
        return null
    }

    /**
     * Walk relay hops from a page until the sss page is reached, then call the
     * obfuscated api and return the links-page URL.
     */
    private suspend fun walkToLinksPage(body: String, startUrl: String, referer: String): String? {
        var current = body
        var currentReferer = referer
        var form = firstForm(current)
        var guard = 0
        while (guard++ < 8) {
            extractSssTokens(current)?.let { (sss, v, api) ->
                val origin = try {
                    val u = URI(currentReferer)
                    "${u.scheme}://${u.host}"
                } catch (e: Exception) { return null }
                // most templates want form-encoded {s, v}
                val dest = try {
                    app.post(
                        "$origin$api",
                        data = mapOf("s" to sss, "v" to v),
                        headers = mapOf(
                            "Referer" to currentReferer,
                            "X-Requested-With" to "XMLHttpRequest",
                            "User-Agent" to headers["User-Agent"]!!,
                        ),
                        timeout = 25000L,
                    ).text.trim()
                } catch (e: Exception) { "" }
                val fallback = if (dest.startsWith("http")) dest else try {
                    app.post(
                        "$origin$api",
                        json = mapOf("s" to sss, "v" to v),
                        headers = mapOf(
                            "Referer" to currentReferer,
                            "Content-Type" to "application/json",
                            "X-Requested-With" to "XMLHttpRequest",
                            "User-Agent" to headers["User-Agent"]!!,
                        ),
                        timeout = 25000L,
                    ).text.trim()
                } catch (e: Exception) { "" }
                return fallback.takeIf { it.startsWith("http") }
            }
            if (form == null) return null
            val resp = try {
                postForm(form!!.action, form!!.fields, currentReferer)
            } catch (e: Exception) { return null }
            current = resp.text
            currentReferer = resp.url
            form = firstForm(current)
        }
        return null
    }

    /** resolve one download-table row into its links-page URL */
    private suspend fun resolveRow(fu: String, action: String, fn: String, pageUrl: String): String? {
        return try {
            val resp = postForm(
                action.ifEmpty { BLOG_ACTION },
                mapOf("FU" to fu, "FN" to fn),
                pageUrl,
            )
            walkToLinksPage(resp.text, resp.url, action.ifEmpty { BLOG_ACTION })
        } catch (e: Exception) { null }
    }

    /**
     * links page: <li><a href=go2.php>ServerName</a></li> per quality.
     * Returns every server anchor: (label, goUrl).
     */
    private suspend fun parseLinksPage(linksUrl: String): List<Pair<String, String>> {
        return try {
            val doc = app.get(
                linksUrl,
                headers = mapOf("Referer" to mainUrl, "User-Agent" to headers["User-Agent"]!!),
                timeout = 25000L,
            ).document
            doc.select("a[href]").mapNotNull { a ->
                val href = a.attr("abs:href").ifBlank { a.attr("href") }
                if (!href.startsWith("http")) return@mapNotNull null
                val label = a.text().trim()
                    .ifBlank { a.attr("title").trim() }
                    .ifBlank { "Link" }
                // skip nav anchors with no href value
                if (href.endsWith("#")) return@mapNotNull null
                label to href.replace("&amp;", "&")
            }.distinctBy { it.second }
        } catch (e: Exception) { emptyList() }
    }

    /** go2 chain -> direct file URL (cdn-hub /url?photo=, boabd /file/…) */
    private suspend fun resolveGoLink(goUrl: String, referer: String): String? {
        return try {
            val first = app.get(
                goUrl,
                headers = mapOf("Referer" to referer, "User-Agent" to headers["User-Agent"]!!),
                timeout = 25000L,
            )
            walkToLinksPage(first.text, first.url, goUrl)
        } catch (e: Exception) { null }
    }

    // -------------------------------------------------------------- loadLinks

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit,
    ): Boolean {
        // data rows: FU@@action@@FN@@pageUrl  ( ; separated) — or a bare page url
        val rows = data.split(" ; ").mapNotNull { raw ->
            val p = raw.split("@@")
            when {
                p.size >= 4 -> p[0] to Triple(p[1], p.drop(2).dropLast(1).joinToString("@@"), p.last())
                else -> null
            }
        }

        if (rows.isEmpty()) {
            // bare url: reload page, parse rows, recurse once
            val doc = app.get(data, headers = headers, timeout = 30).document
            val parsed = parseFuRows(doc)
            if (parsed.isEmpty()) return false
            return loadLinks(
                parsed.joinToString(" ; ") { "${it.FU}@@${it.action}@@${it.FN}@@$data" },
                isCasting, subtitleCallback, callback,
            )
        }

        for ((fu, triple) in rows) {
            val (action, fn, pageUrl) = triple
            val linksUrl = resolveRow(fu, action, fn, pageUrl) ?: continue

            for ((label, href) in parseLinksPage(linksUrl)) {
                val quality = qNum(href + " " + label)

                // direct external hosts — hand to built-in extractors
                if (listOf("gofile.io", "1fichier.com", "mega.nz", "mediafire").any { hostOf(href) == it || hostOf(href).endsWith(".$it") }) {
                    try {
                        loadExtractor(href, linksUrl, subtitleCallback, callback)
                    } catch (e: Exception) { }
                    continue
                }

                // relay hosts (technews24 go2/go.php) — walk to the direct file
                if (hostOf(href).contains("technews24")) {
                    val finalUrl = resolveGoLink(href, linksUrl)
                    if (finalUrl == null) continue
                    val playable = if (hostOf(finalUrl).contains("cdn-hub") && "/url?" in finalUrl) {
                        // follow the one-shot 302 NOW: /embed? -> googleusercontent
                        // long-lived signed direct file (verified live 2026-12)
                        val embed = finalUrl.replace("/url?", "/embed?")
                        try {
                            val fr = app.get(
                                embed,
                                headers = mapOf("Referer" to "https://fojik.site/", "User-Agent" to headers["User-Agent"]!!),
                                timeout = 25000L,
                            )
                            if (fr.url.contains("googleusercontent") || fr.url.contains("google")) fr.url else embed
                        } catch (e: Exception) { embed }
                    } else finalUrl
                    callback(
                        newExtractorLink(
                            this.name,
                            "${this.name} $label ${if (quality > 0) "${quality}p" else ""}".trim(),
                            playable,
                        ) {
                            this.referer = mainUrl
                            this.quality = quality
                            this.type = ExtractorLinkType.VIDEO
                        }
                    )
                    continue
                }

                // any other direct-looking host page (boabd /file/..) — expose for download
                if (finalPlayable(href)) {
                    callback(
                        newExtractorLink(
                            this.name,
                            "${this.name} $label ${if (quality > 0) "${quality}p" else ""}".trim(),
                            href,
                        ) {
                            this.referer = linksUrl
                            this.quality = quality
                            this.type = ExtractorLinkType.VIDEO
                        }
                    )
                } else {
                    // unknown host page — try the generic extractor registry
                    try { loadExtractor(href, linksUrl, subtitleCallback, callback) } catch (e: Exception) { }
                }
            }
        }
        return true
    }

    private fun hostOf(u: String): String = try {
        URI(u).host.orEmpty()
    } catch (e: Exception) { "" }

    /** quick check: does the URL look like a direct playable file? */
    private fun finalPlayable(u: String): Boolean {
        val h = hostOf(u)
        if (h.isBlank()) return false
        return Regex("""\.(mp4|mkv|avi|webm|mov|m4v)(\?|$)""").containsMatchIn(u.lowercase()) ||
            (h.contains("cdn-hub") && "/url?" in u)
    }
}
