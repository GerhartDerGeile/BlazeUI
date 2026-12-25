package io.github.gerhartdergeile.blazeui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier

/** Where a toolbar item goes, like SwiftUI's `ToolbarItemPlacement`. */
enum class BlazeToolbarItemPlacement {
    /** `.automatic`: in the navigation bar on iPhone the trailing side. */
    Automatic,
    /** `.topBarLeading`: before the title. */
    TopBarLeading,
    /** `.topBarTrailing`: at the bar's end. */
    TopBarTrailing,
    /** `.principal`: centred in the navigation bar, replacing the title. */
    Principal,
    /** `.bottomBar`: floating glass toolbar at the bottom of the navigation stack. */
    BottomBar,
    /** `.cancellationAction`: the button that closes a sheet without saving. */
    CancellationAction,
    /** `.confirmationAction`: the button that saves. */
    ConfirmationAction,
    /**
     * `.keyboard`: items above the keyboard while a field of the page is being edited, like SwiftUI's
     * `ToolbarItemGroup(placement: .keyboard)`.
     */
    Keyboard,
}

internal const val KEYBOARD_BAR_HEIGHT = 48f

/** Sizing of a [BlazeToolbarScope.ToolbarSpacer], like SwiftUI's `SpacerSizing`. */
enum class BlazeToolbarSpacerSizing {
    /** `.fixed`: 12 pt gap between glass platters. */
    Fixed,
    /** `.flexible`: pushes neighbouring platters apart across the available bar width. */
    Flexible,
}

/**
 * Standard system items that can be repositioned in a toolbar via [BlazeToolbarScope.DefaultToolbarItem], matching
 * SwiftUI's `ToolbarDefaultItemKind`.
 */
enum class BlazeToolbarDefaultItemKind {
    /** `.search`: places the search field or minimized search button at the given toolbar placement. */
    Search,
    /** `.sidebarToggle` (iOS 17.0): system sidebar toggle button. */
    SidebarToggle,
    /** `.title` (iOS 18.0): toolbar title item. */
    Title,
}

/** Bars targeted by toolbar minimization modifiers, matching SwiftUI's `ToolbarPlacement` on iOS. */
enum class BlazeToolbarPlacement {
    /** `.automatic`: targets the bottom bar when present, otherwise the navigation bar. */
    Automatic,
    /** `.navigationBar`: targets the top navigation bar. */
    NavigationBar,
    /** `.bottomBar`: targets the floating bottom toolbar. */
    BottomBar,
    /** `.tabBar`: targets the tab bar. */
    TabBar,
}

/** Scroll-driven toolbar minimization behavior, matching SwiftUI's `ToolbarMinimizationBehavior`. */
enum class BlazeToolbarMinimizationBehavior {
    /** `.automatic`: system default (no scroll minimization). */
    Automatic,
    /** `.onScrollDown`: minimizes targeted bars when scrolling down through content. */
    OnScrollDown,
    /** `.onScrollUp`: minimizes targeted bars when scrolling up through content. */
    OnScrollUp,
    /** `.never`: disables scroll minimization. */
    Never,
}

/**
 * Whether content safe-area padding adjusts as a toolbar minimizes, matching SwiftUI's
 * `ToolbarMinimizationSafeAreaAdjustment`.
 */
enum class BlazeToolbarMinimizationSafeAreaAdjustment {
    /** `.automatic`: system default (keeps content padding stable). */
    Automatic,
    /** `.enabled`: shrinks content padding smoothly as the bar minimizes, allowing content to reflow. */
    Enabled,
    /** `.disabled`: keeps content padding unchanged while the bar minimizes. */
    Disabled,
}

/** When a minimized toolbar restores, matching SwiftUI's `ToolbarMinimizationRestoration`. */
enum class BlazeToolbarMinimizationRestoration {
    /** `.automatic`: restores when scroll direction reverses (or upon reaching the scroll edge). */
    Automatic,
    /** `.atScrollEdge`: restores only when the scroll view returns to the scroll edge. */
    AtScrollEdge,
}

