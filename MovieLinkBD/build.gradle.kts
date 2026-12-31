// use an integer for version numbers
version = 6

android {
    namespace = "com.redowan"
}

cloudstream {
    description = "MovieLinkBD — dual platform (movielinkbd.one mirrors + movielinkbd.is): v6 rebuilt for the site's Dec-2026 vx-theme redesign (old ml-item-card markup is gone — home rows were returning empty): new card parser, You-May-Also-Like recommendations, Tamil/Telugu/Malayalam/Kannada/MCU/Animation/Web-Series rows, vircloud-signed quality links, CNCVerse-grade extractors, per-source speed + view counters."
    authors = listOf("Redowan")

    /**
    * Status int as the following:
    * 0: Down
    * 1: Ok
    * 2: Slow
    * 3: Beta only
    * */
    status = 1

    // List of video source types. Users are able to filter for extensions in a given category.
    tvTypes = listOf(
        "Movie",
        "TvSeries",
        "AsianDrama",
        "AnimeMovie",
    )
    language = "bn"

    iconUrl = "https://movieslinkbd.com/favicon.ico"
}
