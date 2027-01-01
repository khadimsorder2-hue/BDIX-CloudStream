// use an integer for version numbers
version = 7

android {
    namespace = "com.redowan"
}

cloudstream {
    description = "MovieLinkBD — dual platform (movielinkbd.one mirrors + movielinkbd.is). v7 FIX: posters were gone because the redesigned site serves every image as .avif (undecodable on most Android builds) — the filenames are TMDb hashes, so all posters (cards, info, search) now map to their TMDb jpeg originals on image.tmdb.org (verified 6/6 live). Plus v6: vx-theme card parser, You-May-Also-Like recommendations, Tamil/Telugu/Malayalam/Kannada/MCU/Animation/Web-Series rows, vircloud-signed quality links, CNCVerse-grade extractors, per-source speed + view counters."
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
