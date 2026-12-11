package moe.nikableh.censorka

import android.app.Application
import dev.zacsweers.metro.createGraphFactory
import moe.nikableh.censorka.di.AppGraph

class CensorkaApplication : Application() {
    val graph: AppGraph by lazy { createGraphFactory<AppGraph.Factory>().create() }
}
