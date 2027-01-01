// use an integer for version numbers
version = 4

android {
    namespace = "com.redowan"
}

cloudstream {
    description = """
        AZNude (aznude.com) — nude celebrity scenes database.
        v4 FIX (CF-immune rebuild — "still not working"): everything v3 fetched
        lived on www.aznude.com behind Cloudflare; on networks where CF
        challenges okhttp the whole provider died even with browser UA +
        CloudflareKiller. v4 moves playback off the CF zone: the site's own
        Cloud Run JSON API (NO Cloudflare) now feeds home-tag fallback, search
        and scene lists; every API video carries player_json with the direct
        HLS url and the mp4 renditions derivable from its poster
        (-lo/-hi/-hd.mp4, verified live), packed into the card URL so
        load/loadLinks need zero HTML fetches. HTML tag browse stays primary
        when Cloudflare lets it through; celeb/movie search cards carry the
        query (#AZNQ=) so their scene lists rebuild from the API when HTML is
        blocked. v3's shortClip filter removed (it hid 11 of 33 real scenes
        on the topless page — the site does NOT hide sub-20s clips).
        All 40 tag rows. Marked pure NSFW: enable NSFW in Settings >
        Providers > Preferred media type to see and use this provider.
    """.trimIndent()
    authors = listOf("Redowan", "khadimsorder2-hue")

    status = 1

    tvTypes = listOf("NSFW")
    language = "en"

    iconUrl = "https://www.aznude.com/favicon.ico"
}
