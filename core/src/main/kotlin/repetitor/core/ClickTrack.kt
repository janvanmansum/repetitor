package repetitor.core

import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.ByteArrayOutputStream
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

/** A time signature, e.g. 6/8. */
data class Meter(val numerator: Int, val denominator: Int) {
    override fun toString() = "$numerator/$denominator"

    companion object {
        fun parse(s: String): Meter? =
            Regex("""\s*(\d+)\s*/\s*(\d+)\s*""").matchEntire(s)?.destructured?.let { (n, d) -> Meter(n.toInt(), d.toInt()) }
    }
}

enum class Click { HIGH_ACCENT, LOW_ACCENT, LOW }

/**
 * Adds a wood block part that ticks every beat, made from the measures and time signatures of the score:
 * a high, accented tick on the first beat, a low accented tick at the start of every other group of beats
 * (beat 3 in 4/4, beat 4 in 6/8) and a low tick on the other beats. A pickup measure ticks its last beats.
 * MuseScore then takes care of repeats, tempo changes and the sound.
 */
object ClickTrack {
    const val PART_NAME = "Click"
    const val INSTRUMENT_ID = "wood.wood-block"
    private const val HIGH = 76
    private const val LOW = 77

    /**
     * How the beats of a measure are grouped; every group but the first starts with a low accented tick.
     * Defaults: 2/4 -> 2, 3/4 -> 3, 4/4 -> 2+2, 6/8 -> 3+3, 12/8 -> 3+3+3+3, 5/8 -> 3+2, 7/8 -> 2+2+3.
     *
     * @param overrides time signature ("7/8") -> groups ("3+2+2"), from the settings
     */
    fun groups(meter: Meter, overrides: Map<String, String> = emptyMap()): List<Int> {
        overrides[meter.toString()]?.let { spec ->
            val groups = spec.split('+').map { it.trim().toIntOrNull() ?: 0 }
            if (groups.any { it <= 0 } || groups.sum() != meter.numerator) {
                throw RepetitorException("Click groups \"$spec\" for $meter must be numbers that add up to ${meter.numerator}, e.g. \"3+2\"")
            }
            return groups
        }
        val n = meter.numerator
        return when {
            n <= 3 -> listOf(n)
            n % 3 == 0 -> List(n / 3) { 3 }
            n == 5 -> listOf(3, 2)
            n % 2 == 0 -> List(n / 2) { 2 }
            else -> List((n - 3) / 2) { 2 } + 3
        }
    }

    /** The ticks of one full measure. */
    fun pattern(meter: Meter, overrides: Map<String, String> = emptyMap()): List<Click> {
        val starts = groups(meter, overrides).runningFold(0, Int::plus).dropLast(1).toSet()
        return List(meter.numerator) { beat ->
            when {
                beat == 0 -> Click.HIGH_ACCENT
                beat in starts -> Click.LOW_ACCENT
                else -> Click.LOW
            }
        }
    }

    /** "H> L L L> L L", as shown by the info command. */
    fun describe(pattern: List<Click>): String = pattern.joinToString(" ") {
        when (it) {
            Click.HIGH_ACCENT -> "H>"
            Click.LOW_ACCENT -> "L>"
            Click.LOW -> "L"
        }
    }

    /** The time signatures used in the score, in order of appearance. */
    fun meters(score: Score): List<Meter> = measures(parseXml(score.scoreXml).scoreElement()).map { it.meter }.distinct()

