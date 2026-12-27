package cz.akcomat

import android.app.Application
import cz.akcomat.data.BlackBox

class AkcomatApp : Application() {
    override fun onCreate() {
        super.onCreate()
        BlackBox.init(this)
        BlackBox.log("START", "Aplikace spuštěna")
    }
}
