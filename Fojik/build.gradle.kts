// use an integer for version numbers
version = 6

android {
    namespace = "com.redowan"
}

cloudstream {
    description = """
        Fojik (fojik.site) — Hindi dual audio movies & TV/web series 480p-4K
        (MLWBD/Dooplay style). v6: SERIES/SEASON DECODE FIXED — full links-page
        scan (per-season go2.php lines the old <p>-scan missed), dead
        technews24.me relay skipped, cdn-hub album.php decoded into per-episode
        direct googleusercontent streams. Plus v5: Latest first + all 48 site
        categories with series last, screenshot backdrops, YouTube trailer,
        every relay chain to direct streams (GDrive / GDS R2 / MEGA / gofile),
        quality labels per server row, full cast, search, posters.
    """.trimIndent().trimIndent()
    authors = listOf("Redowan", "khadimsorder2-hue")
    status = 1
    tvTypes = listOf("Movie", "TvSeries")
    language = "hi"
    iconUrl = "https://fojik.site/wp-content/uploads/2026/favicon.ico"
}
