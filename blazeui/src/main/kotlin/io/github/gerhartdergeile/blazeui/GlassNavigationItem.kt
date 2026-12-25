package io.github.gerhartdergeile.blazeui

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.platform.InspectorInfo

@Stable
internal class GlassNavigationItem {
    var title by mutableStateOf<String?>(null)
    var subtitle by mutableStateOf<String?>(null)
    var toolbar by mutableStateOf<(BlazeToolbarScope.() -> Unit)?>(null)
    var titleDisplayMode by mutableStateOf<BlazeNavigationBarTitleDisplayMode?>(null)
    var search by mutableStateOf<BlazeSearchState?>(null)
    var searchPrompt by mutableStateOf<String?>(null)
    var searchFocus by mutableStateOf<SearchFocusBinding?>(null)
    var searchScopes by mutableStateOf<SearchScopesBinding?>(null)
    var searchSuggestions by mutableStateOf<SearchSuggestionsBinding?>(null)
    var searchSuggestionsVisibility by mutableStateOf<SearchSuggestionsVisibilityBinding?>(null)
    var transition by mutableStateOf<BlazeNavigationTransition?>(null)
    var editMode by mutableStateOf<BlazeEditModeState?>(null)
    var titleMenu by mutableStateOf<(BlazeActionsScope.() -> Unit)?>(null)
    var ownedSearchState: BlazeSearchState? = null
    var scrollDetents: ScrollDetents? = null
    var scrollDetentsInitialOpen: Boolean? = null

    private val owners = HashMap<NavigationItemField, Any>()

    fun set(owner: Any, field: NavigationItemField, value: Any?, extra: Any?) {
        owners[field] = owner
        @Suppress("UNCHECKED_CAST")
        when (field) {
            NavigationItemField.Title -> title = value as String
            NavigationItemField.Subtitle -> subtitle = value as String
            NavigationItemField.Toolbar -> toolbar = value as BlazeToolbarScope.() -> Unit
            NavigationItemField.TitleDisplayMode -> titleDisplayMode = value as BlazeNavigationBarTitleDisplayMode
            NavigationItemField.Search -> { search = value as BlazeSearchState; searchPrompt = extra as String }
            NavigationItemField.SearchFocus -> searchFocus = value as SearchFocusBinding
            NavigationItemField.SearchScopes -> searchScopes = value as SearchScopesBinding
            NavigationItemField.SearchSuggestions -> searchSuggestions = value as SearchSuggestionsBinding
            NavigationItemField.SearchSuggestionsVisibility -> searchSuggestionsVisibility = value as SearchSuggestionsVisibilityBinding
            NavigationItemField.Transition -> transition = value as BlazeNavigationTransition
            NavigationItemField.EditMode -> editMode = value as BlazeEditModeState
            @Suppress("UNCHECKED_CAST") NavigationItemField.TitleMenu -> titleMenu = value as BlazeActionsScope.() -> Unit
        }
    }

    fun clear(owner: Any, field: NavigationItemField) {
        if (owners[field] !== owner) return
        owners.remove(field)
        when (field) {
            NavigationItemField.Title -> title = null
            NavigationItemField.Subtitle -> subtitle = null
            NavigationItemField.Toolbar -> toolbar = null
            NavigationItemField.TitleDisplayMode -> Unit
            NavigationItemField.Search -> { search = null; searchPrompt = null }
            NavigationItemField.SearchFocus -> searchFocus = null
            NavigationItemField.SearchScopes -> searchScopes = null
            NavigationItemField.SearchSuggestions -> searchSuggestions = null
            NavigationItemField.SearchSuggestionsVisibility -> searchSuggestionsVisibility = null
            NavigationItemField.Transition -> transition = null
            NavigationItemField.EditMode -> editMode = null
            NavigationItemField.TitleMenu -> titleMenu = null
        }
    }
}

internal enum class NavigationItemField { Title, Subtitle, Toolbar, TitleDisplayMode, Search, SearchFocus, SearchScopes, SearchSuggestions, SearchSuggestionsVisibility, Transition, EditMode, TitleMenu }

internal val LocalGlassNavigationItem = compositionLocalOf<GlassNavigationItem?> { null }

/**
 * The title of the page this modifier sits on, shown in the bar of the [BlazeNavigationStack] around it (and, by
 * default, as the large title), like SwiftUI's `.navigationTitle(_)`. Put it on the page's outermost view:
 *
 * ```
 * BlazeNavigationStack {
 *     BlazeList(Modifier.navigationTitle("Notes")) { … }
 * }
 * ```
 *
 * Outside a navigation stack it does nothing, as in SwiftUI.
 */
