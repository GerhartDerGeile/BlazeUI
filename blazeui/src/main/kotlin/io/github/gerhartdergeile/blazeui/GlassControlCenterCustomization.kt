package io.github.gerhartdergeile.blazeui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * How someone arranged a [BlazeControlCenter]: which controls it shows, on which page, where and how large. With it the
 * control center gets the "+" at its top left and can be edited as on the iPhone; without it the controls stay where
 * the app puts them.
 *
 * ```
 * val customization = rememberBlazeControlCenterCustomization()
 * BlazeControlCenter(isPresented = open, onDismissRequest = { open = false }, customization = customization) { … }
 * ```
 *
 * As long as nobody has edited it, the app's own arrangement applies, also after an update. Afterwards the user's applies:
 * controls the app adds later do not push themselves in, and a control the app leaves out for a while keeps its place.
 */
@Stable
class BlazeControlCenterCustomization internal constructor(private val load: () -> String?, private val save: (String?) -> Unit) {
    internal var layout by mutableStateOf(load()?.let(ControlLayouts::read))
        private set

    /** Whether the controls are being edited now; the "+" sets it, and an app can from a button of its own. */
    var isEditing by mutableStateOf(false)

    /** Whether the control gallery sheet (with its search field) is currently open while editing. */
    var isGalleryOpen by mutableStateOf(false)
        internal set

    /** Back to the app's own arrangement. */
    fun reset() { layout = null; save(null) }

    internal fun show(layout: List<ControlLayoutPage>?) { this.layout = layout }

    internal fun keep() {
        val now = layout ?: return
        save(ControlLayouts.write(now.filter { it.spots.isNotEmpty() }))
    }

    internal fun tidy() { layout = layout?.filter { it.spots.isNotEmpty() } }
}

/** The arrangement kept on this phone under [key]; give each control center of an app its own. */
@Composable
fun rememberBlazeControlCenterCustomization(key: String = "controlCenter"): BlazeControlCenterCustomization {
    val context = LocalContext.current.applicationContext
    return remember(key) {
        val kept = context.getSharedPreferences("blazeui_control_center", Context.MODE_PRIVATE)
        BlazeControlCenterCustomization({ kept.getString(key, null) }, { text -> kept.edit().apply { if (text == null) remove(key) else putString(key, text) }.apply() })
    }
}

internal data class ControlSpot(val control: String, val place: ControlGrid.Place, val copy: Int = 0) {
    val key get() = if (copy == 0) control else "$control#$copy"
}

internal data class ControlLayoutPage(val id: String, val spots: List<ControlSpot>)

internal object ControlLayouts {
    fun write(pages: List<ControlLayoutPage>): String = buildString {
        append("1\n")
        for (page in pages) {
            append("P\t").append(escape(page.id)).append('\n')
            for (s in page.spots) append("C\t").append(escape(s.control)).append('\t').append(s.copy)
                .append("\t${s.place.column}\t${s.place.row}\t${s.place.columns}\t${s.place.rows}\n")
        }
    }

    fun read(text: String): List<ControlLayoutPage>? {
        val lines = text.split('\n').filter { it.isNotEmpty() }
        if (lines.firstOrNull() != "1") return null
        val pages = mutableListOf<Pair<String, MutableList<ControlSpot>>>()
        for (line in lines.drop(1)) {
            val f = line.split('\t')
            when (f[0]) {
                "P" -> pages += unescape(f.getOrElse(1) { "" }) to mutableListOf()
                "C" -> {
                    val n = f.drop(2).map { it.toIntOrNull() ?: return null }
                    if (n.size < 5 || pages.isEmpty()) return null
                    val place = ControlGrid.Place(n[1], n[2], n[3], n[4])
                    if (place.columns < 1 || place.rows < 1 || place.column < 0 || place.row < 0 || place.column + place.columns > ControlGrid.COLUMNS) return null
                    pages.last().second += ControlSpot(unescape(f[1]), place, n[0])
                }
            }
        }
        return pages.map { (id, spots) -> ControlLayoutPage(id, spots) }
    }

    private fun escape(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")
    private fun unescape(s: String) = Regex("""\\(.)""").replace(s) { when (it.groupValues[1]) { "t" -> "\t"; "n" -> "\n"; else -> "\\" } }

    fun of(pages: List<ControlPage>): List<ControlLayoutPage> = pages.map { page ->
        ControlLayoutPage(page.id, page.items.zip(page.places) { item, place -> ControlSpot(item.id, place) })
    }

    fun arranged(layout: List<ControlLayoutPage>, pages: List<ControlPage>, gallery: List<ControlItem>, added: (Int) -> Pair<String, BlazeSymbol>, empty: Boolean): List<ControlPage> {
        val items = (pages.flatMap { it.items } + gallery).associateBy { it.id }
        return layout.mapIndexedNotNull { i, page ->
            val shown = page.spots.mapNotNull { spot ->
                val item = items[spot.control] ?: return@mapNotNull null
                val cells = (spot.place.columns to spot.place.rows).let { c -> if (c in item.sizes || item is ControlItem.Module) c else item.sizes.lastOrNull { it.first <= c.first && it.second <= c.second } ?: item.cells }
                (if (spot.copy == 0) item else item.twin()).also { it.id = spot.key; it.cells = cells } to spot.place.copy(columns = cells.first, rows = cells.second)
            }
            if (shown.isEmpty() && !empty) return@mapIndexedNotNull null
            val own = pages.firstOrNull { it.id == page.id }
            val (title, symbol) = own?.let { it.title to it.symbol } ?: added(i)
            ControlPage(title, symbol, shown.map { it.first }, page.id, shown.map { it.second })
        }
    }
}

internal object ControlArrangement {
    private fun ControlGrid.Place.overlaps(o: ControlGrid.Place) = column < o.column + o.columns && o.column < column + columns && row < o.row + o.rows && o.row < row + rows
    private fun ControlGrid.Place.within(o: ControlGrid.Place) = column >= o.column && row >= o.row && column + columns <= o.column + o.columns && row + rows <= o.row + o.rows

