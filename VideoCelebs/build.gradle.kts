// use an integer for version numbers
version = 1

android {
    namespace = "com.redowan"
}

cloudstream {
    description = """
        VideoCelebs (videocelebs.net) — nude celebrity scenes database:
        full movies/clips database with actress pages, tags and ratings.
        Ported from Kraptor123/Cs-GizliKeyif (2027-01-02) and rebuilt for
        this repo: home = 19 tag rows (+ page pagination), search, video
        pages with poster/plot/year/tags/actors/recommendations/trailer.
        Streams resolve through the KVS player extractor (flashvars
        video_urlN + license_code deobfuscation, WebView fallback) —
        verified live: 360p/720p get_file -> CDN mp4 with IP-bound
        acctoken (fresh per page load, Range requests OK).
        Marked pure NSFW: hidden from normal movie/TV sections — enable
        NSFW in Settings > Providers > Preferred media type to see and
        use this provider.
    """.trimIndent()
    authors = listOf("Redowan", "khadimsorder2-hue")

    status = 1

    tvTypes = listOf("NSFW")
    language = "en"

    iconUrl = "https://videocelebs.net/favicon.ico"
}
