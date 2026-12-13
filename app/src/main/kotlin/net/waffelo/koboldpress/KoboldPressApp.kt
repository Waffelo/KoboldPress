package net.waffelo.koboldpress

import android.app.Application
import net.waffelo.koboldpress.di.AppContainer

class KoboldPressApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