/** Alignment of the inline navigation bar title, matching SwiftUI's `ToolbarTitleAlignment`. */
enum class BlazeToolbarTitleAlignment {
    /** `.automatic`: centered when space permits between leading and trailing platters, otherwise leading-aligned. */
    Automatic,
    /** `.leading`: always leading-aligned after leading items. */
    Leading,
    /**
     * `.center`: center-aligned; if trailing items would overlap, shifts toward the leading edge only as far as needed
     * to clear them before truncating.
     */
    Center,
}

/**
 * Visibility priority of a toolbar item when horizontal bar width is constrained, matching SwiftUI's
 * `ToolbarItemVisibilityPriority`.
 *
 * Lower-priority items move into the overflow menu first; higher-priority items remain visible longest.
 */
@Immutable
class BlazeToolbarItemVisibilityPriority private constructor(internal val value: Float) : Comparable<BlazeToolbarItemVisibilityPriority> {
    override fun compareTo(other: BlazeToolbarItemVisibilityPriority): Int = value.compareTo(other.value)
    override fun equals(other: Any?): Boolean = other is BlazeToolbarItemVisibilityPriority && value == other.value
    override fun hashCode(): Int = value.hashCode()
    override fun toString(): String = when (this) {
        Low -> "BlazeToolbarItemVisibilityPriority.Low"
        Automatic -> "BlazeToolbarItemVisibilityPriority.Automatic"
        High -> "BlazeToolbarItemVisibilityPriority.High"
        else -> "BlazeToolbarItemVisibilityPriority($value)"
    }

    companion object {
        val Low: BlazeToolbarItemVisibilityPriority = BlazeToolbarItemVisibilityPriority(-100f)
        val Automatic: BlazeToolbarItemVisibilityPriority = BlazeToolbarItemVisibilityPriority(0f)
        val High: BlazeToolbarItemVisibilityPriority = BlazeToolbarItemVisibilityPriority(100f)

        /** Priority immediately lower than [other], like SwiftUI's `ToolbarItemVisibilityPriority(lowerThan)`. */
        fun lowerThan(other: BlazeToolbarItemVisibilityPriority): BlazeToolbarItemVisibilityPriority =
            BlazeToolbarItemVisibilityPriority(other.value - 1f)

        /** Priority immediately higher than [other], like SwiftUI's `ToolbarItemVisibilityPriority(higherThan)`. */
        fun higherThan(other: BlazeToolbarItemVisibilityPriority): BlazeToolbarItemVisibilityPriority =
            BlazeToolbarItemVisibilityPriority(other.value + 1f)
    }
}

/**
 * Content of [BlazeNavigationStack]'s `toolbar`, written like SwiftUI's `.toolbar { … }`:
 * [ToolbarItem], [ToolbarItemGroup], [ToolbarSpacer], [DefaultToolbarItem], and [ToolbarOverflowMenu].
 *
 * Glass platters: items and groups that follow each other on one side share one platter; [ToolbarSpacer] starts a new
 * one, 12 pt further. A platter with a `prominent` button is tinted as a whole, as `.glassProminent`. Items with
 * `sharedBackgroundVisibility = BlazeVisibility.Hidden` render without the shared glass platter and are not
 * visually grouped with neighboring platters.
 */
class BlazeToolbarScope internal constructor() {
    internal val entries = mutableListOf<Entry>()
    internal var overflowMenu: (BlazeActionsScope.() -> Unit)? = null
    internal var editModeState: BlazeEditModeState? = null
    internal var shareContext: android.content.Context? = null

