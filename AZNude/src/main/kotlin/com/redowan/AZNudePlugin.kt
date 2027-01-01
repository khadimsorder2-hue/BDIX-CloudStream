package com.redowan

import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin

@CloudstreamPlugin
class AZNudePlugin : Plugin() {
    override fun load(context: android.content.Context) {
        registerMainAPI(AZNudeProvider())
    }
}
