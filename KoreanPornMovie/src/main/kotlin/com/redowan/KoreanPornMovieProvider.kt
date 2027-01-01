package com.redowan

import com.lagradost.cloudstream3.Actor
import com.lagradost.cloudstream3.ActorData
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.mainPageOf
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newSearchResponseList
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.loadExtractor
import com.lagradost.cloudstream3.utils.newExtractorLink
import org.jsoup.nodes.Element
import java.net.URLEncoder

/**
 * KoreanPornMovie (https://koreanpornmovie.com) — NSFW provider.
 *
 * v2 upgrade (deeply re-analysed live 2027-01-01, ported from
 * Kraptor123/Cs-GizliKeyif and rebuilt for this repo):
 *  - The old port built the stream as "https://koreanporn.stream/<title>.mp4"
 *    with a RAW un-encoded title. The live pages now carry the full
 *    VideoObject schema instead: itemprop=contentUrl (the real encoded mp4
 *    URL), itemprop=duration (ISO-8601, e.g. P0DT1H4M10S) and
 *    itemprop=uploadDate (release year). Everything is wired from there, the
 *    guessed-URL construction stays only as a fallback (properly URL-encoded).
 *  - Duration now shown on the info page (minutes).
 *  - Tags/genres parsed from the theme's a.label links (verified: the old
 *    a[rel=category]/a[rel=tag] selectors no longer exist).
 *  - Plot from og:description (the old div.desc block no longer exists).
 *  - Actors (video-actors), recommendations (under-video-block) and
 *    paginated search kept; stream verified HTTP 200 video/mp4 live.
 *
 * Marked pure NSFW: hidden from normal movie/TV sections — enable NSFW in
 * Settings > Providers > Preferred media type to see and use this provider.
 */
class KoreanPornMovieProvider : MainAPI() {
    override var mainUrl = "https://koreanpornmovie.com"
    override var name = "KoreanPornMovie"
    override val hasMainPage = true
    override var lang = "ko"
    override val hasQuickSearch = false
    override val hasDownloadSupport = true
    override val supportedTypes = setOf(TvType.NSFW)

    companion object {
        private const val STREAM_HOST = "https://koreanporn.stream"
    }

    override val mainPage = mainPageOf(
        "latest" to "Latest",
        "longest" to "Longest",
        "random" to "Random",
    )


    /** local helper — fixUrlNull is not available on this pinned API */
    private fun fixUrl(u: String?): String? {
        if (u.isNullOrBlank()) return null
        if (u.startsWith("http")) return u
        return mainUrl + (if (u.startsWith("/")) u else "/$u")
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val pagePath = if (page <= 1) "" else "/page/$page/"
        val url = "$mainUrl$pagePath?filter=${request.data}"
        val doc = app.get(url).document
        val home = doc.select("div.videos-list article").mapNotNull { it.toSearchResponse() }
        return newHomePageResponse(request.name, home, home.isNotEmpty())
    }

    private fun Element.toSearchResponse(): SearchResponse? {
        val title = this.selectFirst("header.entry-header span")?.text()?.trim() ?: return null
        val href = fixUrl(this.selectFirst("a")?.attr("href")) ?: return null
        val poster = this.attr("data-main-thumb").takeIf { it.isNotEmpty() }?.let { fixUrl(it) }
            ?: this.selectFirst("img")?.attr("src")?.let { fixUrl(it) }
        return newMovieSearchResponse(title, href, TvType.NSFW) {
            this.posterUrl = poster
        }
    }

    override suspend fun search(query: String, page: Int): SearchResponseList {
        if (query.isBlank()) return newSearchResponseList(emptyList(), false)
        val url = if (page <= 1) "$mainUrl/?s=${URLEncoder.encode(query, "UTF-8")}"
        else "$mainUrl/page/$page/?s=${URLEncoder.encode(query, "UTF-8")}"
        val items = app.get(url).document.select("div article").mapNotNull { it.toSearchResponse() }
        return newSearchResponseList(items, items.isNotEmpty())
    }

    /** "P0DT1H4M10S" -> minutes (64) */
    private fun isoDurationMinutes(v: String?): Int? {
        val m = Regex("P(?:0?(\\d+)D)?T(?:0?(\\d+)H)?(?:0?(\\d+)M)?").find(v ?: "") ?: return null
        val d = m.groupValues[1].toIntOrNull() ?: 0
        val h = m.groupValues[2].toIntOrNull() ?: 0
        val mi = m.groupValues[3].toIntOrNull() ?: 0
        val total = d * 1440 + h * 60 + mi
        return total.takeIf { it > 0 }
    }

