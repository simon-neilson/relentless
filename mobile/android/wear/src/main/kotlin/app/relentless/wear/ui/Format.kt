package app.relentless.wear.ui

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** Figures as the phone shows them: "60", "57.5", "1:30". */
object Format {
    private val number = DecimalFormat("0.##", DecimalFormatSymbols(Locale.ROOT))

    fun number(value: Double?): String = value?.let(number::format) ?: "–"

    fun reps(value: Int?): String = value?.toString() ?: "–"

    fun clock(seconds: Int?): String {
        if (seconds == null) return "–"
        val s = seconds.coerceAtLeast(0)
        return "%d:%02d".format(s / 60, s % 60)
    }

    fun unit(weightUnit: String?): String = if (weightUnit == "LB") "lb" else "kg"

    /** Metres as km past a kilometre: "400 m", "1.2 km". */
    fun distance(meters: Double?): String = when {
        meters == null -> "–"
        meters >= 1000 -> "${number(meters / 1000)} km"
        else -> "${number(meters)} m"
    }
}
