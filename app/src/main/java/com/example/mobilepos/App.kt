package com.example.mobilepos

import android.app.Application
import com.example.mobilepos.data.AppDatabase
import com.example.mobilepos.util.PhoneModels
import com.example.mobilepos.util.Prefs

/** Manual DI: the whole app shares one DB and one Prefs. */
class App : Application() {
    val db by lazy { AppDatabase.open(this) }
    val dao get() = db.dao()
    val prefs by lazy { Prefs(this) }
    val phoneModels by lazy { PhoneModels(this) }

    /** In memory only: resets whenever the process dies, so a restored task asks for the PIN again. */
    var unlocked = false

    override fun onCreate() {
        super.onCreate()
        phoneModels.syncIfStale(prefs) // background; does nothing when offline
    }
}