    /** A copy of [score] with a click part added as the last part. */
    fun addTo(score: Score, overrides: Map<String, String> = emptyMap()): Score {
        val doc = parseXml(score.scoreXml)
        val scoreElement = doc.scoreElement()
        val division = scoreElement.childText("Division")?.toIntOrNull() ?: 480
        val parts = scoreElement.children("Part")
        val staves = scoreElement.children("Staff")
        if (parts.isEmpty() || staves.isEmpty()) throw RepetitorException("${score.path} has no parts")
        val partId = (parts.mapNotNull { it.getAttribute("id").toIntOrNull() }.maxOrNull() ?: parts.size) + 1

        val part = doc.importNode(parseXml(partXml(partId).toByteArray()).documentElement, true)
        scoreElement.insertBefore(part, parts.last().nextSibling)

        val staff = doc.createElement("Staff").apply { setAttribute("id", "${staves.size + 1}") }
        val measures = measures(scoreElement)
        val starts = starts(measures, 4 * division)
        var previousMeter: Meter? = null
        measures.forEachIndexed { index, m ->
            val measure = doc.element("Measure")
            m.len?.let { measure.setAttribute("len", it) }
            val voice = doc.element("voice")
            if (m.meter != previousMeter) {
                voice.appendChild(doc.element("TimeSig",
                    doc.element("sigN", text = "${m.meter.numerator}"),
                    doc.element("sigD", text = "${m.meter.denominator}")))
            }
            previousMeter = m.meter
            events(m, starts[index], division, overrides).forEach { voice.appendChild(it.toXml(doc)) }
            measure.appendChild(voice)
            staff.appendChild(measure)
        }
        scoreElement.insertBefore(staff, staves.last().nextSibling)

        val audio = score.audioSettingsCopy?.also { settings ->
            (settings.get("tracks") as? com.fasterxml.jackson.databind.node.ArrayNode)?.addObject()?.apply {
                put("partId", "$partId")
                put("instrumentId", "wood-blocks")
                putObject("out").put("volumeDb", 0.0).put("balance", 0.0)
                putObject("soloMuteState").put("mute", false).put("solo", false)
            }
        }
        return score.with(serialize(doc), audio)
    }

    internal data class MeasureInfo(val meter: Meter, val len: String?)

    /** The measures of the first staff, with the time signature in force and the actual length if it is irregular. */
    private fun measures(scoreElement: Element): List<MeasureInfo> {
        val first = scoreElement.children("Staff").firstOrNull() ?: return emptyList()
        var meter = Meter(4, 4)
        return first.children("Measure").map { measure ->
            measure.children("voice").firstNotNullOfOrNull { it.children("TimeSig").firstOrNull() }?.let { sig ->
                val n = sig.childText("sigN")?.toIntOrNull()
                val d = sig.childText("sigD")?.toIntOrNull()
                if (n != null && d != null && n > 0 && d > 0) meter = Meter(n, d)
            }
            MeasureInfo(meter, measure.getAttribute("len").takeIf { it.isNotEmpty() })
        }
    }

    internal sealed interface Event {
        fun toXml(doc: Document): Element
    }

    internal data class Note(val click: Click, val duration: String) : Event {
        override fun toXml(doc: Document) = doc.element("Chord",
            doc.element("durationType", text = duration),
            *listOfNotNull(
                if (click != Click.LOW) doc.element("Articulation", doc.element("subtype", text = "articAccentBelow")) else null,
            ).toTypedArray(),
            doc.element("StemDirection", text = "up"),
            doc.element("Note",
                doc.element("pitch", text = if (click == Click.HIGH_ACCENT) "$HIGH" else "$LOW"),
                doc.element("tpc", text = if (click == Click.HIGH_ACCENT) "18" else "13")),
        )
    }

    internal data class Rest(val duration: String, val measureLength: String? = null) : Event {
        override fun toXml(doc: Document) = doc.element("Rest",
            doc.element("durationType", text = duration),
            *listOfNotNull(measureLength?.let { doc.element("duration", text = it) }).toTypedArray(),
        )
    }

    /**
     * Where each measure starts within a full measure of its time signature, in ticks ([whole] per whole note).
     * Usually 0. A short first measure is a pickup: it plays the last beats. Two short measures in a row that
     * together make one full measure (5/8 + 1/8 in 6/8, often around a repeat sign) count on from each other.
     */
    internal fun starts(measures: List<MeasureInfo>, whole: Int): List<Int> {
        fun nominal(m: MeasureInfo) = whole * m.meter.numerator / m.meter.denominator
        fun length(m: MeasureInfo) = m.len?.let { ticks(it, whole) } ?: nominal(m)
        fun isShort(m: MeasureInfo) = length(m) < nominal(m)
        val starts = MutableList(measures.size) { 0 }
        var i = 0
        while (i < measures.size) {
            val m = measures[i]
            val next = measures.getOrNull(i + 1)
            if (isShort(m) && next != null && next.meter == m.meter && isShort(next) && length(m) + length(next) == nominal(m)) {
                starts[i + 1] = length(m)
                i += 2
                continue
            }
            if (i == 0 && isShort(m)) starts[i] = nominal(m) - length(m)
            i++
        }
        return starts
    }

