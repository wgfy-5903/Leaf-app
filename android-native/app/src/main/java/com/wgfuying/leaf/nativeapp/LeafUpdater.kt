package com.wgfuying.leaf.nativeapp

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(val mobile: String, val apkUrl: String?, val tag: String)

object LeafUpdater {
    private const val REPO = "wgfy-5903/Leaf-app"
    private const val API_LATEST = "https://api.github.com/repos/$REPO/releases/latest"

    private fun fetch(url: String, accept: String? = null): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 30_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "LeafNative/2.0")
            if (accept != null) setRequestProperty("Accept", accept)
        }
        return conn.inputStream.bufferedReader().use { it.readText() }
    }

    private fun cmpVer(a: String, b: String): Int {
        val pa = a.split('.').mapNotNull { it.toIntOrNull() }
        val pb = b.split('.').mapNotNull { it.toIntOrNull() }
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val x = pa.getOrElse(i) { 0 }; val y = pb.getOrElse(i) { 0 }
            if (x != y) return x - y
        }
        return 0
    }

    /** 一律走 Latest 语义：/releases/latest → 清单资产 JSON → APK 资产二进制 */
    suspend fun check(context: Context, currentVersion: String): Result<UpdateInfo?> = withContext(Dispatchers.IO) {
        try {
            val latest = JSONObject(fetch(API_LATEST))
            val tag = latest.optString("tag_name", "")
            val assets = latest.optJSONArray("assets") ?: org.json.JSONArray()
            var manifestId: Long? = null
            var apkId: Long? = null
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                when (a.optString("name")) {
                    "leaf-update.json" -> manifestId = a.optLong("id")
                    "Leaf-app.apk" -> apkId = a.optLong("id")
                }
            }
            val manifestText = if (manifestId != null)
                fetch("https://api.github.com/repos/$REPO/releases/assets/$manifestId")
            else throw Exception("最新版本未附带版本清单")
            val m = JSONObject(manifestText)
            val remote = m.optString("mobile", "")
            if (cmpVer(remote, currentVersion) <= 0) return@withContext Result.success(null)
            val apkUrl = if (apkId != null)
                "https://api.github.com/repos/$REPO/releases/assets/$apkId" else null
            Result.success(UpdateInfo(remote, apkUrl, tag))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun downloadAndInstall(context: Context, url: String) {
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        dm.remove(context.getSharedPreferences("leaf_update", Context.MODE_PRIVATE).getLong("id", -1))
        val req = DownloadManager.Request(Uri.parse(url)).apply {
            addRequestHeader("Accept", "application/octet-stream")
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "Leaf-app.apk")
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setMimeType("application/vnd.android.package-archive")
            setTitle("下载 Leaf. 更新")
        }
        val id = dm.enqueue(req)
        context.getSharedPreferences("leaf_update", Context.MODE_PRIVATE).edit().putLong("id", id).apply()

        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1) != id) return
                val apk = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Leaf-app.apk")
                if (!apk.exists()) return
                val uri = FileProvider.getUriForFile(c, "${c.packageName}.fileprovider", apk)
                val install = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                c.startActivity(install)
            }
        }
        if (Build.VERSION.SDK_INT >= 33)
            context.registerReceiver(receiver, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), Context.RECEIVER_NOT_EXPORTED)
        else
            context.registerReceiver(receiver, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE))
    }
}
