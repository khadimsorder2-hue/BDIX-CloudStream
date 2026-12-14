// use an integer for version numbers
version = 3

android {
    namespace = "com.redowan"
}

cloudstream {
    description = """
        Fojik (fojik.site) — Hindi dual audio movies & TV/web series 480p-4K
        (MLWBD/Dooplay style). v3: all quality rows resolve to direct streams
        (GDrive googleusercontent / GDS / MEGA / gofile), full cast with
        characters & photos, TMDb rating, genres, trailer, IMDb Top 250 and
        18 main-page sections, posters + year on every card.
    """.trimIndent()
    authors = listOf("Redowan", "khadimsorder2-hue")
    status = 1
    tvTypes = listOf("Movie", "TvSeries")
    language = "hi"
    iconUrl = "https://fojik.site/wp-content/uploads/2026/favicon.ico"
}
