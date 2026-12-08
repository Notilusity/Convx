/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.utils

import android.app.ActivityManager
import android.content.Context
import android.os.Debug
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import timber.log.Timber
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Tiny on-disk event log that survives a silent process death (native crash or the system
 * killing the app for memory), which no in-process crash handler can catch. Every line is
 * written straight to a file. On the next start, if the previous session never reached a
 * clean exit, the last lines are shown so we can see where it died and how much memory was
 * left at that point.
 */
object Breadcrumbs {
    private const val FILE_NAME = "breadcrumbs.txt"
    private const val MAX_BYTES = 64_000
    private const val START_MARK = "ACTIVITY_CREATE"
    private const val CLEAN_MARK = "CLEAN_EXIT"

    private var file: File? = null
    private val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    /** Last lines of the previous session when it ended unexpectedly, else null. */
    @Volatile
    var previousTail: String? = null
        private set

    @Synchronized
    fun init(context: Context) {
        if (file != null) return
        val f = File(context.filesDir, FILE_NAME)
        file = f
        runCatching {
            if (f.exists()) {
                val lines = f.readLines()
                val lastStart = lines.indexOfLast { it.contains(START_MARK) }
                val clean = lastStart < 0 || lines.drop(lastStart).any { it.contains(CLEAN_MARK) }
                if (!clean) previousTail = lines.takeLast(40).joinToString("\n")
                if (f.length() > MAX_BYTES) f.writeText(lines.takeLast(200).joinToString("\n") + "\n")
            }
        }
        log("---- process start ----")
        Timber.plant(object : Timber.Tree() {
            override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
                if (priority >= Log.WARN) {
                    this@Breadcrumbs.log("${tag ?: "app"}: ${message.take(160)}${t?.let { " [${it.javaClass.simpleName}]" } ?: ""}")
                }
            }
        })
    }

    @Synchronized
    fun log(message: String) {
        val f = file ?: return
        runCatching { f.appendText("${time.format(Date())} $message\n") }
    }

    fun markStart() = log(START_MARK)

    fun markCleanExit() = log(CLEAN_MARK)

    /** One line with Java heap, native heap and system free memory, in MB. */
    fun logMemory(context: Context) {
        runCatching {
            val rt = Runtime.getRuntime()
            val javaUsed = (rt.totalMemory() - rt.freeMemory()) shr 20
            val javaMax = rt.maxMemory() shr 20
            val native = Debug.getNativeHeapAllocatedSize() shr 20
            val info = ActivityManager.MemoryInfo()
            (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
            log("MEM java=${javaUsed}/${javaMax}MB native=${native}MB sysFree=${info.availMem shr 20}MB low=${info.lowMemory}")
        }
    }

    fun clearPrevious() {
        previousTail = null
    }
}

/** Shown over the app after an unexpected close. Tap it to dismiss. */
@Composable
fun BreadcrumbReport(text: String, onDismiss: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xF2000000))
            .clickable(onClick = onDismiss)
            .padding(32.dp),
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(
                "La sesion anterior termino de forma inesperada",
                color = Color.White,
                fontSize = 20.sp,
            )
            Text(
                "Si la cerraste tu con el boton Inicio, ignora esto. Si no, toma una foto de esta pantalla. Toca para cerrar.",
                color = Color(0xFFBDBDBD),
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
            )
            Text(text, color = Color(0xFFE0E0E0), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        }
    }
}
