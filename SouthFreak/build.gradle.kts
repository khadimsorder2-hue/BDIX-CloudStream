// use an integer for version numbers
version = 4

android {
    namespace = "com.redowan"
}

cloudstream {
    description = """        SouthFreak — Hindi dubbed, dual audio, Bengali, South Indian &
        Hollywood movies + WEB/TV series. All 44 site categories (languages, genres,
        IMDb 250, natok/telefilm, reality shows), REST search, post metadata
        (IMDb/genres/storyline) and download buttons resolved through TechZed link
        protector into direct GDFlix R2 CDN + MultiCloud streams.
        v4 FIX: southfreak.homes sits behind Cloudflare's modern challenge platform
        (not solvable without JS - every in-app request was failing). The same site
        runs on southfreak.app with no Cloudflare - multi-base auto-resolve now
        prefers .app (REST API, post pages, techzed links and TMDb jpg posters all
        verified live 2027-01-01), .homes stays as fallback. Plus v3: recommendations,
        IMDb score chip, title year, backdrop.
    """.trimIndent()
    authors = listOf("Redowan", "khadimsorder2-hue")

    /**
    * Status int as the following:
    * 0: Down
    * 1: Ok
    * 2: Slow
    * 3: Beta only
    * */
    status = 1

    tvTypes = listOf(
        "Movie",
        "TvSeries",
        "Others",
    )
    language = "hi"

    iconUrl = "https://southfreak.app/wp-content/uploads/2019/01/southfreak.png"
}