    internal sealed interface Entry { val placement: BlazeToolbarItemPlacement }
    internal class Items(
        override val placement: BlazeToolbarItemPlacement,
        val buttons: List<Button>,
        var sharedBackgroundVisibility: BlazeVisibility = BlazeVisibility.Automatic,
        var hidden: Boolean = false,
        var visibilityPriority: BlazeToolbarItemVisibilityPriority? = null,
        var contentMarginsRemoved: Boolean = false,
    ) : Entry
    internal class Spacer(override val placement: BlazeToolbarItemPlacement, val sizing: BlazeToolbarSpacerSizing) : Entry
    internal class DefaultItem(
        override val placement: BlazeToolbarItemPlacement,
        val kind: BlazeToolbarDefaultItemKind,
        var sharedBackgroundVisibility: BlazeVisibility = BlazeVisibility.Automatic,
        var hidden: Boolean = false,
        var visibilityPriority: BlazeToolbarItemVisibilityPriority = BlazeToolbarItemVisibilityPriority.Automatic,
    ) : Entry
    internal class Button(
        val item: BlazeBarItem,
        val prominent: Boolean,
        val hidden: Boolean = false,
        val explicitPriority: Boolean = false,
        val flexibleSpace: Boolean = false,
    )

    /** One button or menu, like SwiftUI's `ToolbarItem(placement) { Button … }` / `{ Menu … }`. */
    fun ToolbarItem(
        placement: BlazeToolbarItemPlacement = BlazeToolbarItemPlacement.Automatic,
        sharedBackgroundVisibility: BlazeVisibility = BlazeVisibility.Automatic,
        hidden: Boolean = false,
        visibilityPriority: BlazeToolbarItemVisibilityPriority = BlazeToolbarItemVisibilityPriority.Automatic,
        contentMarginsRemoved: Boolean = false,
        content: BlazeToolbarItemScope.() -> Unit,
    ): BlazeToolbarItemHandle {
        val envEditMode = editModeState
        val envShareContext = shareContext
        val buttons = BlazeToolbarItemScope().apply { editModeState = envEditMode; shareContext = envShareContext; content() }.buttons
        require(buttons.size == 1) { "ToolbarItem holds exactly one Button or Menu; use ToolbarItemGroup for more" }
        val entry = Items(
            placement = placement,
            buttons = buttons,
            sharedBackgroundVisibility = sharedBackgroundVisibility,
            hidden = hidden,
            visibilityPriority = visibilityPriority.takeIf { it != BlazeToolbarItemVisibilityPriority.Automatic },
            contentMarginsRemoved = contentMarginsRemoved,
        )
        entries += entry
        return BlazeToolbarItemHandle(buttons[0].item, entry, null)
    }

    /** Several buttons, like SwiftUI's `ToolbarItemGroup(placement) { … }`. */
    fun ToolbarItemGroup(
        placement: BlazeToolbarItemPlacement = BlazeToolbarItemPlacement.Automatic,
        sharedBackgroundVisibility: BlazeVisibility = BlazeVisibility.Automatic,
        hidden: Boolean = false,
        visibilityPriority: BlazeToolbarItemVisibilityPriority = BlazeToolbarItemVisibilityPriority.Automatic,
        contentMarginsRemoved: Boolean = false,
        content: BlazeToolbarItemScope.() -> Unit,
    ): BlazeToolbarItemHandle {
        val envEditMode = editModeState
        val envShareContext = shareContext
        val buttons = BlazeToolbarItemScope().apply { editModeState = envEditMode; shareContext = envShareContext; content() }.buttons
        require(buttons.isNotEmpty()) { "ToolbarItemGroup needs at least one Button" }
        val entry = Items(
            placement = placement,
            buttons = buttons,
            sharedBackgroundVisibility = sharedBackgroundVisibility,
            hidden = hidden,
            visibilityPriority = visibilityPriority.takeIf { it != BlazeToolbarItemVisibilityPriority.Automatic },
            contentMarginsRemoved = contentMarginsRemoved,
        )
        entries += entry
        return BlazeToolbarItemHandle(buttons[0].item, entry, null)
    }

    /**
     * Places a standard system toolbar item (such as [BlazeToolbarDefaultItemKind.Search]) at an explicit [placement],
     * like SwiftUI's `DefaultToolbarItem(kind:placement)`.
     */
    fun DefaultToolbarItem(
        kind: BlazeToolbarDefaultItemKind,
        placement: BlazeToolbarItemPlacement = BlazeToolbarItemPlacement.Automatic,
        sharedBackgroundVisibility: BlazeVisibility = BlazeVisibility.Automatic,
        hidden: Boolean = false,
        visibilityPriority: BlazeToolbarItemVisibilityPriority = BlazeToolbarItemVisibilityPriority.Automatic,
    ): BlazeToolbarItemHandle {
        val entry = DefaultItem(placement, kind, sharedBackgroundVisibility, hidden, visibilityPriority)
        entries += entry
        return BlazeToolbarItemHandle(null, null, entry)
    }

