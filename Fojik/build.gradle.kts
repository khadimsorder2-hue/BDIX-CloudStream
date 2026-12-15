// use an integer for version numbers
version = 4

android {
    namespace = "com.redowan"
}

cloudstream {
    description = """
        Fojik (fojik.site) — Hindi dual audio movies & TV/web series 480p-4K
        (MLWBD/Dooplay style). v4: fixed "no link found" — every relay chain
        now resolves to direct streams (GDrive googleusercontent / GDS R2 /
        MEGA / gofile), quality labels per server row, main page ordered
        Latest -> Hindi -> Hindi Dubbed -> Dual Audio -> Bangla -> all
        categories, full cast with characters & photos, search, posters.
    """.trimIndent()
    authors = listOf("Redowan", "khadimsorder2-hue")
    status = 1
    tvTypes = listOf("Movie", "TvSeries")
    language = "hi"
    iconUrl = "https://fojik.site/wp-content/uploads/2026/favicon.ico"
}
