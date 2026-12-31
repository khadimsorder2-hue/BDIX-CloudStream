// use an integer for version numbers
version = 7

android {
    namespace = "com.redowan"
}

cloudstream {
    description = """
        Fojik (fojik.site) — Hindi dual audio movies & TV/web series 480p-4K
        (MLWBD/Dooplay style). v7 BEST-OF-REPO BUILD (live-verified 2026-12-31):
        paginated search, site IMDb score, Similar-titles recommendations row,
        dub/sub badges, [Complete] series status, per-server view counters +
        speed class on every stream (Fast | N views), new China category,
        cached catalog. Plus v5/v6: Latest first + all 49 categories with
        series last, screenshot backdrops, YouTube trailer, every relay chain
        resolved to direct streams (GDrive / GDS R2 / MEGA / gofile), season
        packs split into per-episode direct files, quality labels, full cast.
    """.trimIndent().trimIndent()
    authors = listOf("Redowan", "khadimsorder2-hue")
    status = 1
    tvTypes = listOf("Movie", "TvSeries")
    language = "hi"
    iconUrl = "https://fojik.site/wp-content/uploads/2026/favicon.ico"
}
