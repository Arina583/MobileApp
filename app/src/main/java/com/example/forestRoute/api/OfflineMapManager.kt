package com.example.forestRoute.api

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Скачивание и обновление векторной офлайн-карты Владимирской области. */
object OfflineMapManager {

    private const val TAG = "OfflineMap"
    private const val MANIFEST_URL = "http://192.168.31.81:5000/maps/manifest.json"

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences("offline_map", Context.MODE_PRIVATE)

    fun mapFile(ctx: Context, version: String): File =
        File(ctx.filesDir, "offline_map_$version.map")

    /** Скачанная карта, если есть. */
    fun currentMap(ctx: Context): File? {
        val ver = prefs(ctx).getString("version", null) ?: return null
        val f = mapFile(ctx, ver)
        return if (f.exists() && f.length() > 0) f else null
    }

    /** Есть ли более свежая версия на сервере: вернёт (версия, размер) или null. */
    suspend fun checkForUpdate(ctx: Context): Pair<String, Long>? =
        withContext(Dispatchers.IO) {
            try {
                val manifest = URL(MANIFEST_URL).openConnection() as HttpURLConnection
                manifest.connectTimeout = 8000
                manifest.readTimeout = 8000
                val meta = JSONObject(manifest.inputStream.bufferedReader().use { it.readText() })
                val version = meta.getString("version")
                if (version == prefs(ctx).getString("version", null)) null
                else version to meta.getLong("size")
            } catch (e: Exception) {
                Log.w(TAG, "Проверка обновления карты: ${e.message}")
                null
            }
        }

    /** Скачивание карты с прогрессом. true — карта установлена. */
    suspend fun download(
        ctx: Context,
        version: String,
        size: Long,
        onProgress: (loaded: Long, total: Long) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val manifest = URL(MANIFEST_URL).openConnection() as HttpURLConnection
            val meta = JSONObject(manifest.inputStream.bufferedReader().use { it.readText() })

            val tmp = File(ctx.filesDir, "offline_map_$version.tmp")
            val conn = URL(meta.getString("url")).openConnection() as HttpURLConnection
            conn.connectTimeout = 10000
            conn.readTimeout = 30000

            conn.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var loaded = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n == -1) break
                        out.write(buf, 0, n)
                        loaded += n
                        onProgress(loaded, size)
                    }
                }
            }

            if (tmp.length() != size) {
                tmp.delete()
                return@withContext false   // оборвалось — в следующий раз снова
            }

            val oldFile = prefs(ctx).getString("version", null)?.let { mapFile(ctx, it) }
            prefs(ctx).edit().putString("version", version).apply()
            tmp.renameTo(mapFile(ctx, version))
            oldFile?.delete()
            Log.i(TAG, "Карта установлена: $version")
            true
        } catch (e: Exception) {
            Log.w(TAG, "Скачивание карты не удалось: ${e.message}")
            false
        }
    }

    /** Удобная обёртка: проверил манифест → при новой версии скачал. */
    suspend fun syncIfNeeded(
        ctx: Context,
        onProgress: (loaded: Long, total: Long) -> Unit
    ): Boolean {
        val update = checkForUpdate(ctx) ?: return false
        return download(ctx, update.first, update.second, onProgress)
    }
}
