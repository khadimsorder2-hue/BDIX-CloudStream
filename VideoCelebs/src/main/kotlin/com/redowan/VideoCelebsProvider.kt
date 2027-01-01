package com.redowan

import org.jsoup.nodes.Element
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import com.lagradost.cloudstream3.LoadResponse.Companion.addActors
import com.lagradost.cloudstream3.LoadResponse.Companion.addTrailer
import java.net.URLEncoder

/**
 * VideoCelebs (https://videocelebs.net) — NSFW provider.
 *
 * Ported from Kraptor123/Cs-GizliKeyif (2027-01-02) and live-verified
 * against the current site before the port:
 *  - tag pages /tag/<tag>/page/N and search /search/<q>/page/N render
 *    div.item.big cards (10/page, no Cloudflare)
 *  - div.title > h2 > a is the card title, div.rating.positive the score
 *  - video pages: the old div.extra (year) block is GONE — the year now
 *    comes from the title ("... (2015)"); description comes from
 *    meta[itemprop=description] inside div.singl (the old
 *    div.singl > div:nth-child(4) no longer holds the text)
 *  - entry-utility still carries Actress/Movies/Tags sections
 *  - recommendations block div.pupular_video ul.wpp-list li intact
 *  - streams: KVS flashvars video_url + video_alt_url (360p/720p,
 *    NOT obfuscated here) -> get_file -> 302 -> cdnNN.videocelebs.net
 *    remote_control.php -> mp4; the acctoken is IP-bound and re-signed on
 *    every page load (verified with Range requests = 206 video/mp4)
 * KtPlayerExtractor handles the player (static flashvars first, WebView
 * fallback + license_code deobfuscation for sites that need it).
 *
 * Marked pure NSFW: hidden from normal movie/TV sections — enable NSFW in
 * Settings > Providers > Preferred media type to see and use this provider.
 */
class VideoCelebsProvider : MainAPI() {
    override var mainUrl = "https://videocelebs.net"
    override var name = "VideoCelebs"
    override val hasMainPage = true
    override var lang = "en"
    override val hasQuickSearch = false
    override val hasDownloadSupport = true
    override val supportedTypes = setOf(TvType.NSFW)

    companion object {
        /** fixUrlNull is not available on this pinned API — local helper */
        private fun fixUrl(u: String?): String? {
            if (u.isNullOrBlank()) return null
            if (u.startsWith("http")) return u
            return "https://videocelebs.net/" + u.removePrefix("/")
        }
    }

    override val mainPage = mainPageOf(
        "${mainUrl}/tag/nude" to "Nude",
        "${mainUrl}/tag/topless" to "Topless",
        "${mainUrl}/tag/sex" to "Sex",
        "${mainUrl}/tag/butt" to "Butt",
        "${mainUrl}/tag/sexy" to "Sexy",
        "${mainUrl}/tag/full-frontal" to "Full Frontal",
        "${mainUrl}/tag/underwear" to "Underwear",
        "${mainUrl}/tag/bush" to "Bush",
        "${mainUrl}/tag/cleavage" to "Cleavage",
        "${mainUrl}/tag/bikini" to "Bikini",
        "${mainUrl}/tag/side-boob" to "Side boob",
        "${mainUrl}/tag/lesbian" to "Lesbian",
        "${mainUrl}/tag/see-thru" to "See Thru",
        "${mainUrl}/tag/thong" to "Thong",
        "${mainUrl}/tag/explicit" to "Explicit",
        "${mainUrl}/tag/nipslip" to "Nipslip",
        "${mainUrl}/tag/striptease" to "Striptease",
        "${mainUrl}/tag/implied-nudity" to "Implied Nudity",
        "${mainUrl}/tag/nude-debut" to "Nude Debut",
    )

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val document = app.get("${request.data}/page/$page").document
        val home = document.select("div.item.big").mapNotNull { it.toMainPageResult() }

