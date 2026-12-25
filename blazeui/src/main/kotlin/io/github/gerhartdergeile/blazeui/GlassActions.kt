package io.github.gerhartdergeile.blazeui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics

/** The buttons of a menu, context menu, alert or action sheet, written as in SwiftUI's builders: */
class BlazeActionsScope internal constructor() {
    internal val actions = mutableListOf<BlazeAlertAction>()
    internal val textFields = mutableListOf<BlazeAlertTextField>()

    /**
     * SwiftUI `TextField(title, text)`: inside an alert's actions builder iOS transfers the field to the alert.
     * [BlazeAlert] draws the collected fields between the message and the buttons; other builders ignore them.
     */
    @Suppress("FunctionName")
    fun TextField(title: String, text: String, onTextChange: (String) -> Unit, modifier: Modifier = Modifier) {
        textFields += BlazeAlertTextField(title, text, onTextChange, secure = false, modifier = modifier)
    }

    /** SwiftUI `SecureField(title, text)`: like [TextField], masked; iOS transfers it the same way. */
    @Suppress("FunctionName")
    fun SecureField(title: String, text: String, onTextChange: (String) -> Unit, modifier: Modifier = Modifier) {
        textFields += BlazeAlertTextField(title, text, onTextChange, secure = true, modifier = modifier)
    }

    private var divides = false

    private fun add(action: BlazeAlertAction) { action.divided = divides && actions.isNotEmpty(); divides = false; actions += action }

    /**
     * SwiftUI `Divider` in a `Menu`: a line between the rows before and after it. Alerts and action sheets have none.
     */
    @Suppress("FunctionName")
    fun Divider() { divides = true }

    /** Adds a button with the same title, role and icon in menus, alerts and action sheets. */
    @Suppress("FunctionName")
    fun Button(
        title: String,
        role: BlazeActionRole = BlazeActionRole.Default,
        modifier: Modifier = Modifier,
        symbol: BlazeSymbol? = null,
        onClick: () -> Unit,
    ) = Button(title, role, modifier, symbol, subtitle = null, onClick = onClick)

    /**
     * SwiftUI `Button(title, systemImage:, role) { action }`. [modifier] applies to the button's row (e.g. a test tag).
     * In a menu [subtitle] is the small second line, as SwiftUI shows a second `Text` in the button's label, and a row
     * that is not [enabled] is dimmed and does nothing.
     */
    @Suppress("FunctionName")
    fun Button(
        title: String,
        role: BlazeActionRole = BlazeActionRole.Default,
        modifier: Modifier = Modifier,
        symbol: BlazeSymbol? = null,
        subtitle: String? = null,
        enabled: Boolean = true,
        onClick: () -> Unit,
    ) {
        add(BlazeAlertAction(title, modifier, role, symbol, if (enabled) onClick else ({})).also { it.subtitle = subtitle; it.enabled = enabled })
    }

    /**
     * SwiftUI `ProgressView(title)` as a menu's row: a spinner in the symbols' column and the dimmed [title], for rows that
     * are still being loaded, as "Loading…" below the iPhone's Wi-Fi networks. It does nothing when tapped. An alert or
     * action sheet shows only the title.
     */
    @Suppress("FunctionName")
    fun ProgressView(title: String) {
        add(BlazeAlertAction(title, Modifier, BlazeActionRole.Default, null) {}.also { it.loading = true; it.enabled = false })
    }

    /** Inline menu picker without option symbols. */
    @Suppress("FunctionName")
    fun <T> Picker(
        title: String,
        selection: T,
        onSelectionChange: (T) -> Unit,
        options: List<T>,
        label: (T) -> String = { it.toString() },
    ) = Picker(title, selection, onSelectionChange, options, symbol = { null }, label = label)

    /**
     * SwiftUI `Picker(title, selection) { ForEach(options) { Text(…) } }` inside a `Menu`: one row per option, written
     * with [label]; the chosen one carries the checkmark before its text, and choosing a row calls [onSelectionChange]
     * with its option. [title] names the picker in code only, as in SwiftUI, where an inline picker in a menu shows no
     * title.
     *
     * ```
     * Menu("Sort", BlazeSymbol.ArrowUpArrowDown) {
     *     Picker("Sort", sortOrder, { sortOrder = it }, SortOrder.entries) { it.title }
     * }
     * ```
     *
     * With [symbol] every option shows one between checkmark and text, as the iPhone's list of Wi-Fi networks.
     */
    @Suppress("FunctionName")
    fun <T> Picker(
        title: String,
        selection: T,
        onSelectionChange: (T) -> Unit,
        options: List<T>,
        symbol: (T) -> BlazeSymbol?,
        label: (T) -> String = { it.toString() },
    ) {
        options.forEach { option ->
            val chosen = option == selection
            add(BlazeAlertAction(label(option), Modifier.semantics { selected = chosen }, BlazeActionRole.Default,
                symbol(option)) { onSelectionChange(option) }.also { it.picker = chosen })
        }
    }
}

