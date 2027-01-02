package com.wgfuying.leaf.nativeapp

import android.content.Context
import java.io.File

object CrashGuard {
    fun install(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        val logFile = File(context.filesDir, "crash.log")
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val sb = StringBuilder()
                sb.append("Leaf crash @ ").append(System.currentTimeMillis()).append('\n')
                sb.append("Thread: ").append(thread.name).append('\n')
                throwable.stackTraceToString().let { sb.append(it.take(6000)) }
                logFile.writeText(sb.toString())
            } catch (_: Exception) {}
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun hasCrash(context: Context): Boolean = File(context.filesDir, "crash.log").exists()

    fun clear(context: Context) {
        try { File(context.filesDir, "crash.log").delete() } catch (_: Exception) {}
    }

    fun read(context: Context): String =
        try { File(context.filesDir, "crash.log").readText() } catch (_: Exception) { "" }
}