    /** Declares explicit overflow menu actions inside a toolbar block, like SwiftUI's `ToolbarOverflowMenu { … }`. */
    fun ToolbarOverflowMenu(content: BlazeActionsScope.() -> Unit) {
        overflowMenu = content
    }

    /** Separates platters, like SwiftUI's `ToolbarSpacer(.fixed, placement)`. */
    fun ToolbarSpacer(placement: BlazeToolbarItemPlacement = BlazeToolbarItemPlacement.Automatic) {
        entries += Spacer(placement, BlazeToolbarSpacerSizing.Fixed)
    }

    /**
     * Separates platters with explicit [sizing] (`.fixed` or `.flexible`), like SwiftUI's `ToolbarSpacer(_:placement)`.
     */
    fun ToolbarSpacer(sizing: BlazeToolbarSpacerSizing, placement: BlazeToolbarItemPlacement = BlazeToolbarItemPlacement.Automatic) {
        entries += Spacer(placement, sizing)
    }
}

internal fun BlazeToolbarScope.backButton(title: String, onClick: () -> Unit) {
    ToolbarItem(BlazeToolbarItemPlacement.TopBarLeading) { Button(title, BlazeSymbol.ChevronBackward) { onClick() } }
    ToolbarSpacer(BlazeToolbarItemPlacement.TopBarLeading)
}

/**
 * Handle returned by [BlazeToolbarScope.ToolbarItem], [BlazeToolbarScope.ToolbarItemGroup], and
 * [BlazeToolbarScope.DefaultToolbarItem] to attach SwiftUI-style modifiers such as [matchedTransitionSource],
 * [sharedBackgroundVisibility], [visibilityPriority], [hidden], and [contentMarginsRemoved].
 */
class BlazeToolbarItemHandle internal constructor(
    private val item: BlazeBarItem?,
    private val entry: BlazeToolbarScope.Items?,
    private val defaultEntry: BlazeToolbarScope.DefaultItem?,
) {
    /**
     * Marks this toolbar button as the origin of a [BlazeNavigationTransition.zoom] transition, like SwiftUI's
     * `ToolbarItem { … }.matchedTransitionSource(id:in)`. A [BlazeSheet] or page with
     * `BlazeNavigationTransition.zoom(id, namespace)` grows out of this glass button and morphs back into it on
     * dismiss.
     */
    fun matchedTransitionSource(id: Any, namespace: BlazeNamespace): BlazeToolbarItemHandle {
        item?.transitionSourceId = id
        item?.transitionNamespace = namespace
        return this
    }

    /**
     * Controls whether this item or group renders on the shared glass platter, like SwiftUI's
     * `.sharedBackgroundVisibility(_)`.
     */
    fun sharedBackgroundVisibility(visibility: BlazeVisibility): BlazeToolbarItemHandle {
        entry?.sharedBackgroundVisibility = visibility
        defaultEntry?.sharedBackgroundVisibility = visibility
        return this
    }

    /** Hides this toolbar item or group when [hidden] is true, like SwiftUI's `ToolbarContent.hidden(_)`. */
    fun hidden(hidden: Boolean = true): BlazeToolbarItemHandle {
        entry?.hidden = hidden
        defaultEntry?.hidden = hidden
        return this
    }

    /**
     * Sets the visibility priority for overflow ordering when bar space is tight, like SwiftUI's
     * `ToolbarContent.visibilityPriority(_)`.
     */
    fun visibilityPriority(priority: BlazeToolbarItemVisibilityPriority): BlazeToolbarItemHandle {
        entry?.visibilityPriority = priority
        entry?.buttons?.forEach { it.item.visibilityPriority = priority }
        defaultEntry?.visibilityPriority = priority
        return this
    }

    /**
     * Removes standard internal platter margins for edge-to-edge item content, like SwiftUI's
     * `ToolbarContent.contentMarginsRemoved(_)`.
     */
    fun contentMarginsRemoved(removed: Boolean = true): BlazeToolbarItemHandle {
        entry?.contentMarginsRemoved = removed
        entry?.buttons?.forEach { it.item.contentMarginsRemoved = removed }
        return this
    }
}