    /**
     * The notes and rests of one measure, in ticks of [division] per quarter, for a measure that starts
     * [start] ticks into a full measure (see [starts]).
     */
    internal fun events(m: MeasureInfo, start: Int, division: Int, overrides: Map<String, String>): List<Event> {
        val whole = 4 * division
        val fullRest = listOf(Rest("measure", m.len ?: m.meter.toString()))
        if (whole % m.meter.denominator != 0) return fullRest
        val beat = whole / m.meter.denominator
        val nominal = m.meter.numerator * beat
        val length = m.len?.let { ticks(it, whole) ?: return fullRest } ?: nominal
        val end = start + length
        val pattern = pattern(m.meter, overrides)

        val events = mutableListOf<Event>()
        var cursor = start
        var position = 0
        while (position < end) {
            if (position >= start) {
                events += rests(position - cursor, division) ?: return fullRest
                val pieces = durations(minOf(position + beat, end) - position, division) ?: return fullRest
                events += Note(pattern[(position / beat) % pattern.size], pieces.first())
                events += pieces.drop(1).map { Rest(it) }
                cursor = minOf(position + beat, end)
            }
            position += beat
        }
        events += rests(end - cursor, division) ?: return fullRest
        return events
    }

    private fun rests(ticks: Int, division: Int): List<Rest>? = durations(ticks, division)?.map { Rest(it) }

    /** Splits [ticks] into plain note values, longest first; null if that cannot be done exactly. */
    private fun durations(ticks: Int, division: Int): List<String>? {
        val values = listOf("whole" to 4, "half" to 2, "quarter" to 1).map { (name, q) -> name to q * division } +
            listOf("eighth" to 2, "16th" to 4, "32nd" to 8, "64th" to 16)
                .filter { (_, d) -> division % d == 0 }.map { (name, d) -> name to division / d }
        val result = mutableListOf<String>()
        var left = ticks
        while (left > 0) {
            val (name, value) = values.firstOrNull { it.second <= left } ?: return null
            result += name
            left -= value
        }
        return result
    }

    /** "3/8" -> ticks, or null if it is not a whole number of ticks. */
    private fun ticks(fraction: String, whole: Int): Int? {
        val (n, d) = fraction.split('/').map { it.trim().toIntOrNull() ?: return null }.takeIf { it.size == 2 } ?: return null
        return if (d > 0 && (n * whole) % d == 0) n * whole / d else null
    }

    private fun partXml(id: Int) = """
        <Part id="$id">
          <Staff>
            <StaffType group="percussion"><name>perc1Line</name><lines>1</lines><keysig>0</keysig></StaffType>
            <defaultClef>PERC</defaultClef>
          </Staff>
          <trackName>$PART_NAME</trackName>
          <Instrument id="wood-blocks">
            <longName>$PART_NAME</longName>
            <shortName>$PART_NAME</shortName>
            <trackName>$PART_NAME</trackName>
            <instrumentId>$INSTRUMENT_ID</instrumentId>
            <useDrumset>1</useDrumset>
            <Drum pitch="$HIGH"><head>normal</head><line>-1</line><voice>0</voice><name>High Wood Block</name><stem>1</stem></Drum>
            <Drum pitch="$LOW"><head>normal</head><line>1</line><voice>0</voice><name>Low Wood Block</name><stem>1</stem></Drum>
            <clef>PERC</clef>
            <Channel><program value="0"/><synti>Fluid</synti></Channel>
          </Instrument>
        </Part>
    """.trimIndent()

    private fun serialize(doc: Document): ByteArray {
        val out = ByteArrayOutputStream()
        TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.ENCODING, "UTF-8")
        }.transform(DOMSource(doc), StreamResult(out))
        return out.toByteArray()
    }
}

private fun Document.element(name: String, vararg children: Element, text: String? = null): Element =
    createElement(name).also { e ->
        text?.let { e.textContent = it }
        children.forEach { e.appendChild(it) }
    }