internal fun actionsOf(content: BlazeActionsScope.() -> Unit): List<BlazeAlertAction> = BlazeActionsScope().apply(content).actions

internal fun actionsScopeOf(content: BlazeActionsScope.() -> Unit): BlazeActionsScope = BlazeActionsScope().apply(content)

/**
 * SwiftUI `.alert(title, isPresented) { buttons } message: { Text(message) }`. See the list form of [BlazeAlert] for
 * layout, motion and touch.
 */
@Composable
fun BlazeAlert(presented: Boolean, onDismiss: () -> Unit, title: String, message: String = "", modifier: Modifier = Modifier,
    actions: BlazeActionsScope.() -> Unit) {
    val scope = actionsScopeOf(actions)
    BlazeAlert(presented, onDismiss, title, message, alertActions(scope.actions), modifier, textFields = scope.textFields)
}

/**
 * SwiftUI `.confirmationDialog(title, isPresented) { buttons } message: { Text(message) }` on a button that carries
 * [blazeAnchor] with [anchor]. See the list form of [BlazeActionSheet].
 */
@Composable
fun BlazeActionSheet(presented: Boolean, onDismiss: () -> Unit, anchor: BlazeAnchor, title: String? = null,
    message: String? = null, modifier: Modifier = Modifier, actions: BlazeActionsScope.() -> Unit) =
    BlazeActionSheet(presented, onDismiss, anchor, actionsOf(actions), modifier, title = title, message = message)

/**
 * SwiftUI `Menu { buttons } label: { label }`. The button that opens it carries [blazeMenuButton] with [anchor];
 * [label] repeats that button's label, which cross-fades with the list. See the list form of [BlazeMenu].
 */
@Composable
fun BlazeMenu(expanded: Boolean, onDismiss: () -> Unit, anchor: BlazeAnchor, label: @Composable () -> Unit,
    modifier: Modifier = Modifier, actions: BlazeActionsScope.() -> Unit) {
    val list = actionsOf(actions)
    CompositionLocalProvider(LocalMenuActions provides { list.getOrNull(it) }) {
        BlazeMenu(expanded, onDismiss, anchor, list.map { it.title }, { list[it].onClick() }, modifier,
            itemModifier = { list[it].modifier }, itemRole = { list[it].role }, itemSymbol = { list[it].symbol }, label = label)
    }
}

/**
 * SwiftUI `.contextMenu { buttons }` for an element with [contextMenu]; [preview] draws that element. See the list form
 * of [BlazeContextMenu].
 */
@Composable
fun BlazeContextMenu(state: BlazeContextMenuState, preview: @Composable () -> Unit, modifier: Modifier = Modifier,
    actions: BlazeActionsScope.() -> Unit) {
    val list = actionsOf(actions)
    CompositionLocalProvider(LocalMenuActions provides { list.getOrNull(it) }) {
        BlazeContextMenu(state, list.map { it.title }, { list[it].onClick() }, modifier,
            itemModifier = { list[it].modifier }, itemRole = { list[it].role }, itemSymbol = { list[it].symbol }, preview = preview)
    }
}

/** Visibility of a confirmation dialog's title, as SwiftUI's `Visibility`. */
enum class BlazeVisibility { Automatic, Visible, Hidden }

internal fun confirmationDialogTitle(title: String, visibility: BlazeVisibility): String? =
    if (visibility == BlazeVisibility.Visible) title else null

internal fun alertActions(declared: List<BlazeAlertAction>): List<BlazeAlertAction> =
    declared.ifEmpty { listOf(BlazeAlertAction("OK") {}) }

/**
 * SwiftUI `Menu { buttons } label: { label }`: shows [label]; a tap opens the glass menu, into which the label melts.
 * A tap beside it or the back gesture closes it. Rows show titles only (roles are not drawn yet). Needs a [BlazeUI]
 * host around it.
 */
@Composable
fun BlazeMenu(label: @Composable () -> Unit, modifier: Modifier = Modifier, actions: BlazeActionsScope.() -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val anchor = rememberBlazeAnchor()
    var labelWidth by remember { mutableStateOf(Constraints.Infinity) }
    Box(modifier.blazeMenuButton(anchor) { expanded = true }.onSizeChanged { labelWidth = it.width }) {
        CompositionLocalProvider(LocalMenuButton provides anchor) { label() }
    }
    HostedPresentation {
        GlassBackHandler(expanded) { expanded = false }
        BlazeMenu(expanded, { expanded = false }, anchor, {
            Box(Modifier.layout { measurable, constraints ->
                val p = measurable.measure(constraints.copy(minWidth = 0, maxWidth = minOf(constraints.maxWidth, labelWidth)))
                layout(p.width, p.height) { p.place(0, 0) }
            }) { CompositionLocalProvider(LocalMenuLabelCopy provides (anchor.glass != null)) { label() } }
        }, actions = actions)
    }
}