/** Buttons and menus inside [BlazeToolbarScope.ToolbarItem] / [BlazeToolbarScope.ToolbarItemGroup]. */
class BlazeToolbarItemScope internal constructor() {
    internal val buttons = mutableListOf<BlazeToolbarScope.Button>()
    internal var editModeState: BlazeEditModeState? = null
    internal var shareContext: android.content.Context? = null

    /**
     * A bar button: [label] as text, or with a [symbol] (built-in or your own drawing, [BlazeSymbol]); [label] is then
     * only read out, like `.accessibilityLabel`. [prominent] as `.buttonStyle(.glassProminent)`. [role]
     * [BlazeActionRole.Confirm] makes it prominent, as SwiftUI's `role: .confirm`. [enabled] false is `.disabled(true)`:
     * the symbol turns tertiary, a prominent platter grey, and the button does not react.
     */
    fun Button(
        label: String,
        symbol: BlazeSymbol? = null,
        modifier: Modifier = Modifier,
        prominent: Boolean = false,
        hidden: Boolean = false,
        visibilityPriority: BlazeToolbarItemVisibilityPriority = BlazeToolbarItemVisibilityPriority.Automatic,
        contentMarginsRemoved: Boolean = false,
        role: BlazeActionRole = BlazeActionRole.Default,
        enabled: Boolean = true,
        action: () -> Unit,
    ) {
        val item = BlazeBarItem(label, symbol, modifier, action).apply {
            this.visibilityPriority = visibilityPriority
            this.contentMarginsRemoved = contentMarginsRemoved
            this.enabled = enabled
        }
        buttons += BlazeToolbarScope.Button(
            item = item,
            prominent = prominent || role == BlazeActionRole.Confirm,
            hidden = hidden,
            explicitPriority = visibilityPriority != BlazeToolbarItemVisibilityPriority.Automatic,
        )
    }

    /**
     * Flexible space inside an item group, like SwiftUI's `Spacer` in a `ToolbarItemGroup`: it pushes the following
     * items to the far side of the bar (in the keyboard bar, `Spacer` then `Button("Done")` puts "Done" at the
     * trailing edge, as the SwiftUI app does). It starts a new platter after it, like [BlazeToolbarScope.ToolbarSpacer]
     * with [BlazeToolbarSpacerSizing.Flexible].
     */
    fun Spacer() {
        buttons += BlazeToolbarScope.Button(
            item = BlazeBarItem("", null) {},
            prominent = false,
            flexibleSpace = true,
        )
    }

    /**
     * SwiftUI's `EditButton` in a toolbar, with no arguments: it toggles the page's edit mode from the environment
     * ([BlazeEditModeState], put on the page with `Modifier.editMode(state)`), between [BlazeEditMode.Active] and
     * [BlazeEditMode.Inactive]. The written label is only the fallback for places that cannot resolve resources (the
     * overflow menu); the bar itself shows the localized string. Without an edit mode in the environment the button is
     * disabled — it would have nothing to toggle.
     *
     * ```
     * ToolbarItem(BlazeToolbarItemPlacement.TopBarLeading) { EditButton() }
     * ```
     */
    fun EditButton() {
        val state = editModeState
        val editing = state?.isEditing == true
        val item = BlazeBarItem(
            if (editing) "Done" else "Edit",
            if (editing) BlazeSymbol.Checkmark else null,
        ) { state?.toggle() }.apply {
            this.enabled = state != null
            labelRes = if (editing) R.string.blazeui_edit_button_done else R.string.blazeui_edit_button_edit
        }
        buttons += BlazeToolbarScope.Button(item = item, prominent = editing)
    }