        return newHomePageResponse(
            list = HomePageList(
                name = request.name,
                list = home,
                isHorizontalImages = true
            ),
            hasNext = home.isNotEmpty()
        )
    }

    private fun Element.toMainPageResult(): SearchResponse? {
        val title = this.selectFirst("div.title")?.text() ?: return null
        val href = fixUrl(this.selectFirst("a")?.attr("href")) ?: return null
        val posterUrl = fixUrl(this.selectFirst("img")?.attr("src"))
        val rating = this.selectFirst("div.rating.positive")?.text()?.replace("%", "")?.trim()

        return newMovieSearchResponse(title, href, TvType.NSFW) {
            this.posterUrl = posterUrl
            this.score = Score.from100(rating)
        }
    }

    override suspend fun search(query: String, page: Int): SearchResponseList {
        // multi-word queries must be encoded — raw spaces break the URL
        // (verified live: "jessikah brown" fails, "jessikah+brown" -> 200)
        val q = URLEncoder.encode(query, "UTF-8")
        val document = app.get("${mainUrl}/search/${q}/page/$page").document
        val results = document.select("div.item.big").mapNotNull { it.toMainPageResult() }
        return newSearchResponseList(results, hasNext = results.isNotEmpty())
    }

    override suspend fun load(url: String): LoadResponse? {
        val document = app.get(url).document

        val title = document.selectFirst("h1")?.text()?.trim() ?: return null
        val poster = fixUrl(document.selectFirst("a.item img")?.attr("src"))
        val description = document.selectFirst("meta[itemprop=description]")?.attr("content")?.trim()
            ?: document.selectFirst("div.singl > div:nth-child(4)")?.text()?.trim()
        val year = document.selectFirst("div.extra span.C a")?.text()?.trim()?.toIntOrNull()
            ?: Regex("""\((\d{4})\)\s*$""").find(title)?.groupValues?.get(1)?.toIntOrNull()
        val tags = document.select("div.entry-utility strong:contains(Tags) ~ a").map { it.text() }
        val score =
            document.selectFirst("div.rating span.voters")?.text()?.trim()?.replace("%", "")?.substringBefore(" ")
                ?.trim()
        // span.runtime is gone on current pages; they carry <meta itemprop="duration" content="T15M49S">
        val duration = document.selectFirst("span.runtime")?.text()?.split(" ")?.first()?.trim()?.toIntOrNull()
            ?: document.selectFirst("meta[itemprop=duration]")?.attr("content")?.let { iso ->
                val h = Regex("""(\d+)H""").find(iso)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                val m = Regex("""(\d+)M""").find(iso)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                (h * 60 + m).takeIf { it > 0 }
            }
        val recommendations = document.select("div.pupular_video ul.wpp-list li").mapNotNull { it.toRecommendationResult() }
        val actors = document.select("div.entry-utility a[href*=/actress/], div.entry-utility a[href*=/celebrity/]").map { Actor(it.text()) }
        val trailer = Regex("""embed\/(.*)\?rel""").find(document.html())?.groupValues?.get(1)
            ?.let { "https://www.youtube.com/embed/$it" }

        return newMovieLoadResponse(title, url, TvType.NSFW, url) {
            this.posterUrl = poster
            this.plot = description
            this.year = year
            this.tags = tags
            this.score = Score.from100(score)
            this.duration = duration
            this.recommendations = recommendations
            addActors(actors)
            addTrailer(trailer)
        }
    }

    private fun Element.toRecommendationResult(): SearchResponse? {
        val title = this.selectFirst("a img")?.attr("alt") ?: return null
        val href = fixUrl(this.selectFirst("a")?.attr("href")) ?: return null
        val posterUrl = fixUrl(this.selectFirst("a img")?.attr("src"))

        return newMovieSearchResponse(title, href, TvType.NSFW) { this.posterUrl = posterUrl }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val pageHtml = app.get(data).text
        return KtPlayerExtractor.getLinks(name, mainUrl, data, pageHtml, callback = callback)
    }
}
