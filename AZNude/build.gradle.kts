// use an integer for version numbers
version = 3

android {
    namespace = "com.redowan"
}

cloudstream {
    description = """
        AZNude (aznude.com) — nude celebrity scenes database.
        v3 FIX ("nothing loads"): the site runs Cloudflare bot-fight —
        requests without a browser User-Agent get a 403 challenge. Every
        site request now carries browser headers + a CloudflareKiller
        interceptor (Krx18 pattern).
        v2 rebuild (deeply re-analysed live 2027-01-01): tag browsing fixed —
        pagination moved to /browse/tags/vids/<tag>/<N>.html (the old
        page.html URLs 404); scenes moved to /azncdn/ and /mrskin/ pages
        which resolve through the jwplayer scan into HLS + LQ/HQ/HD mp4
        renditions (verified live on both hosts); celeb/movie view pages
        load their scenes as episodes; search via the site's tokened REST
        API (celebs + movies + videos + stories, verified live).
        All 40 tag rows.
        Marked pure NSFW: hidden from normal movie/TV sections — enable NSFW
        in Settings > Providers > Preferred media type to see and use it.
    """.trimIndent().trimIndent()
    authors = listOf("Redowan", "khadimsorder2-hue")

    status = 1

    tvTypes = listOf("NSFW")
    language = "en"

    iconUrl = "https://www.aznude.com/favicon.ico"
}
