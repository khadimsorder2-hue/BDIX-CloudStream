
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
rootProject.name = "CloudstreamPlugins"

// This file sets what projects are included. All new projects should get automatically included unless specified in "disabled" variable.
// Dead sites (DNS NXDOMAIN, verified 2026-12-31 via Google DNS + live probes):
//  - TheMoviesFlix: themoviesflix.email dead; official successor themoviesflix.video
//    is a TMDb "Demo movie entry" layout-preview site with no playable streams
//  - EmwBD: emwbd1.fun dead; imwbd.online is an empty Blogger shell
//  - FootReplays: footreplays.com dead, no successor found
val disabled = listOf<String>(
    "TheMoviesFlix",
    "EmwBD",
    "FootReplays",
)

File(rootDir, ".").eachDir { dir ->
    if (!disabled.contains(dir.name) && File(dir, "build.gradle.kts").exists()) {
        include(dir.name)
    }
}

fun File.eachDir(block: (File) -> Unit) {
    listFiles()?.filter { it.isDirectory }?.forEach { block(it) }
}

// To only include a single project, comment out the previous lines (except the first one), and include your plugin like so:
// include("PluginName")