fun Modifier.navigationTitle(title: String): Modifier =
    this then NavigationItemElement(NavigationItemField.Title, title)

/** The line under the page's title, like SwiftUI's `.navigationSubtitle(_)` (iOS 26). See [navigationTitle]. */
fun Modifier.navigationSubtitle(subtitle: String): Modifier =
    this then NavigationItemElement(NavigationItemField.Subtitle, subtitle)

/**
 * Large or inline title for this page, like SwiftUI's `.navigationBarTitleDisplayMode(_)`. Without it the root page
 * shows the large title and a pushed page takes the mode of the root page
 * ([BlazeNavigationBarTitleDisplayMode.Automatic]).
 */
fun Modifier.navigationBarTitleDisplayMode(mode: BlazeNavigationBarTitleDisplayMode): Modifier =
    this then NavigationItemElement(NavigationItemField.TitleDisplayMode, mode)

/**
 * The page's bar buttons, like SwiftUI's `.toolbar { … }` on the page's view: [BlazeToolbarScope.ToolbarItem],
 * [BlazeToolbarScope.ToolbarItemGroup], [BlazeToolbarScope.ToolbarSpacer] and the rest of [BlazeToolbarScope]. On a
 * pushed page they come after the back button, which the stack adds by itself.
 *
 * ```
 * Column(Modifier.blazeVerticalScroll(rememberScrollState())
 *     .navigationTitle(note.title)
 *     .toolbar {
 *         ToolbarItem(BlazeToolbarItemPlacement.TopBarTrailing) { Button("Favorite", BlazeSymbol.Star) { … } }
 *     }) { … }
 * ```
 */
fun Modifier.toolbar(content: BlazeToolbarScope.() -> Unit): Modifier =
    this then NavigationItemElement(NavigationItemField.Toolbar, content)

/**
 * Menu rows for this page's inline title, like SwiftUI's `.toolbarTitleMenu { … }` (iOS 16): the inline title gets the
 * iOS `chevron.down.circle.fill` chip and a tap on the whole title opens the rows as a glass menu, written as in
 * [BlazeActionsScope] (`Button` with role/symbol, `Picker`), exactly like a [BlazeMenu]'s rows. Put it on the page's
 * outermost view, with [navigationTitle]:
 *
 * ```
 * BlazeList(Modifier.navigationTitle("My Title")
 *     .toolbarTitleMenu {
 *         Button("Red") { … }
 *         Button("Blue") { … }
 *     }) { … }
 * ```
 *
 * Outside a navigation stack it does nothing, as in SwiftUI.
 */
fun Modifier.toolbarTitleMenu(content: BlazeActionsScope.() -> Unit): Modifier =
    this then NavigationItemElement(NavigationItemField.TitleMenu, content)

/**
 * A search field for this page, like SwiftUI's `.searchable(text:prompt)`: the bar gets the search button, the field
 * and its keyboard behaviour. [state] holds the text (`rememberBlazeSearchState`, read `state.text`).
 */
fun Modifier.searchable(state: BlazeSearchState, prompt: String = "Search"): Modifier =
    this then NavigationItemElement(NavigationItemField.Search, state, prompt)

/**
 * A search field for this page bound directly to [text] and [onTextChange], like SwiftUI's
 * `.searchable(text: $searchText, prompt: "...")`, without creating a [BlazeSearchState] by hand.
 */
fun Modifier.searchable(
    text: String,
    onTextChange: (String) -> Unit,
    prompt: String = "Search",
): Modifier = boundSearchable(text, onTextChange, prompt, null)

/**
 * Like the bound [searchable] overload, plus a distinct [onSearchSubmit] event when the user submits a nonempty
 * query with the Search key or by selecting an offered completion while editing. The event delivers the current query without trimming, even on repeated submissions of the same query.
 * It is independent of text updates and ordinary [Modifier.onSubmit] actions on text fields.
 */
fun Modifier.searchable(
    text: String,
    onTextChange: (String) -> Unit,
    prompt: String = "Search",
    onSearchSubmit: (String) -> Unit,
): Modifier = boundSearchable(text, onTextChange, prompt, onSearchSubmit)

private fun Modifier.boundSearchable(
    text: String,
    onTextChange: (String) -> Unit,
    prompt: String,
    onSearchSubmit: ((String) -> Unit)?,
): Modifier = composed {
    val item = LocalGlassNavigationItem.current
    val fallback = rememberBlazeSearchState()
    val state = remember(item) {
        item?.let { it.ownedSearchState ?: BlazeSearchState().also { s -> it.ownedSearchState = s } } ?: fallback
    }
    val currentOnTextChange = androidx.compose.runtime.rememberUpdatedState(onTextChange)
    val currentSubmit = androidx.compose.runtime.rememberUpdatedState(onSearchSubmit)
    state.onSearchSubmit = if (onSearchSubmit == null) null else { query -> currentSubmit.value?.invoke(query) }
    var lastSyncedText by remember(state) { mutableStateOf(state.text) }
    state.onTextChanged = { newText ->
        lastSyncedText = newText
        currentOnTextChange.value(newText)
    }
    if (text != lastSyncedText) {
        lastSyncedText = text
        state.text = text
    }
    this.searchable(state, prompt)
}

