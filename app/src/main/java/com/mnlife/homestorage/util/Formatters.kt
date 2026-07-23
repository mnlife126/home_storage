package com.mnlife.homestorage.util

import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Formatters {

    private val sizeUnits = arrayOf("B", "KB", "MB", "GB", "TB", "PB")

    fun humanSize(bytes: Long?): String {
        if (bytes == null) return "—"
        if (bytes < 1024) return "$bytes B"
        var value = bytes.toDouble()
        var unit = 0
        while (value >= 1024 && unit < sizeUnits.lastIndex) {
            value /= 1024.0
            unit++
        }
        return "${DecimalFormat("#.#").format(value)} ${sizeUnits[unit]}"
    }

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())

    fun formatDate(epochMillis: Long?): String {
        if (epochMillis == null) return "—"
        return dateFormat.format(Date(epochMillis))
    }
}
