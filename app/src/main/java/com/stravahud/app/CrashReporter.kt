package com.stravahud.app

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CrashReporter {

    private const val CRASH_FILE = "last_crash_log.txt"

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val sw = StringWriter()
                val pw = PrintWriter(sw)
                val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                pw.println("Time: $ts")
                pw.println("Thread: ${thread.name}")
                pw.println("Exception: ${throwable.javaClass.name}: ${throwable.message}")
                pw.println()
                throwable.printStackTrace(pw)
                File(appContext.filesDir, CRASH_FILE).writeText(sw.toString())
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun consumeLastCrash(context: Context): String? {
        val file = File(context.applicationContext.filesDir, CRASH_FILE)
        if (!file.exists()) return null
        return try {
            val content = file.readText()
            file.delete()
            content.ifBlank { null }
        } catch (_: Exception) {
            null
        }
    }
}
