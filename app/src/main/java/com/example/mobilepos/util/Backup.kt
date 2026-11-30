package com.example.mobilepos.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.mobilepos.App
import com.example.mobilepos.data.AppDatabase
import kotlin.system.exitProcess

object Backup {
    private val SQLITE_HEADER = "SQLite format 3\u0000".toByteArray()

    /** Copies the DB file to [uri]. Runs inside a transaction so no write lands mid-copy. */
    fun export(context: Context, uri: Uri) {
        val app = context.applicationContext as App
        val file = context.getDatabasePath(AppDatabase.NAME)
        app.db.runInTransaction {
            context.contentResolver.openOutputStream(uri, "wt")!!.use { out ->
                file.inputStream().use { it.copyTo(out) }
            }
        }
        app.prefs.lastBackup = System.currentTimeMillis()
    }

    /**
     * Replaces the DB with the file at [uri] and restarts the app.
     * Returns false (and changes nothing) if the file is not a SQLite database.
     */
    fun restore(context: Context, uri: Uri): Boolean {
        val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        if (bytes.size < 100 || !bytes.copyOfRange(0, 16).contentEquals(SQLITE_HEADER)) return false

        val app = context.applicationContext as App
        app.db.close()
        val file = context.getDatabasePath(AppDatabase.NAME)
        val tmp = java.io.File(file.path + ".restore")
        tmp.writeBytes(bytes)
        java.io.File(file.path + "-journal").delete()
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }

        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)!!
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        context.startActivity(launch)
        exitProcess(0)
    }
}
