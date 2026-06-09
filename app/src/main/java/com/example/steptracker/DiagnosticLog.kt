package com.example.steptracker

import java.io.File
import java.text.SimpleDateFormat
import java.util.*

object DiagnosticLog {

    data class Entry(
        val timeMs    : Long   = System.currentTimeMillis(),
        val category  : String,
        val message   : String
    ) {
        val timeStr: String get() =
            SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()).format(Date(timeMs))
    }

    private val entries  = ArrayDeque<Entry>()
    private const val MAX = 2000

    @Synchronized
    fun log(category: String, message: String) {
        entries.addFirst(Entry(category = category, message = message))
        if (entries.size > MAX) entries.removeLast()
    }

    @Synchronized
    fun getAll(): List<Entry> = entries.toList()

    @Synchronized
    fun clear() = entries.clear()

    @Synchronized
    fun exportText(): String {
        val sb = StringBuilder()
        sb.appendLine("=== Step Tracker Diagnostic Log ===")
        sb.appendLine("Exported: ${SimpleDateFormat("dd MMM yyyy HH:mm:ss", Locale.getDefault()).format(Date())}")
        sb.appendLine("Total entries: ${entries.size}")
        sb.appendLine("=" .repeat(40))
        entries.reversed().forEach { e ->
            sb.appendLine("[${e.timeStr}] [${e.category.padEnd(12)}] ${e.message}")
        }
        return sb.toString()
    }

    // Save to file and return path
    fun exportToFile(dir: File): File {
        val name = "steptracker_log_${System.currentTimeMillis()}.txt"
        val file = File(dir, name)
        file.writeText(exportText())
        return file
    }
}