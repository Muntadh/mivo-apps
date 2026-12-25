package com.mivoo.app

import android.app.Application
import android.os.SystemClock
import android.util.Log
import java.io.File

class MivoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Words.start(this)
        val t = SystemClock.elapsedRealtime()
        Alerts.start(this)
        if (BuildConfig.DEBUG) Log.i("mivoo", "alerts ready in ${SystemClock.elapsedRealtime() - t} ms") // what they cost the opening
        // papers and files handed to other apps last time are not kept
        Thread { File(cacheDir, "files").deleteRecursively() }.start()
    }
}
