package cz.akcomat

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import cz.akcomat.data.BlackBox
import cz.akcomat.data.GitSync

class AkcomatApp : Application() {
    override fun onCreate() {
        super.onCreate()
        BlackBox.init(this)
        BlackBox.log("START", "Aplikace spuštěna")
        val sync = GitSync.get(this)
        // Společný košík: stáhnout při otevření/návratu, nahrát při odchodu z aplikace.
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = sync.onForeground()
            override fun onStop(owner: LifecycleOwner) = sync.onBackground()
        })
    }
}
