package com.wgfuying.leaf.nativeapp

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import java.io.File

object CrashGuard {
    private const val CHANNEL = "leaf_crash"

    fun install(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val text = buildString {
                    append("Leaf crash @ ").append(System.currentTimeMillis()).append('\n')
                    append("Thread: ").append(thread.name).append('\n')
                    append(throwable.stackTraceToString().take(6000))
                }
                // 私有日志（设置里可导出）
                File(context.filesDir, "crash.log").writeText(text)
                // 外部可见日志（即使启动即崩、进不去设置，也能用文件管理取到）
                context.getExternalFilesDir(null)?.let { dir ->
                    if (!dir.exists()) dir.mkdirs()
                    File(dir, "crash.log").writeText(text)
                }
                // 通知栏直接亮出堆栈摘要，下拉截图即可定位
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (Build.VERSION.SDK_INT >= 26) {
                    nm.createNotificationChannel(NotificationChannel(CHANNEL, "Leaf 崩溃日志", NotificationManager.IMPORTANCE_HIGH))
                }
                val summary = throwable.toString() + "\n" +
                    throwable.stackTrace.take(4).joinToString("\n") { "  at ${it.className}.${it.methodName}:${it.lineNumber}" }
                val notification = NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(android.R.drawable.ic_dialog_alert)
                    .setContentTitle("Leaf. 崩溃了（点设置导出日志）")
                    .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
                    .setContentText(summary.take(120))
                    .setAutoCancel(true)
                    .build()
                nm.notify(9527, notification)
            } catch (_: Exception) {}
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun hasCrash(context: Context): Boolean =
        File(context.filesDir, "crash.log").exists()

    fun read(context: Context): String {
        val privateLog = try { File(context.filesDir, "crash.log").readText() } catch (_: Exception) { "" }
        if (privateLog.isNotBlank()) return privateLog
        return try { context.getExternalFilesDir(null)?.let { File(it, "crash.log").readText() } ?: "" }
            catch (_: Exception) { "" }
    }

    fun clear(context: Context) {
        try { File(context.filesDir, "crash.log").delete() } catch (_: Exception) {}
        try { context.getExternalFilesDir(null)?.let { File(it, "crash.log").delete() } } catch (_: Exception) {}
    }
}
