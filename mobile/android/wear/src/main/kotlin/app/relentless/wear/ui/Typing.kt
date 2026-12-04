package app.relentless.wear.ui

import app.relentless.wear.session.Figures

/** Typing a figure on the number pad (FR-WATCH-04), and the timed set's clock (FR-WATCH-03). */
object Typing {
    /** Whether [field] takes a decimal point: weights, distances and numbers do. */
    fun decimal(field: Field) = field == Field.WEIGHT || field == Field.DISTANCE || field == Field.NUMBER

    /** [text] after pressing [key]: a digit, "." or "⌫". At most 6 digits, two after the point. */
    fun press(text: String, key: String, field: Field): String = when {
        key == BACK -> text.dropLast(1)
        key == "." -> if (!decimal(field) || "." in text) text else text.ifEmpty { "0" } + "."
        key.length == 1 && key[0].isDigit() -> {
            val after = text.substringAfter('.', "")
            when {
                "." in text && after.length >= 2 -> text
                text.count { it.isDigit() } >= 6 -> text
                text == "0" -> key
                else -> text + key
            }
        }
        else -> text
    }

    /** [figures] with [field] set to what was typed; unchanged when nothing was. */
    fun typed(figures: Figures, field: Field, text: String): Figures {
        val number = text.toDoubleOrNull() ?: return figures
        val whole = number.toInt()
        return when (field) {
            Field.WEIGHT -> figures.copy(load = number)
            Field.REPS -> figures.copy(reps = whole)
            Field.TIME -> figures.copy(seconds = whole)
            Field.DISTANCE -> figures.copy(meters = number)
            Field.COUNT -> figures.copy(count = whole)
            Field.NUMBER -> figures.copy(value = number)
        }
    }

    /**
     * What a timed set's clock shows after [elapsed] seconds: the time left to [aim] while there's
     * some, then the time it has run (FR-WATCH-03).
     */
    fun clock(elapsed: Int, aim: Int?): Int = if (aim != null && aim > 0 && elapsed < aim) aim - elapsed else elapsed

    const val BACK = "⌫"
}