    override suspend fun load(url: String): LoadResponse {
        val doc = app.get(url).document

        val title = doc.selectFirst("header.entry-header h1, header.entry-header span")?.text()?.trim()
            ?: doc.selectFirst("meta[property=og:title]")?.attr("content")?.trim()
            ?: "KoreanPornMovie"

        val poster = doc.selectFirst("meta[property=og:image]")?.attr("content")
            ?: doc.select("div.videos-list article, article").firstOrNull()?.attr("data-main-thumb")
                ?.takeIf { it.isNotBlank() }

        // v2: full VideoObject schema lives in the page head
        val contentUrl = doc.selectFirst("[itemprop=contentUrl]")?.attr("content")?.trim()
            ?.takeIf { it.startsWith("http") }
        val duration = isoDurationMinutes(doc.selectFirst("[itemprop=duration]")?.attr("content"))
        val year = doc.selectFirst("[itemprop=uploadDate]")?.attr("content")
            ?.let { Regex("\\d{4}").find(it)?.value?.toIntOrNull() }
            ?: doc.selectFirst("div#video-date")?.text()
                ?.let { Regex("\\d{4}").find(it)?.value?.toIntOrNull() }

        val plot = doc.selectFirst("meta[property=og:description]")?.attr("content")?.trim()
            ?.ifBlank { null }
            ?: doc.select("div.video-description p, div.desc p").joinToString(" ") { it.text().trim() }
                .replace(Regex("\\s+"), " ")
                .split(Regex("\\bsynopsis\\b\\s*:?", RegexOption.IGNORE_CASE), limit = 2)
                .getOrNull(1)?.trim()?.ifBlank { null }

        val actors = doc.select("div#video-actors a").mapNotNull { a ->
            val n = a.text().trim()
            if (n.isBlank()) null else ActorData(Actor(n))
        }

        // v2: the theme uses a.label links for genres + tags now
        val tags = doc.select("a.label").map { it.text().trim() }
            .filter { it.isNotBlank() }.distinct().take(12).ifEmpty { null }

        val recommendations = doc.select("div.under-video-block div article")
            .mapNotNull { it.toSearchResponse() }.take(12)

        // data: contentUrl##pageUrl (contentUrl may be blank -> fallback builds it)
        val data = "${contentUrl.orEmpty()}##$url"

        return newMovieLoadResponse(title, url, TvType.NSFW, data) {
            this.posterUrl = poster
            this.plot = plot
            this.year = year
            this.duration = duration
            this.tags = tags
            this.actors = actors
            if (recommendations.isNotEmpty()) this.recommendations = recommendations
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val parts = data.split("##")
        val contentUrl = parts.getOrNull(0)?.trim().orEmpty()
        val pageUrl = parts.getOrNull(1)?.trim().orEmpty().ifBlank { data }

        var found = false

        // 1) v2: direct mp4 from the page's VideoObject contentUrl
        //    (verified live: HTTP 200 video/mp4 on koreanporn.stream)
        if (contentUrl.startsWith("http")) {
            callback(
                newExtractorLink(
                    source = this.name,
                    name = this.name,
                    url = contentUrl,
                    type = ExtractorLinkType.VIDEO
                ) {
                    this.referer = pageUrl
                    this.quality = Qualities.Unknown.value
                }
            )
            found = true
        } else if (pageUrl.startsWith("http")) {
            // fallback: re-scan the page for any koreanporn.stream mp4
            try {
                val doc = app.get(pageUrl).document
                Regex("https://koreanporn\\.stream/[^\"'<\\s]+\\.mp4")
                    .find(doc.html())?.value?.let { mp4 ->
                        callback(
                            newExtractorLink(
                                source = this.name,
                                name = this.name,
                                url = mp4,
                                type = ExtractorLinkType.VIDEO
                            ) {
                                this.referer = pageUrl
                                this.quality = Qualities.Unknown.value
                            }
                        )
                        found = true
                    }
            } catch (e: Exception) {
            }
        }

        // 2) fallback (old behaviour, properly URL-encoded now): construct from title
        if (!found && pageUrl.startsWith("http")) {
            try {
                val doc = app.get(pageUrl).document
                val title = doc.selectFirst("header.entry-header h1, header.entry-header span")?.text()?.trim()
                if (!title.isNullOrBlank()) {
                    val guessed = "$STREAM_HOST/${URLEncoder.encode(title, "UTF-8")}.mp4"
                    callback(
                        newExtractorLink(
                            source = this.name,
                            name = "$name (fallback)",
                            url = guessed,
                            type = ExtractorLinkType.VIDEO
                        ) {
                            this.referer = pageUrl
                            this.quality = Qualities.Unknown.value
                        }
                    )
                    found = true
                }
            } catch (e: Exception) {
            }
        }

        // 3) any embedded players the app already knows
        if (pageUrl.startsWith("http")) {
            try {
                val doc = app.get(pageUrl).document
                doc.select("iframe").mapNotNull { it.attr("abs:src") }.forEach { iframe ->
                    try {
                        if (loadExtractor(iframe, pageUrl, subtitleCallback, callback)) found = true
                    } catch (e: Exception) {
                    }
                }
            } catch (e: Exception) {
            }
        }

        return found
    }
}
