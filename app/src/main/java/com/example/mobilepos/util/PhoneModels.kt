package com.example.mobilepos.util

import android.content.Context
import com.example.mobilepos.BuildConfig
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Phone models grouped by brand. Ships as assets/phone_models.json (works offline) and can be
 * replaced by a newer list downloaded from [BuildConfig.MODELS_URL]. File format:
 *   { "version": 2, "brands": { "Samsung": ["Galaxy A54", ...], ... } }
 * A downloaded list is used only when its "version" is higher than the one in use.
 */
class PhoneModels(private val context: Context) {
    private val downloaded get() = File(context.filesDir, "phone_models.json")

    @Volatile private var cache: Pair<Int, Map<String, List<String>>>? = null

    /** brand -> models, in file order. */
    val brands: Map<String, List<String>> get() = current().second
    val version: Int get() = current().first

    @Synchronized
    private fun current(): Pair<Int, Map<String, List<String>>> = cache ?: run {
        val bundled = parse(context.assets.open("phone_models.json").bufferedReader().use { it.readText() })!!
        val local = runCatching { parse(downloaded.readText()) }.getOrNull()
        (if (local != null && local.first > bundled.first) local else bundled).also { cache = it }
    }

    enum class SyncResult { UPDATED, UP_TO_DATE, FAILED }

    /** Downloads the list; blocking, call off the main thread. Never throws. */
    fun sync(prefs: Prefs): SyncResult = runCatching {
        val conn = URL(BuildConfig.MODELS_URL).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        val text = try {
            if (conn.responseCode != 200) return SyncResult.FAILED
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally { conn.disconnect() }
        val remote = parse(text) ?: return SyncResult.FAILED
        prefs.modelsSyncedAt = System.currentTimeMillis()
        if (remote.first <= version) return SyncResult.UP_TO_DATE
        val tmp = File(downloaded.path + ".tmp").apply { writeText(text) }
        tmp.renameTo(downloaded)
        synchronized(this) { cache = remote }
        SyncResult.UPDATED
    }.getOrDefault(SyncResult.FAILED)

    /** Auto-update: at most once a week, silently. */
    fun syncIfStale(prefs: Prefs) {
        if (System.currentTimeMillis() - prefs.modelsSyncedAt < 7 * 86_400_000L) return
        Thread { sync(prefs) }.start()
    }

    companion object {
        /** Returns null for anything that is not a usable list, so a bad download is ignored. */
        fun parse(text: String): Pair<Int, Map<String, List<String>>>? = runCatching {
            val o = JSONObject(text)
            val b = o.getJSONObject("brands")
            val map = LinkedHashMap<String, List<String>>()
            for (brand in b.keys()) {
                val arr = b.getJSONArray(brand)
                val models = (0 until arr.length()).map { arr.getString(it).trim() }.filter { it.isNotEmpty() }
                if (brand.isNotBlank() && models.isNotEmpty()) map[brand.trim()] = models
            }
            if (map.isEmpty()) null else o.getInt("version") to map
        }.getOrNull()

        /** "Samsung" + "Galaxy A54" -> "Samsung Galaxy A54"; avoids "Oppo Oppo A57". */
        fun fullName(brand: String, model: String): String =
            if (model.startsWith(brand, ignoreCase = true)) model else "$brand $model"
    }
}