    fun inside(place: ControlGrid.Place) = place.copy(column = place.column.coerceIn(0, (ControlGrid.COLUMNS - place.columns).coerceAtLeast(0)),
        row = place.row.coerceIn(0, (ControlGrid.ROWS - place.rows).coerceAtLeast(0)))

    fun free(spots: List<ControlSpot>, columns: Int, rows: Int): ControlGrid.Place? {
        for (row in 0..ControlGrid.ROWS - rows) for (column in 0..ControlGrid.COLUMNS - columns) {
            val p = ControlGrid.Place(column, row, columns, rows)
            if (spots.none { it.place.overlaps(p) }) return p
        }
        return null
    }

    fun put(spots: List<ControlSpot>, spot: ControlSpot): List<ControlSpot>? {
        val to = inside(spot.place)
        val from = spots.firstOrNull { it.key == spot.key }?.place
        val others = spots.filter { it.key != spot.key }
        val (inWay, staying) = others.partition { it.place.overlaps(to) }
        val found = if (inWay.isEmpty()) emptyMap() else give(inWay.sortedWith(compareBy({ -it.place.columns * it.place.rows }, { it.place.row }, { it.place.column })),
            staying.map { it.place } + to, from, to) ?: return null
        val next = spots.map { s -> if (s.key == spot.key) spot.copy(place = to) else found[s.key]?.let { s.copy(place = it) } ?: s }
        return if (from == null) next + spot.copy(place = to) else next
    }

    fun spill(spots: List<ControlSpot>, spot: ControlSpot): Pair<List<ControlSpot>, List<ControlSpot>> {
        val to = inside(spot.place)
        val (inWay, staying) = spots.filter { it.key != spot.key }.partition { it.place.overlaps(to) }
        val stay = (staying + spot.copy(place = to)).toMutableList(); val go = mutableListOf<ControlSpot>()
        for (s in inWay.sortedWith(compareBy({ it.place.row }, { it.place.column }))) {
            val here = free(stay, s.place.columns, s.place.rows)
            if (here != null) stay += s.copy(place = here)
            else go += s.copy(place = free(go, s.place.columns, s.place.rows) ?: s.place)
        }
        return stay to go
    }

    private fun give(inWay: List<ControlSpot>, taken: List<ControlGrid.Place>, from: ControlGrid.Place?, to: ControlGrid.Place): Map<String, ControlGrid.Place>? {
        val beside = from != null && max(abs(to.column - from.column), abs(to.row - from.row)) <= 2
        fun cost(old: ControlGrid.Place, new: ControlGrid.Place): Double {
            val x = new.column - old.column; val y = new.row - old.row
            val order = when { y == 0 && x > 0 -> 0; x == 0 && y > 0 -> 1; y == 0 -> 2; x == 0 -> 3; y > 0 -> if (x > 0) 4 else 5; else -> if (x > 0) 7 else 6 }
            return hypot(x.toDouble(), y.toDouble()) - (if (beside && new.within(from)) SWAP else 0.0) + order * 0.01
        }
        fun places(old: ControlGrid.Place, taken: List<ControlGrid.Place>): List<ControlGrid.Place> =
            (0..ControlGrid.ROWS - old.rows).flatMap { row -> (0..ControlGrid.COLUMNS - old.columns).map { old.copy(column = it, row = row) } }
                .filter { p -> taken.none { it.overlaps(p) } }.sortedBy { cost(old, it) }

        var best = Double.MAX_VALUE
        var found: Map<String, ControlGrid.Place>? = null
        val width = if (inWay.size <= 4) 7 else 1
        fun search(i: Int, taken: List<ControlGrid.Place>, so: Map<String, ControlGrid.Place>, sum: Double) {
            if (sum - (inWay.size - i) * SWAP >= best) return
            if (i == inWay.size) { best = sum; found = so; return }
            val s = inWay[i]
            for (p in places(s.place, taken).take(width)) search(i + 1, taken + p, so + (s.key to p), sum + cost(s.place, p))
        }
        search(0, taken, emptyMap(), 0.0)
        return found
    }

    private const val SWAP = 1.5
}
