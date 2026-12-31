// use an integer for version numbers
version = 6

android {
    namespace = "com.redowan"
}

cloudstream {
    description = """
        Krx18 (krx18.com) - erotic movies 18+ site. v6 FULL-FLOW BUILD
        (live-verified 2026-12-31): real server names on every link
        (Server 1 / playkrx18.site etc), true quality labels - the 9stream
        getplay URL carries the file's native /hls/<q>/ (720p / 1080p, one
        signed rendition per file), full cast with roles + headshots,
        Similar-titles recommendations, year from post date.
        Server 1 (9stream HLS) fully supported end-to-end (AES-GCM chain
        re-verified). Server 2/3 (mov18plus.cloud = abyss v5) is
        service-worker + iframe locked and cannot play in CloudStream.
        Marked pure NSFW: hidden from normal movie/TV sections - enable NSFW
        in Settings > Providers > Preferred media type to see and use it.
    """.trimIndent().trimIndent()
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

    iconUrl = "https://krx18.com/wp-content/uploads/2022/10/cropped-krx18A-192x192.png"
}
