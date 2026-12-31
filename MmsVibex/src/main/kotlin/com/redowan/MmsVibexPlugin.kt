package com.redowan

import android.content.Context
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin

@CloudstreamPlugin
class MmsVibexPlugin : Plugin() {
    override fun load(context: Context) {
        SourceStats.init(context)
        registerMainAPI(MmsVibexProvider())
    }
}