    /**
     * SwiftUI `ShareLink(item:subject:message)` in a toolbar: the share symbol as a bar button whose tap opens
     * Android's share sheet with [item] (see [BlazeShareLink] for the mapping). Without a stack context the button is
     * disabled, as [EditButton] is without an edit mode.
     *
     * ```
     * ToolbarItem(BlazeToolbarItemPlacement.BottomBar) { ShareLink(item = "Photo 1") }
     * ```
     */
    fun ShareLink(item: String, subject: String? = null, message: String? = null) =
        shareWith(sharePayload(listOf(item), subject, message))

    /** SwiftUI `ShareLink(item)` for a `URL` item in a toolbar; see [ShareLink] with a [String] item. */
    fun ShareLink(item: android.net.Uri, subject: String? = null, message: String? = null) =
        shareWith(sharePayload(listOf(item.toString()), subject, message))

    /** SwiftUI `ShareLink(items)` in a toolbar; each item a [String] or a [android.net.Uri]. */
    fun ShareLink(items: List<*>, subject: String? = null, message: String? = null) =
        shareWith(sharePayload(shareItemTexts(items), subject, message))

    private fun shareWith(payload: SharePayload) {
        val context = shareContext
        val item = BlazeBarItem(
            "Share…",
            BlazeSymbol.SquareAndArrowUp,
        ) { if (context != null) startShare(context, payload) }.apply {
            this.enabled = context != null
            labelRes = R.string.blazeui_share_link_default
        }
        buttons += BlazeToolbarScope.Button(item = item, prominent = false)
    }

    /**
     * A bar button that opens a glass menu, like SwiftUI's `Menu(label, systemImage) { Button … }` in a toolbar:
     * [label] as text, or with a [symbol] (then only read out). The menu opens as SwiftUI's `Menu` does (see
     * [BlazeMenu]); its rows are written as in [BlazeActionsScope], with roles and symbols.
     *
     * ```
     * ToolbarItem(BlazeToolbarItemPlacement.TopBarTrailing) {
     *     Menu("Sort", BlazeSymbol.ArrowUpArrowDown) {
     *         Button("By Date") { … }
     *         Button("By Title") { … }
     *     }
     * }
     * ```
     */
    fun Menu(
        label: String,
        symbol: BlazeSymbol? = null,
        modifier: Modifier = Modifier,
        prominent: Boolean = false,
        hidden: Boolean = false,
        visibilityPriority: BlazeToolbarItemVisibilityPriority = BlazeToolbarItemVisibilityPriority.Automatic,
        contentMarginsRemoved: Boolean = false,
        content: BlazeActionsScope.() -> Unit,
    ) {
        val item = BlazeBarItem(label, symbol, modifier) {}.apply {
            this.menu = content
            this.visibilityPriority = visibilityPriority
            this.contentMarginsRemoved = contentMarginsRemoved
        }
        buttons += BlazeToolbarScope.Button(
            item = item,
            prominent = prominent,
            hidden = hidden,
            explicitPriority = visibilityPriority != BlazeToolbarItemVisibilityPriority.Automatic,
        )
    }
}

internal sealed interface BottomBarElement {
    data class Group(val group: BlazeBarGroup) : BottomBarElement
    data object FlexibleSpace : BottomBarElement
    data class SearchSlot(val sharedBackgroundVisibility: BlazeVisibility = BlazeVisibility.Automatic) : BottomBarElement
}

internal fun List<BottomBarElement>.hasBottomToolbarContent(): Boolean = any {
    when (it) {
        is BottomBarElement.Group, is BottomBarElement.SearchSlot -> true
        BottomBarElement.FlexibleSpace -> false
    }
}

internal class GlassToolbarContent(
    val leadingGroups: List<BlazeBarGroup>,
    val principal: BlazeBarGroup?,
    val trailing: List<BlazeBarGroup>,
    val bottomBar: List<BottomBarElement>,
    val keyboardBar: List<BottomBarElement> = emptyList(),
    val searchPlacement: BlazeToolbarItemPlacement? = null,
    val searchSharedBackgroundVisibility: BlazeVisibility = BlazeVisibility.Automatic,
    val overflowMenu: (BlazeActionsScope.() -> Unit)? = null,
) {
    val leading: BlazeBarGroup? get() = leadingGroups.firstOrNull()
}

