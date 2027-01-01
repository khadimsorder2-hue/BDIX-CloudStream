// use an integer for version numbers
version = 2

android {
    namespace = "com.redowan"
}

cloudstream {
    description = """
        KoreanPornMovie (koreanpornmovie.com) — Korean adult movies & clips.
        v2 REBUILD (deeply re-analysed live 2027-01-01): the stream now comes
        from the page's VideoObject schema (itemprop=contentUrl, exact encoded
        mp4 — the old raw-title guess is only a URL-encoded fallback),
        duration from itemprop=duration, year from uploadDate, tags from the
        theme's a.label links, actors + recommendations + paginated search.
        Latest / Longest / Random home rows.
        Marked pure NSFW: hidden from normal movie/TV sections — enable NSFW
        in Settings > Providers > Preferred media type to see and use it.
    """.trimIndent().trimIndent()
    authors = listOf("Redowan", "khadimsorder2-hue")

    status = 1

    tvTypes = listOf("NSFW")
    language = "ko"

    iconUrl = "https://koreanpornmovie.com/wp-content/uploads/2020/01/cropped-koreanpornmovie-favicon-180x180.png"
}
