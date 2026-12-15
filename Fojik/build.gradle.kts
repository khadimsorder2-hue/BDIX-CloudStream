// use an integer for version numbers
version = 5

android {
    namespace = "com.redowan"
}

cloudstream {
    description = """
        Fojik (fojik.site) — Hindi dual audio movies & TV/web series 480p-4K
        (MLWBD/Dooplay style). v5: Latest first + ALL 48 site categories with
        series sections last, fixed search selectors, screenshot backdrop
        images, YouTube trailer via doo_player_ajax; every relay chain
        resolves to direct streams (GDrive googleusercontent / GDS R2 /
        MEGA / gofile) with quality labels per server row, full cast with
        characters & photos, search, posters.
    """.trimIndent()
    authors = listOf("Redowan", "khadimsorder2-hue")
    status = 1
    tvTypes = listOf("Movie", "TvSeries")
    language = "hi"
    iconUrl = "https://fojik.site/wp-content/uploads/2026/favicon.ico"
}
