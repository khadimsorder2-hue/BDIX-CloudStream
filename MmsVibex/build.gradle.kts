// use an integer for version numbers
version = 8

android {
    namespace = "com.redowan"
}

cloudstream {
    description = """
        MmsVibeX - desi viral mms leaks site. Ad-free direct streams.
        v8: HD quality chips on cards + release year on search results. v7 FULL WIRING (live-verified 2026-12-31): instant quick search via the
        site's own search-suggest API, new AI category, views/likes shown on the
        info page, per-link quality parsing, CDN moved to cdn.mmsvibex.live
        (both hosts accepted in every fallback), per-source speed class +
        persistent view counters on every stream ([Fast | N views]).
        Reference stills, photo galleries and album videos are big tap-able cards
        under the info. Every photo opens a detail page with the full-size image;
        use its open-in-browser icon to view the photo in true fullscreen.
        All categories, albums (playlists), paginated search and home sorting
        (latest / popular / most viewed / longest / random).
        Marked pure NSFW: hidden from normal movie/TV sections - enable NSFW in
        Settings > Providers > Preferred media type to see and use this provider.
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
        "NSFW"
    )
    language = "bn"

    iconUrl = "https://cdn.mmsvibex.live/mmsvibex_logo.png"
}