internal fun buildGlassToolbar(
    searchTrigger: BlazeBarItem? = null,
    editModeState: BlazeEditModeState? = null,
    shareContext: android.content.Context? = null,
    block: BlazeToolbarScope.() -> Unit,
): GlassToolbarContent {
    val scope = BlazeToolbarScope().apply {
        this.editModeState = editModeState
        this.shareContext = shareContext
        block()
    }
    val entries = scope.entries

    var searchPlacement: BlazeToolbarItemPlacement? = null
    var searchBgVisibility = BlazeVisibility.Automatic
    for (entry in entries) {
        if (entry is BlazeToolbarScope.DefaultItem && !entry.hidden && entry.kind == BlazeToolbarDefaultItemKind.Search) {
            searchPlacement = entry.placement
            searchBgVisibility = entry.sharedBackgroundVisibility
            break
        }
    }

    fun visibleButtons(entry: BlazeToolbarScope.Items): List<BlazeToolbarScope.Button> {
        if (entry.hidden) return emptyList()
        return entry.buttons.mapNotNull { btn ->
            if (btn.hidden) return@mapNotNull null
            if (!btn.explicitPriority && entry.visibilityPriority != null) {
                btn.item.visibilityPriority = entry.visibilityPriority!!
            }
            if (entry.contentMarginsRemoved) {
                btn.item.contentMarginsRemoved = true
            }
            btn
        }
    }

    fun platters(side: (BlazeToolbarItemPlacement) -> Boolean): List<BlazeBarGroup> {
        val result = mutableListOf<BlazeBarGroup>()
        var open = mutableListOf<BlazeToolbarScope.Button>()
        var openVisibility = BlazeVisibility.Automatic
        var openMarginsRemoved = false
        fun close() {
            if (open.isNotEmpty()) {
                result += BlazeBarGroup(
                    items = open.map { it.item },
                    prominent = open.any { it.prominent && it.item.enabled },
                    prominentDisabled = open.any { it.prominent } && open.none { it.prominent && it.item.enabled },
                    sharedBackgroundVisibility = openVisibility,
                    contentMarginsRemoved = openMarginsRemoved,
                )
            }
            open = mutableListOf()
            openVisibility = BlazeVisibility.Automatic
            openMarginsRemoved = false
        }
        fun addWithAttrs(buttons: List<BlazeToolbarScope.Button>, vis: BlazeVisibility, marginsRemoved: Boolean) {
            if (buttons.isEmpty()) return
            val isHiddenBg = vis == BlazeVisibility.Hidden
            val openHiddenBg = openVisibility == BlazeVisibility.Hidden
            if (open.isNotEmpty() && (isHiddenBg || openHiddenBg || marginsRemoved != openMarginsRemoved)) {
                close()
            }
            openVisibility = vis
            openMarginsRemoved = marginsRemoved
            open += buttons
            if (isHiddenBg) close()
        }
        for (entry in entries) if (side(entry.placement)) when (entry) {
            is BlazeToolbarScope.Items -> {
                var segment = mutableListOf<BlazeToolbarScope.Button>()
                fun flushSegment() {
                    if (segment.isNotEmpty()) {
                        addWithAttrs(segment.toList(), entry.sharedBackgroundVisibility, entry.contentMarginsRemoved)
                        segment = mutableListOf()
                    }
                }
                for (btn in visibleButtons(entry)) {
                    if (btn.flexibleSpace) { flushSegment(); close() } else segment += btn
                }
                flushSegment()
            }
            is BlazeToolbarScope.DefaultItem -> if (!entry.hidden && entry.kind == BlazeToolbarDefaultItemKind.Search && searchTrigger != null) {
                searchTrigger.visibilityPriority = entry.visibilityPriority
                addWithAttrs(
                    listOf(BlazeToolbarScope.Button(searchTrigger, prominent = false)),
                    entry.sharedBackgroundVisibility,
                    marginsRemoved = false,
                )
            }
            is BlazeToolbarScope.Spacer -> close()
        }
        close()
        return result
    }

    fun barElements(placement: BlazeToolbarItemPlacement, allowSearchSlot: Boolean): List<BottomBarElement> {
        val result = mutableListOf<BottomBarElement>()
        var open = mutableListOf<BlazeToolbarScope.Button>()
        var openVisibility = BlazeVisibility.Automatic
        var openMarginsRemoved = false
        fun close() {
            if (open.isNotEmpty()) {
                result += BottomBarElement.Group(
                    BlazeBarGroup(
                        items = open.map { it.item },
                        prominent = open.any { it.prominent && it.item.enabled },
                        prominentDisabled = open.any { it.prominent } && open.none { it.prominent && it.item.enabled },
                        sharedBackgroundVisibility = openVisibility,
                        contentMarginsRemoved = openMarginsRemoved,
                    )
                )
            }
            open = mutableListOf()
            openVisibility = BlazeVisibility.Automatic
            openMarginsRemoved = false
        }
        for (entry in entries) if (entry.placement == placement) when (entry) {
            is BlazeToolbarScope.Items -> {
                val segments = mutableListOf<List<BlazeToolbarScope.Button>>()
                var segment = mutableListOf<BlazeToolbarScope.Button>()
                var flexAt = mutableListOf<Int>()
                for (btn in visibleButtons(entry)) {
                    if (btn.flexibleSpace) {
                        segments += segment; segment = mutableListOf(); flexAt += segments.size - 1
                    } else segment += btn
                }
                segments += segment
                segments.forEachIndexed { index, btns ->
                    if (index > 0 && flexAt.contains(index - 1)) {
                        close()
                        if (result.lastOrNull() != BottomBarElement.FlexibleSpace) result += BottomBarElement.FlexibleSpace
                    }
                    if (btns.isNotEmpty()) {
                        val isHiddenBg = entry.sharedBackgroundVisibility == BlazeVisibility.Hidden
                        val openHiddenBg = openVisibility == BlazeVisibility.Hidden
                        if (open.isNotEmpty() && (isHiddenBg || openHiddenBg || entry.contentMarginsRemoved != openMarginsRemoved)) {
                            close()
                        }
                        openVisibility = entry.sharedBackgroundVisibility
                        openMarginsRemoved = entry.contentMarginsRemoved
                        open += btns
                        if (isHiddenBg) close()
                    }
                }
            }
            is BlazeToolbarScope.DefaultItem -> if (allowSearchSlot && !entry.hidden && entry.kind == BlazeToolbarDefaultItemKind.Search) {
                close()
                result += BottomBarElement.SearchSlot(entry.sharedBackgroundVisibility)
            }
            is BlazeToolbarScope.Spacer -> {
                close()
                if (entry.sizing == BlazeToolbarSpacerSizing.Flexible && result.lastOrNull() != BottomBarElement.FlexibleSpace) {
                    result += BottomBarElement.FlexibleSpace
                }
            }
        }
        close()
        return result
    }

    val leading = platters { it == BlazeToolbarItemPlacement.TopBarLeading || it == BlazeToolbarItemPlacement.CancellationAction }
    val principal = platters { it == BlazeToolbarItemPlacement.Principal }.firstOrNull()
    val trailing = platters { it == BlazeToolbarItemPlacement.TopBarTrailing || it == BlazeToolbarItemPlacement.Automatic ||
        it == BlazeToolbarItemPlacement.ConfirmationAction }
    return GlassToolbarContent(
        leadingGroups = leading,
        principal = principal,
        trailing = trailing,
        bottomBar = barElements(BlazeToolbarItemPlacement.BottomBar, allowSearchSlot = true),
        keyboardBar = barElements(BlazeToolbarItemPlacement.Keyboard, allowSearchSlot = false),
        searchPlacement = searchPlacement,
        searchSharedBackgroundVisibility = searchBgVisibility,
        overflowMenu = scope.overflowMenu,
    )
}