/**
 * Binds the keyboard focus of this page's search field, like SwiftUI's `.searchFocused($focused)`: set [state] to true
 * from anywhere and the search opens with the field focused and the keyboard up; it reads back true while the field is
 * edited and false when the editing ends (search key, system back, or cleared by hand — the search itself stays open
 * then). Put it on the same view as [searchable], as in SwiftUI:
 *
 * ```
 * val searchFocused = rememberBlazeFocusState<Boolean>()
 * BlazeList(Modifier.searchable(query, { query = it }).searchFocused(searchFocused)) { … }
 * ```
 *
 * Outside a [BlazeNavigationStack] (or without a search on the page) it does nothing, as in SwiftUI.
 */
fun Modifier.searchFocused(state: BlazeFocusState<Boolean>): Modifier = composed {
    val binding = remember(state) { searchFocusBinding(state) }
    this.then(NavigationItemElement(NavigationItemField.SearchFocus, binding))
}

/**
 * Binds the keyboard focus of this page's search field to one value of a generic focus state, like SwiftUI's
 * `.searchFocused($focus, equals)`: the value reads [equals] while the search field is edited and null when it is not;
 * setting it to [equals] focuses the field (keyboard up), setting it to null ends the editing and leaves the search
 * open. See [searchFocused] for the Bool form.
 */
fun <T> Modifier.searchFocused(state: BlazeFocusState<T>, equals: T): Modifier = composed {
    val binding = remember(state, equals) { searchFocusBinding(state, equals) }
    this.then(NavigationItemElement(NavigationItemField.SearchFocus, binding))
}

/**
 * The page's search scopes, like SwiftUI's `.searchScopes($scope)` and `.searchScopes($scope, activation)`: under the
 * search field the bar shows one segment per [BlazeSearchScopesScope.Scope] — [label] is the title, [value] the binding
 * value it selects. Choosing a segment calls [onSelectionChange] with that value; the search text stays untouched and
 * the app filters itself, as in SwiftUI. [activation] says when the bar appears; with fewer than two scopes the bar
 * never shows, as on iOS. Put it on the same view as [searchable], as in SwiftUI:
 *
 * ```
 * BlazeList(Modifier.searchable(query, { query = it })
 *     .searchScopes(scope, { scope = it }, BlazeSearchScopeActivation.OnTextEntry) {
 *         Scope("All", "all"); Scope("Favorites", "favorites")
 *     }) { … }
 * ```
 *
 * Outside a [BlazeNavigationStack] (or without a search on the page) it does nothing, as in SwiftUI.
 */
fun <T> Modifier.searchScopes(
    selection: T,
    onSelectionChange: (T) -> Unit,
    activation: BlazeSearchScopeActivation = BlazeSearchScopeActivation.Automatic,
    scopes: BlazeSearchScopesScope<T>.() -> Unit,
): Modifier = composed {
    val binding = remember { SearchScopesBinding() }
    val builder = remember { BlazeSearchScopesScope<T>() }
    builder.entries.clear()
    builder.scopes()
    val currentOnChange = androidx.compose.runtime.rememberUpdatedState(onSelectionChange)
    val entries = builder.entries.toList()
    val currentEntries = androidx.compose.runtime.rememberUpdatedState(entries)
    binding.entries = searchScopeEntries(entries)
    binding.selectedIndex = searchScopeIndexOf(entries.map { it.second }, selection)
    binding.activation = activation
    binding.onSelect = { entry -> selectSearchScopeEntry(entry, currentEntries.value, currentOnChange.value) }
    this.then(NavigationItemElement(NavigationItemField.SearchScopes, binding))
}

/**
 * The page's search suggestions, like SwiftUI's `.searchSuggestions { … }`: while the search is presented — already on
 * focus, even with empty text — the suggestion rows replace the page content; a tap on a row writes its completion into
 * the search text. Each row is a [BlazeSearchSuggestionsScope.SearchSuggestion] with the text to show and, by default,
 * the same text as its completion. Under a visible scope bar (`searchScopes`) the rows start below the bar, exactly as
 * the content does. Put it on the same view as [searchable], as in SwiftUI:
 *
 * ```
 * BlazeList(Modifier.searchable(query, { query = it })
 *     .searchSuggestions {
 *         SearchSuggestion("Groceries")
 *         SearchSuggestion("Travel ideas")
 *     }) { … }
 * ```
 *
 * Outside a [BlazeNavigationStack] (or without a search on the page) it does nothing, as in SwiftUI. The old
 * `searchable(…, suggestions)` form is deprecated at iOS and is not built here. Removing the modifier from the page
 * removes the rows with it (and removing [searchable] removes the field) — no stale snapshot of either survives.
 */
