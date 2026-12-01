package com.example.mobilepos.util

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val money = NumberFormat.getIntegerInstance(Locale.US)

fun rs(amount: Long): String = (if (amount < 0) "-Rs " else "Rs ") + money.format(kotlin.math.abs(amount))

fun dateTime(millis: Long): String = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).format(Date(millis))
fun date(millis: Long): String = SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date(millis))

/** Date pickers return UTC midnight; turn that into the same calendar day at local midnight. */
fun startOfDay(utcMidnight: Long): Long {
    val utc = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcMidnight }
    return Calendar.getInstance().apply {
        clear(); set(utc.get(Calendar.YEAR), utc.get(Calendar.MONTH), utc.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
}

/** Picked day + the current time of day, so back-dated entries keep a sensible order. */
fun withTimeOfNow(utcMidnight: Long): Long {
    val now = Calendar.getInstance()
    return Calendar.getInstance().apply {
        timeInMillis = startOfDay(utcMidnight)
        set(Calendar.HOUR_OF_DAY, now.get(Calendar.HOUR_OF_DAY)); set(Calendar.MINUTE, now.get(Calendar.MINUTE))
    }.timeInMillis
}

/** Parses a typed amount; blanks and junk become 0. */
fun String.toAmount(): Long = filter { it.isDigit() }.take(12).toLongOrNull() ?: 0

fun String.toQty(): Int = filter { it.isDigit() }.take(6).toIntOrNull() ?: 0

/** Product search "MP00012" -> 12, else -1. */
fun codeId(q: String): Long = Regex("^MP0*(\\d+)$", RegexOption.IGNORE_CASE).find(q.trim())
    ?.groupValues?.get(1)?.toLongOrNull() ?: -1

/** Date ranges used by reports and history screens: [from, to] in millis. */
enum class Period { TODAY, WEEK, MONTH, LAST_MONTH, ALL }

fun Period.range(now: Long = System.currentTimeMillis()): Pair<Long, Long> {
    val c = Calendar.getInstance().apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    return when (this) {
        Period.TODAY -> c.timeInMillis to Long.MAX_VALUE
        Period.WEEK -> { c.add(Calendar.DAY_OF_YEAR, -6); c.timeInMillis to Long.MAX_VALUE }
        Period.MONTH -> { c.set(Calendar.DAY_OF_MONTH, 1); c.timeInMillis to Long.MAX_VALUE }
        Period.LAST_MONTH -> {
            c.set(Calendar.DAY_OF_MONTH, 1)
            val end = c.timeInMillis - 1
            c.add(Calendar.MONTH, -1)
            c.timeInMillis to end
        }
        Period.ALL -> 0L to Long.MAX_VALUE
    }
}
