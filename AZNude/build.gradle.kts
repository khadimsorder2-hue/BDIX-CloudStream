// use an integer for version numbers
version = 5

android {
    namespace = "com.redowan"
}

cloudstream {
    description = """
        AZNude (aznude.com) — nude celebrity scenes database.
        v5 ALBUM FIX ("album shows only one video — other videos + photos
        missing"): on the site an album is the MOVIE page — every scene video
        AND the lightbox photo gallery together (a celeb page: 6 videos + 25
        photos, verified live). Scene pages now resolve their own movie via
        the page's movie-info link and load() returns the FULL album as a
        series (all sibling scenes + all photos, clicked scene first);
        named scenes derive the movie page from their URL, hash scenes from
        the page itself. Celeb/movie pages emit videos AND photos — photos
        are full-res cdn2 images served as image streams. Home gained
        Recent Photos + Popular Photos rows (/browse/images/, real site
        pages). CF-immune v4 core kept: Cloud Run API fallback for home tag
        rows and search (player_json -> direct HLS + derived mp4s), packed
        cards, spaced compound-tag queries. Marked pure NSFW: enable NSFW in
        Settings > Providers > Preferred media type.
    """.trimIndent()
    authors = listOf("Redowan", "khadimsorder2-hue")

    status = 1

    tvTypes = listOf("NSFW")
    language = "en"

    iconUrl = "https://www.aznude.com/favicon.ico"
}
