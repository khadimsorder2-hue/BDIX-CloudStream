// use an integer for version numbers
version = 8

android {
    namespace = "com.redowan"
}

cloudstream {
    description = "FullyMaza/BlackWhiz (blackwhiz.com) — Hindi dubbed 300MB/720p/1080p movies & web series. v8: site moved (fullymaza.qpon and fullmaza.net are dead, fullmaza.net 301s to blackwhiz.com) — multi-base auto-resolve with cached probe, verified via redirect 2026-12-31"
    authors = listOf("Redowan")

    /**
    * Status int as the following:
    * 0: Down
    * 1: Ok
    * 2: Slow
    * 3: Beta only
    * */
    status = 1 // will be 3 if unspecified

    tvTypes = listOf(
        "Movie",
        "TvSeries",
        "AnimeMovie",
        "Cartoon"
    )
    language = "en"

    iconUrl = "https://blackwhiz.com/favicon.ico"
}
