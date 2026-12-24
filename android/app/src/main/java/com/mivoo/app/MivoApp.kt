package com.mivoo.app

import android.app.Application
import java.io.File

class MivoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Words.start(this)
        Alerts.start(this)
        // papers and files handed to other apps last time are not kept
        Thread { File(cacheDir, "files").deleteRecursively() }.start()
    }
}