fun Modifier.searchSuggestions(content: BlazeSearchSuggestionsScope.() -> Unit): Modifier = composed {
    val binding = remember { SearchSuggestionsBinding() }
    val builder = remember { BlazeSearchSuggestionsScope() }
    builder.entries.clear()
    builder.content()
    binding.entries = builder.entries.toList()
    this.then(NavigationItemElement(NavigationItemField.SearchSuggestions, binding))
}

/**
 * Whether the page's [searchSuggestions] appear at a placement, like SwiftUI's `.searchSuggestions(_:for)`:
 * [placements] is the `SearchSuggestionsPlacement` set (one or more of [BlazeSearchSuggestionsPlacement.Menu] /
 * [BlazeSearchSuggestionsPlacement.Content]; [BlazeSearchSuggestionsPlacement.Automatic] follows the resolved
 * placement). Blaze renders the content placement: [BlazeVisibility.Hidden] for
 * [BlazeSearchSuggestionsPlacement.Content] keeps the page content while searching instead of the suggestion rows. Put
 * it on the same view as [searchable], as in SwiftUI.
 */
fun Modifier.searchSuggestions(
    visibility: BlazeVisibility,
    vararg placements: BlazeSearchSuggestionsPlacement,
): Modifier = composed {
    val binding = remember { SearchSuggestionsVisibilityBinding() }
    for (placement in placements.ifEmpty { arrayOf(BlazeSearchSuggestionsPlacement.Automatic) }) {
        when (placement) {
            BlazeSearchSuggestionsPlacement.Menu -> binding.menu = visibility
            BlazeSearchSuggestionsPlacement.Content, BlazeSearchSuggestionsPlacement.Automatic -> binding.content = visibility
        }
    }
    this.then(NavigationItemElement(NavigationItemField.SearchSuggestionsVisibility, binding))
}

/**
 * Navigation transition style for the destination page this modifier sits on, like SwiftUI's
 * `.navigationTransition(.zoom(sourceID:in))`:
 *
 * ```
 * BlazeNavigationStack(navigationDestination = { id: Int ->
 *     NoteDetail(id, Modifier.navigationTransition(BlazeNavigationTransition.zoom(id, zoom)))
 * }) { … }
 * ```
 *
 * Outside a [BlazeNavigationStack] it does nothing, as in SwiftUI.
 */
fun Modifier.navigationTransition(transition: BlazeNavigationTransition): Modifier = composed {
    val item = LocalGlassNavigationItem.current
    val owner = remember { Any() }
    if (item != null && item.transition != transition) {
        item.set(owner, NavigationItemField.Transition, transition, null)
    }
    DisposableEffect(item, owner) {
        item?.set(owner, NavigationItemField.Transition, transition, null)
        onDispose { item?.clear(owner, NavigationItemField.Transition) }
    }
    this
}

private data class NavigationItemElement(
    val field: NavigationItemField,
    val value: Any,
    val extra: Any? = null,
) : ModifierNodeElement<NavigationItemNode>() {
    override fun create() = NavigationItemNode(field, value, extra)
    override fun update(node: NavigationItemNode) = node.update(field, value, extra)
    override fun InspectorInfo.inspectableProperties() {
        name = field.name
        properties["value"] = value
    }
}

private class NavigationItemNode(
    private var field: NavigationItemField,
    private var value: Any,
    private var extra: Any?,
) : Modifier.Node(), CompositionLocalConsumerModifierNode, ObserverModifierNode {
    private var item: GlassNavigationItem? = null

    private fun bind() {
        val next = currentValueOf(LocalGlassNavigationItem)
        if (next !== item) {
            item?.clear(this, field)
            item = next
        }
        item?.set(this, field, value, extra)
    }

    override fun onAttach() = observeReads { bind() }
    override fun onObservedReadsChanged() = observeReads { bind() }

    fun update(field: NavigationItemField, value: Any, extra: Any?) {
        if (this.field != field) {
            item?.clear(this, this.field)
            this.field = field
        }
        this.value = value
        this.extra = extra
        item?.set(this, field, value, extra)
    }

    override fun onDetach() {
        item?.clear(this, field)
        item = null
    }
}
