package dev.watchtracker.ui.screens

import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.math.BigDecimal

internal sealed interface AtomVisual {
    val title: String
    val plain: String
}

internal data class AtomChart(
    override val title: String,
    val bars: Boolean,
    val unit: String,
    val labels: List<String>,
    val values: List<Double?>,
) : AtomVisual {
    val initial = values.indexOfLast { it != null }
    fun valueText(index: Int): String {
        val number = values[index] ?: return "No data"
        val suffix = when (unit) { "", "%", "°" -> unit; else -> " $unit" }
        return BigDecimal.valueOf(number).stripTrailingZeros().toPlainString() + suffix
    }
    override val plain get() = title + labels.indices.joinToString("") { "\n${labels[it]}: ${valueText(it)}" }

    // Missing measurements keep their time slot. Bars always start at zero.
    private val readings = values.filterNotNull()
    private val low = readings.min().let { if (bars) minOf(0.0, it) else it }
    private val high = readings.max().let { if (bars) maxOf(0.0, it) else it }
    fun fraction(value: Double): Float = if (high == low) {
        if (bars) 0f else 0.5f
    } else ((value - low) / (high - low)).toFloat().coerceIn(0f, 1f)

    fun nearest(xFraction: Float): Int =
        (xFraction * labels.size).toInt().coerceIn(labels.indices)
}

internal data class AtomSketch(
    override val title: String,
    val alt: String,
    val marks: List<SketchMark>,
) : AtomVisual {
    override val plain get() = "$title\n$alt"
}

internal enum class MarkKind { BOX, OVAL, ARROW, LINE, TEXT }
internal data class SketchMark(
    val kind: MarkKind,
    val points: List<Float>,
    val text: String?,
    val accent: Boolean,
)

internal const val SKETCH_WIDTH = 336f
internal const val SKETCH_HEIGHT = 160f

private val unsafeLabel = Regex("""[<>\p{Cc}\p{Cf}\p{Zl}\p{Zp}]|://|www\.|\b(?:javascript|data|intent|file|mailto):|\b[\w-]+\.[a-z]{2,}\b""", RegexOption.IGNORE_CASE)

private fun JsonReader.label(limit: Int, optional: Boolean = false): String {
    require(peek() == JsonToken.STRING)
    return nextString().trim().also {
        require((optional || it.isNotEmpty()) && it.length <= limit && !unsafeLabel.containsMatchIn(it))
    }
}

private fun JsonReader.number(): Double {
    require(peek() == JsonToken.NUMBER)
    val raw = nextString()
    require(raw.length <= 24)
    val decimal = raw.toBigDecimal()
    require(decimal.scale() in -7..6)
    return decimal.toDouble().also { require(it in -10_000_000.0..10_000_000.0) }
}

private inline fun JsonReader.fields(readField: (String) -> Unit) {
    val seen = mutableSetOf<String>()
    beginObject()
    while (hasNext()) {
        val key = nextName()
        require(seen.add(key))
        readField(key)
    }
    endObject()
}

private inline fun <T> JsonReader.items(limit: Int, read: () -> T): List<T> {
    val output = mutableListOf<T>()
    beginArray()
    while (hasNext()) {
        require(output.size < limit)
        output.add(read())
    }
    endArray()
    return output
}

private fun JsonReader.chart(): AtomChart {
    var title = ""
    var type = ""
    var unit = ""
    var labels = emptyList<String>()
    var values = emptyList<Double?>()
    fields { key ->
        when (key) {
            "title" -> title = label(80)
            "type" -> type = label(4)
            "unit" -> unit = label(12, optional = true)
            "labels" -> labels = items(14) { label(16) }
            "values" -> values = items(14) {
                if (peek() == JsonToken.NULL) { nextNull(); null } else number()
            }
            else -> error("Unknown chart field")
        }
    }
    require(title.isNotEmpty() && type in listOf("line", "bar"))
    require(labels.size == values.size && values.count { it != null } >= 2)
    return AtomChart(title, type == "bar", unit, labels, values)
}

private fun JsonReader.mark(): SketchMark {
    var kind: MarkKind? = null
    var text: String? = null
    var points = emptyList<Float>()
    var accent = false
    fields { key ->
        when (key) {
            "ink" -> {
                require(label(6) == "accent")
                accent = true
            }
            "text" -> text = label(22)
            else -> {
                require(kind == null)
                kind = when (key) {
                    "at" -> MarkKind.TEXT
                    "line" -> MarkKind.LINE
                    "arrow" -> MarkKind.ARROW
                    "box" -> MarkKind.BOX
                    "oval" -> MarkKind.OVAL
                    else -> error("Unknown sketch field")
                }
                points = items(4) { number().toFloat() }
            }
        }
    }
    val shape = requireNotNull(kind)
    val isText = shape == MarkKind.TEXT
    require(isText == (text != null) && points.size == if (isText) 2 else 4)
    points.forEachIndexed { i, value ->
        val bound = if (i % 2 == 0) SKETCH_WIDTH else SKETCH_HEIGHT
        require(value in 0f..bound)
    }
    if (shape == MarkKind.BOX || shape == MarkKind.OVAL) {
        val (x, y, w, h) = points
        require(w >= 2f && h >= 2f && x + w <= SKETCH_WIDTH && y + h <= SKETCH_HEIGHT)
    } else if (!isText) {
        require(points[0] != points[2] || points[1] != points[3])
    }
    return SketchMark(shape, points, text, accent)
}

private fun JsonReader.sketch(): AtomSketch {
    var title = ""
    var alt = ""
    var marks = emptyList<SketchMark>()
    fields { key ->
        when (key) {
            "title" -> title = label(80)
            "alt" -> alt = label(240)
            "marks" -> marks = items(24) { mark() }
            else -> error("Unknown sketch field")
        }
    }
    require(title.isNotEmpty() && alt.isNotEmpty() && marks.isNotEmpty())
    return AtomSketch(title, alt, marks)
}

/** Only visit known fields at their exact depth. No arbitrary JSON trees, HTML or external resources. */
internal fun parseAtomVisual(language: String, source: String): AtomVisual? {
    if (source.length !in 2..6144) return null
    return try {
        JsonReader(source.reader()).use { reader ->
            reader.strictness = Strictness.STRICT
            val visual = when (language) {
                "chart" -> reader.chart()
                "sketch" -> reader.sketch()
                else -> return null
            }
            require(reader.peek() == JsonToken.END_DOCUMENT)
            visual
        }
    } catch (_: Exception) {
        null // Malformed, truncated or unsupported model output.
    }
}