/**
 * SwiftUI `.contextMenu { buttons }`: a long press on this element lifts it, the screen dims and the glass menu grows
 * from behind it; the lifted element is this element's own drawing. Rows show titles only (roles are not drawn yet).
 * Needs a [BlazeUI] host around it. [state] is only needed to see or set from outside whether the menu is open.
 */
fun Modifier.contextMenu(state: BlazeContextMenuState? = null, actions: BlazeActionsScope.() -> Unit): Modifier = composed {
    val menu = state ?: rememberBlazeContextMenuState()
    val drawing = rememberGraphicsLayer()
    var size by remember { mutableStateOf(IntSize.Zero) }
    HostedPresentation {
        GlassBackHandler(menu.expanded) { menu.expanded = false }
        BlazeContextMenu(menu, preview = {
            Box(Modifier.layout { measurable, _ ->
                val p = measurable.measure(Constraints.fixed(size.width, size.height))
                layout(size.width, size.height) { p.place(0, 0) }
            }.drawBehind { drawLayer(drawing) })
        }, actions = actions)
    }
    contextMenu(menu).onSizeChanged { size = it }.drawWithContent { recordContent(drawing); drawLayer(drawing) }
}

/**
 * SwiftUI `.popover(isPresented) { content }`: glass with a pointer at this element, open while [isPresented]. A tap
 * beside it or the back gesture calls [onDismiss]. Needs a [BlazeUI] host around it.
 *
 * ```
 * BlazeButton({ open = true }, Modifier.popover(open, { open = false }) { BlazeText("…", Modifier.padding(24.dp)) }) { … }
 * ```
 */
fun Modifier.popover(isPresented: Boolean, onDismiss: () -> Unit, content: @Composable () -> Unit): Modifier = composed {
    val anchor = rememberBlazeAnchor()
    HostedPresentation {
        GlassBackHandler(isPresented, onDismiss)
        BlazePopover(isPresented, onDismiss, anchor, content = content)
    }
    glassAnchorBounds(anchor)
}

/**
 * A tap beside it or the back gesture calls [onDismiss]; a chosen button runs, then [onDismiss]. Needs a [BlazeUI] host
 * around it.
 */
fun Modifier.confirmationDialog(title: String, isPresented: Boolean, onDismiss: () -> Unit,
    titleVisibility: BlazeVisibility = BlazeVisibility.Automatic, message: String? = null,
    actions: BlazeActionsScope.() -> Unit): Modifier = composed {
    val anchor = rememberBlazeAnchor()
    HostedPresentation {
        GlassBackHandler(isPresented, onDismiss)
        BlazeActionSheet(isPresented, onDismiss, anchor, confirmationDialogTitle(title, titleVisibility), message, actions = actions)
    }
    glassAnchorBounds(anchor)
}

/**
 * SwiftUI `.alert(title, isPresented) { buttons } message: { Text(message) }`: a glass card over the dimmed screen,
 * open while [isPresented] (one OK button when there are none, as in SwiftUI). A chosen button runs, then [onDismiss];
 * the back gesture calls [onDismiss]. Hang it on any element; it needs a [BlazeUI] host around it.
 *
 * ```
 * BlazeButton({ open = true }, Modifier.alert("Title", open, { open = false }, message = "…") {
 *     Button("Cancel", BlazeActionRole.Cancel) { … }
 *     Button("OK") { … }
 * }) { BlazeText("Alert") }
 * ```
 */
fun Modifier.alert(title: String, isPresented: Boolean, onDismiss: () -> Unit, message: String = "",
    actions: BlazeActionsScope.() -> Unit = {}): Modifier = composed {
    val presentedNow by rememberUpdatedState(isPresented)
    val onDismissNow by rememberUpdatedState(onDismiss)
    val titleNow by rememberUpdatedState(title)
    val messageNow by rememberUpdatedState(message)
    val actionsNow by rememberUpdatedState(actions)
    HostedPresentation {
        GlassBackHandler(presentedNow, onDismissNow)
        val scope = actionsScopeOf(actionsNow)
        BlazeAlert(presentedNow, onDismissNow, titleNow, messageNow, alertActions(scope.actions), textFields = scope.textFields)
    }
    Modifier
}
