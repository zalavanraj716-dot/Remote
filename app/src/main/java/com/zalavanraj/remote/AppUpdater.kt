package com.zalavanraj.remote

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val currentVersion: String,
    val latestVersion: String,
    val apkUrl: String,
    val notes: String,
    val isNewer: Boolean
)

object AppUpdater {
    private const val RELEASES_API = "https://api.github.com/repos/zalavanraj716-dot/Remote/releases/latest"

    @Suppress("DEPRECATION")
    fun getCurrentVersion(context: Context): String {
        return try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.0"
        } catch (_: Exception) {
            "1.0.0"
        }
    }

    suspend fun checkForUpdate(context: Context): UpdateInfo? = withContext(Dispatchers.IO) {
        try {
            val current = getCurrentVersion(context)
            val conn = (URL(RELEASES_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Remote-Android-App")
            }
            if (conn.responseCode != 200) return@withContext null
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val latest = json.optString("tag_name", current).removePrefix("v").removePrefix("V")
            val notes = json.optString("body", "").ifBlank { "નવા ફીચર્સ અને બગ ફિક્સ" }
            val assets = json.optJSONArray("assets")
            var apkUrl = ""
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val item = assets.getJSONObject(i)
                    val name = item.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = item.optString("browser_download_url", "")
                        break
                    }
                }
            }
            UpdateInfo(
                currentVersion = current,
                latestVersion = latest,
                apkUrl = apkUrl,
                notes = notes,
                isNewer = apkUrl.isNotBlank() && isVersionNewer(latest, current)
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun isVersionNewer(remote: String, current: String): Boolean {
        val r = remote.split(".").map { it.toIntOrNull() ?: 0 }
        val c = current.split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(r.size, c.size)
        for (i in 0 until maxLen) {
            val rv = r.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (rv > cv) return true
            if (rv < cv) return false
        }
        return false
    }

    suspend fun downloadAndInstall(
        context: Context,
        apkUrl: String,
        onProgress: (Float) -> Unit
    ): String = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            withContext(Dispatchers.Main) {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(permIntent)
            }
            return@withContext "પહેલા 'Install unknown apps' ચાલુ કરી ફરી Update દબાવો"
        }

        try {
            var urlStr = apkUrl
            var conn: HttpURLConnection
            var redirects = 0
            while (true) {
                conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 15000
                    readTimeout = 30000
                    setRequestProperty("User-Agent", "Remote-Android-App")
                }
                val code = conn.responseCode
                if (code in 301..308 && redirects < 5) {
                    urlStr = conn.getHeaderField("Location") ?: break
                    conn.disconnect()
                    redirects++
                } else break
            }

            val total = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) conn.contentLengthLong else conn.contentLength.toLong()
            val outFile = File(context.cacheDir, "remote_update.apk")
            if (outFile.exists()) outFile.delete()

            conn.inputStream.use { input ->
                FileOutputStream(outFile).use { output ->
                    val buf = ByteArray(8192)
                    var read: Int
                    var downloaded = 0L
                    while (input.read(buf).also { read = it } != -1) {
                        output.write(buf, 0, read)
                        downloaded += read
                        val prog = if (total > 0) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else -2f
                        withContext(Dispatchers.Main) { onProgress(prog) }
                    }
                }
            }

            withContext(Dispatchers.Main) {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(installIntent)
            }
            "ઇન્સ્ટોલર ખુલી ગયું છે — 'Update' દબાવો"
        } catch (e: Exception) {
            "ડાઉનલોડ નિષ્ફળ: ${e.localizedMessage ?: "ઇન્ટરનેટ તપાસો"}"
        }
    }
}
