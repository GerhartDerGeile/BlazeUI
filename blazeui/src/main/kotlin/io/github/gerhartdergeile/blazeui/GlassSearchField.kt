package io.github.gerhartdergeile.blazeui

import android.os.SystemClock
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.hypot
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

private const val FIELD_HEIGHT = 48f
private const val FIELD_MARGIN = 28f
private const val FOCUSED_MARGIN = 8f
private const val FOCUSED_GAP = 12f
private const val KEYBOARD_GAP = 10f

internal const val FLOATING_SEARCH_ROOM = FIELD_HEIGHT + 2 * KEYBOARD_GAP

internal fun floatingSearchRestBottomMargin(tabClearance: Float, systemButtons: Float): Float =
    maxOf(FIELD_MARGIN + systemButtons, tabClearance)

internal fun floatingSearchSuggestionsBottomPadding(bottomClearance: Float, tabClearance: Float, imeShown: Boolean,
    systemButtons: Float = 0f): Float {
    val existingPadding = FLOATING_SEARCH_ROOM + bottomClearance
    return if (imeShown) existingPadding else maxOf(existingPadding,
        floatingSearchRestBottomMargin(tabClearance, systemButtons) + FIELD_HEIGHT + KEYBOARD_GAP)
}
private const val GLYPH_X = 22.67f
private const val CLOSE_START_SCALE = 1.2f
private const val CLOSE_BLUR = 10f
private const val CLEAR_CENTER = 23.9f
private const val CLEAR_DISC = 18.2f
private const val CLEAR_ARM = 2.5f
private const val CLEAR_STROKE_BOLD = 1.7f
private const val CLEAR_STROKE = 1.3f
private const val CLEAR_ROOM = 40f
private const val CLEAR_FADE_MS = 100
private val CURSOR = Color(66, 107, 242)
private const val FOCUS_DAMPING = 0.94f
private const val FOCUS_STIFFNESS = 691.7f
internal const val MINIMIZED_SEARCH_SIZE = BAR_PLATTER_HEIGHT

/**
 * SwiftUI `SearchToolbarBehavior`: controls whether an inactive search field collapses into a compact circular glass
 * button.
 */
enum class BlazeSearchToolbarBehavior {
    /** `.automatic`: full-width floating glass search field. */
    Automatic,
    /** `.minimize`: compact 44 pt circular glass magnifying-glass button while inactive; expands smoothly on tap. */
    Minimize,
}

internal fun isSearchMinimized(behavior: BlazeSearchToolbarBehavior, focused: Boolean, text: String): Boolean =
    behavior == BlazeSearchToolbarBehavior.Minimize && !focused && text.isEmpty()

/** Text and focus of one [BlazeSearchField]. */
@Stable
class BlazeSearchState {
    var text by mutableStateOf("")
    internal var onTextChanged: ((String) -> Unit)? = null
    /**
     * Optional event for an accepted, nonempty search submission, even if [text] did not change.
     * Receives the exact query (including spaces). Query edits, clear, close and focus changes do not submit.
     * A keyboard Search ends editing. Selecting an offered completion while editing submits its value and keeps
     * editing; once the keyboard has gone, it only fills in the text.
     * The search stays open. This callback is not part of saved state.
     */
    var onSearchSubmit: ((String) -> Unit)? = null

    private var pendingSuggestionRefocus: String? = null
    internal var suggestionReofferRequest by mutableIntStateOf(0)
        private set
    internal fun recoverSuggestionsOnTap() {
        val expected = pendingSuggestionRefocus
        pendingSuggestionRefocus = null
        if (focused && expected != null && text == expected) suggestionReofferRequest++
    }

    internal fun submitSearch(endEditing: () -> Unit) {
        if (!focused && !editing) return
        val query = text
        val handler = onSearchSubmit.takeIf { focused && editing && query.isNotEmpty() }
        if (focused && editing && query.isNotEmpty()) pendingSuggestionRefocus = query
        editing = false
        endEditing()
        handler?.invoke(query)
    }

    internal fun selectSearchCompletion(value: String) {
        if (!focused) return
        pendingSuggestionRefocus = null
        val session = closeRequest
        val wasEditing = editing
        updateText(value)
        if (focused && closeRequest == session && wasEditing && editing && value.isNotEmpty() && text == value) {
            onSearchSubmit?.invoke(value)
        }
    }

    internal fun updateText(value: String) {
        if (text != value) {
            pendingSuggestionRefocus = null
            text = value
            onTextChanged?.invoke(value)
        }
    }
    /** The search is open: the close button shows. Stays true when only the keyboard goes away. */
    var focused by mutableStateOf(false)
    internal var editing by mutableStateOf(false)
    internal var move = Animatable(0f)
        private set
    internal var edit = Animatable(0f)
        private set
    internal var closeRequest by mutableIntStateOf(0)
        private set
    /** Closes the search and empties it. The mounted editor drops its own focus. */
    fun close() {
        pendingSuggestionRefocus = null
        if (focused || editing) {
            closeRequest++
            closing = true
        }
        focused = false
        editing = false
        updateText("")
    }
    internal var closing by mutableStateOf(false)
        private set
    internal suspend fun finishClosing() {
        if (!closing) return
        snapshotFlow { focused || move.value == 0f }.first { it }
        repeat(2) { withFrameNanos { } }
        closing = false
    }
    internal val takesInput: Boolean get() = focused || !closing
    /** 0 at rest, 1 focused; drives what moves with the field (e.g. the list that fills the hidden bar's room). */
    val progress: Float get() = move.value

    internal companion object {
        val Saver: Saver<BlazeSearchState, Any> = listSaver(
            save = { listOf(it.text, it.focused, it.editing) },
            restore = { saved ->
                BlazeSearchState().apply {
                    text = saved[0] as String
                    focused = saved[1] as Boolean
                    editing = saved[2] as Boolean
                    move = Animatable(if (focused) 1f else 0f)
                    edit = Animatable(if (editing) 1f else 0f)
                }
            },
        )
    }
}

internal fun synchronizeSearchEditor(value: TextFieldValue, text: String): TextFieldValue {
    if (value.text == text) return value
    val start = safeExternalTextCaret(text, value.selection.start)
    val end = safeExternalTextCaret(text, value.selection.end)
    return value.copy(text = text, selection = TextRange(start, end), composition = null)
}

@Composable
private fun rememberSearchEditor(state: BlazeSearchState): androidx.compose.runtime.MutableState<TextFieldValue> {
    val editor = remember(state) { mutableStateOf(TextFieldValue(state.text)) }
    if (editor.value.text != state.text) editor.value = synchronizeSearchEditor(editor.value, state.text)
    return editor
}

internal fun BlazeSearchState.applyEditorValue(editor: androidx.compose.runtime.MutableState<TextFieldValue>, value: TextFieldValue) {
    if (!takesInput) return
    val changed = editor.value.text != value.text
    editor.value = value
    if (changed) updateText(value.text)
}

@Composable
fun rememberBlazeSearchState(): BlazeSearchState =
    rememberSaveable(saver = BlazeSearchState.Saver) { BlazeSearchState() }

internal enum class SearchFocusExternal { Focused, Cleared, OtherField }

internal class SearchFocusBinding(
    private val source: Any,
    private val external: () -> SearchFocusExternal,
    private val reportEditing: (Boolean) -> Unit,
) {
    override fun equals(other: Any?): Boolean = other is SearchFocusBinding && other.source == source
    override fun hashCode(): Int = source.hashCode()

    fun isExternallyFocused(): Boolean = external() == SearchFocusExternal.Focused

    fun reportFrom(search: BlazeSearchState) = reportEditing(search.editing)

    fun applyTo(search: BlazeSearchState): Boolean = applySearchFocus(search, external())
}

internal class SearchFocusSync(private val search: BlazeSearchState, private val binding: SearchFocusBinding) {
    private var known: Boolean? = null
    private var handledClose = search.closeRequest

    fun receive(): Boolean {
        val external = binding.isExternallyFocused()
        val changed = external != known
        val closed = handledClose != search.closeRequest
        known = external
        handledClose = search.closeRequest
        if (closed && !search.focused && !(changed && external)) {
            report()
            return false
        }
        return changed && binding.applyTo(search)
    }

    fun report() {
        binding.reportFrom(search)
        known = binding.isExternallyFocused()
    }
}

private const val LEAVING_KEYBOARD_MS = 1000L

internal class SearchKeyboardWatch(
    private val nowMs: () -> Long = SystemClock::uptimeMillis,
    private val waitMs: suspend (Long) -> Unit = { delay(it) },
) {
    private var seen = false
    private var focusLostAt: Long? = null

    fun editorLostFocus() { focusLostAt = nowMs() }

    suspend fun hiddenBySystem(keyboardUp: Boolean, editing: Boolean): Boolean {
        val gone = !keyboardUp && editing && seen
        seen = keyboardUp && editing
        if (!gone) return false
        while (true) {
            val left = LEAVING_KEYBOARD_MS - (nowMs() - (focusLostAt ?: return true))
            if (left <= 0) return true
            waitMs(left)
        }
    }
}

internal fun applySearchFocus(search: BlazeSearchState, external: SearchFocusExternal): Boolean = when (external) {
    SearchFocusExternal.Focused -> {
        search.focused = true
        search.editing = true
        false
    }
    SearchFocusExternal.Cleared -> if (search.editing) {
        search.editing = false
        true
    } else {
        false
    }
    SearchFocusExternal.OtherField -> {
        search.editing = false
        false
    }
}

internal fun applySearchFieldFocus(search: BlazeSearchState, isFocused: Boolean, wasFocused: Boolean): Boolean {
    if (isFocused) {
        search.focused = true
        search.editing = true
        return true
    }
    if (wasFocused) search.editing = false
    return false
}

internal fun BlazeSearchState.losesEditorByClosing(isFocused: Boolean, wasFocused: Boolean): Boolean =
    wasFocused && !isFocused && !takesInput

internal fun searchFocusBinding(state: BlazeFocusState<Boolean>): SearchFocusBinding =
    SearchFocusBinding(state, { if (state.value == true) SearchFocusExternal.Focused else SearchFocusExternal.Cleared }) { editing -> state.value = editing }

internal fun <T> searchFocusBinding(state: BlazeFocusState<T>, equals: T): SearchFocusBinding =
    SearchFocusBinding(state to equals, {
        when {
            state.value == equals -> SearchFocusExternal.Focused
            state.value == null -> SearchFocusExternal.Cleared
            else -> SearchFocusExternal.OtherField
        }
    }) { editing ->
        if (editing) state.value = equals else if (state.value == equals) state.value = null
    }

/** When the scope bar of `.searchScopes` appears, like SwiftUI's `SearchScopeActivation`. */
enum class BlazeSearchScopeActivation {
    /** `.automatic`: the system decides. */
    Automatic,
    /** `.onTextEntry`: shown once typing in the field begins. */
    OnTextEntry,
    /** `.onSearchPresentation`: shown as soon as the search becomes active. */
    OnSearchPresentation,
}

/**
 * One scope of `.searchScopes`, like SwiftUI's `Text("…").tag(wert)`: [label] is the segment title and [value]
 * the binding value it selects. Declared inside the `searchScopes` builder:
 *
 * ```
 * Modifier.searchScopes(scope, { scope = it }, BlazeSearchScopeActivation.OnTextEntry) {
 *     Scope("All", "all"); Scope("Favorites", "favorites")
 * }
 * ```
 */
class BlazeSearchScopesScope<T> internal constructor() {
    internal val entries = mutableListOf<Pair<String, T>>()
    fun Scope(label: String, value: T) { entries += label to value }
}

internal class SearchScopesBinding {
    var entries by mutableStateOf<List<SearchScopeEntry>>(emptyList())
    var selectedIndex by mutableStateOf(-1)
    var activation by mutableStateOf(BlazeSearchScopeActivation.Automatic)
    var onSelect: (SearchScopeEntry) -> Boolean = { false }
}

internal data class SearchScopeEntry(val label: String, val value: Any?, val occurrence: Int)

internal fun <T> searchScopeEntries(values: List<Pair<String, T>>): List<SearchScopeEntry> {
    val occurrences = mutableMapOf<Pair<String, T>, Int>()
    return values.map { pair ->
        val occurrence = occurrences[pair] ?: 0
        occurrences[pair] = occurrence + 1
        SearchScopeEntry(pair.first, pair.second, occurrence)
    }
}

internal fun <T> selectSearchScopeEntry(
    entry: SearchScopeEntry, values: List<Pair<String, T>>, onSelect: (T) -> Unit,
): Boolean {
    val matching = values.asSequence().filter { it.first == entry.label && it.second == entry.value }
        .drop(entry.occurrence).firstOrNull() ?: return false
    onSelect(matching.second)
    return true
}

internal fun <T> searchScopeIndexOf(values: List<T>, selection: T): Int = values.indexOfFirst { it == selection }

internal fun searchScopesVisible(
    titleCount: Int,
    activation: BlazeSearchScopeActivation,
    focused: Boolean,
    editing: Boolean,
    text: String,
    progress: Float,
    textEntryBegun: Boolean = false,
    completion: String? = null,
): Boolean {
    if (titleCount < 2) return false
    return when (activation) {
        BlazeSearchScopeActivation.OnSearchPresentation -> focused || progress > 0.001f
        BlazeSearchScopeActivation.Automatic, BlazeSearchScopeActivation.OnTextEntry ->
            textEntryBegun || (editing && text.isNotEmpty() && text != completion)
    }
}

internal fun searchTextEntryBegun(begun: Boolean, focused: Boolean, text: String, completion: String?): Boolean = when {
    !focused -> false
    text == completion -> begun
    else -> begun || text.isNotEmpty()
}

internal const val SCOPE_TRACK_HEIGHT = 36f
internal const val SCOPE_STACKED_GAP = 10f
private const val SCOPE_SEGMENT_INSET = 2f
private val SCOPE_TRACK_LIGHT = listOf(Color(248, 248, 252), Color(243, 243, 248), Color(248, 248, 252))
private val SCOPE_SELECTED_LIGHT = listOf(Color(224, 224, 230), Color(228, 228, 234))
private val SCOPE_TRACK_DARK = listOf(Color(36, 36, 36), Color(31, 31, 31), Color(37, 37, 37))
private val SCOPE_SELECTED_DARK = listOf(Color(9, 9, 9), Color(11, 11, 11))

@Composable
internal fun GlassSearchScopeBar(
    entries: List<SearchScopeEntry>,
    selectedIndex: Int,
    onSelect: (SearchScopeEntry) -> Boolean,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    val ink = if (dark) Color.White else Color.Black
    val bold = blazeBoldText()
    Box(modifier.fillMaxWidth().height(SCOPE_TRACK_HEIGHT.dp).drawBehind {
        val track = if (dark) SCOPE_TRACK_DARK else SCOPE_TRACK_LIGHT
        val radius = size.height / 2f
        drawRoundRect(
            brush = Brush.verticalGradient(track),
            cornerRadius = CornerRadius(radius, radius),
            size = size,
        )
        drawRoundRect(
            color = if (dark) Color(235, 235, 245, 46) else Color(60, 60, 67, 69),
            topLeft = Offset(0.5f * density, 0.5f * density),
            size = Size(size.width - density, size.height - density),
            cornerRadius = CornerRadius(radius, radius),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = density),
        )
        if (selectedIndex in entries.indices) {
            val segW = size.width / entries.size
            val inset = SCOPE_SEGMENT_INSET * density
            val sel = if (dark) SCOPE_SELECTED_DARK else SCOPE_SELECTED_LIGHT
            drawRoundRect(
                brush = Brush.verticalGradient(sel),
                topLeft = Offset(segW * selectedIndex + inset, inset),
                size = Size(segW - 2 * inset, size.height - 2 * inset),
                cornerRadius = CornerRadius((size.height - 2 * inset) / 2f, (size.height - 2 * inset) / 2f),
            )
        }
    }) {
        Row(Modifier.fillMaxSize()) {
            entries.forEachIndexed { index, entry ->
                androidx.compose.runtime.key(entry) {
                    Box(
                        Modifier.weight(1f).fillMaxHeight()
                            .semantics {
                                role = Role.RadioButton
                                selected = index == selectedIndex
                                onClick { onSelect(entry) }
                            }
                            .clickable(remember { MutableInteractionSource() }, null) { onSelect(entry) },
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(entry.label, style = BlazeTextStyle.Footnote.textStyle(ink, bold), maxLines = 1)
                    }
                }
            }
        }
    }
}

/**
 * Where SwiftUI presents search suggestions, like `SearchSuggestionsPlacement`: [Automatic] lets the system decide,
 * [Menu] is documented as a menu attached to the search field but renders nothing on iOS (see [Menu]), [Content]
 * replaces the page content while searching.
 */
enum class BlazeSearchSuggestionsPlacement {
    /** `.automatic`: system-defined placement — on iOS it resolves to the content list. */
    Automatic,
    /** `.menu`: documented as rendered inside a menu attached to the search field. Blaze draws no menu for it. */
    Menu,
    /** `.content`: the suggestion list replaces the page content while searching. */
    Content,
}

internal data class SearchSuggestionEntry(val text: String, val completion: String)

/** [completion] defaults to [text], as the common SwiftUI case writes it. */
class BlazeSearchSuggestionsScope internal constructor() {
    internal val entries = mutableListOf<SearchSuggestionEntry>()
    fun SearchSuggestion(text: String, completion: String = text) { entries += SearchSuggestionEntry(text, completion) }
}

internal class RememberedSearchValue<T>(initial: T) {
    var value by mutableStateOf(initial)
    fun update(incoming: T) { value = incoming }
}

internal class SearchSuggestionsBinding {
    var entries by mutableStateOf<List<SearchSuggestionEntry>>(emptyList())
}

internal class SearchSuggestionsVisibilityBinding {
    var content by mutableStateOf(BlazeVisibility.Automatic)
    var menu by mutableStateOf(BlazeVisibility.Automatic)
}

internal fun searchSuggestionsContentVisible(
    entryCount: Int,
    focused: Boolean,
    progress: Float,
    contentVisibility: BlazeVisibility,
    dismissedForText: String? = null,
    text: String = "",
): Boolean =
    entryCount > 0 && (focused || progress > 0.001f) && contentVisibility != BlazeVisibility.Hidden &&
        dismissedForText != text

internal const val SEARCH_SUGGESTION_ROW_HEIGHT = 52f
internal const val SEARCH_SUGGESTION_TEXT_INSET = 16f

private fun searchSuggestionBlue(dark: Boolean): Color =
    if (dark) Color(0, 145, 255) else Color(0, 136, 255)

@Composable
internal fun GlassSearchSuggestionsList(
    entries: List<SearchSuggestionEntry>,
    dark: Boolean,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 0.dp,
    onSelect: (SearchSuggestionEntry) -> Unit,
) {
    val bold = blazeBoldText()
    val blue = searchSuggestionBlue(dark)
    val bg = GlassListColors.plainCell(dark)
    val sep = GlassListColors.separator(dark)
    val scroll = rememberScrollState()
    val overscroll = rememberBlazeOverscrollEffect(scroll)
    val fling = rememberBlazeFlingBehavior(overscroll)
    Column(modifier.background(bg).clipToBounds()
        .verticalScroll(scroll, overscrollEffect = overscroll, flingBehavior = fling)) {
        @Composable fun separatorLine() {
            Box(
                Modifier.fillMaxWidth().height(1.dp).drawBehind {
                    val inset = SEARCH_SUGGESTION_TEXT_INSET * density
                    drawRect(sep, topLeft = Offset(inset, 0f), size = Size(size.width - 2 * inset, size.height))
                },
            )
        }
        entries.forEach { entry ->
            val interaction = remember(entry) { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            Box(
                Modifier.fillMaxWidth().height(SEARCH_SUGGESTION_ROW_HEIGHT.dp)
                    .drawBehind {
                        val inset = SEARCH_SUGGESTION_TEXT_INSET * density
                        drawRect(sep, topLeft = Offset(inset, 0f), size = Size(size.width - 2 * inset, density))
                    }
                    .background(if (pressed) GlassListColors.highlighted(dark) else Color.Transparent)
                    .semantics {
                        role = Role.Button
                        contentDescription = entry.text
                        onClick { onSelect(entry); true }
                    }
                    .clickable(interaction, null) { onSelect(entry) },
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicText(
                    entry.text,
                    Modifier.padding(start = SEARCH_SUGGESTION_TEXT_INSET.dp),
                    style = BlazeTextStyle.Body.textStyle(blue, bold),
                    maxLines = 1,
                )
            }
        }
        separatorLine()
        Spacer(Modifier.height(bottomPadding))
    }
}

/**
 * SwiftUI `.searchable` on iPhone: a glass field floating at the bottom. Focused, it moves to the keyboard, becomes
 * narrower and a round close button appears beside it. Fills its parent; place it above the page. Backdrop and appearance
 * come from the enclosing [BlazeUI] host unless [backdrop] / [dark] are given.
 *
 * Touched, at rest or focused, it lifts and glows as a glass button does. The search key puts the keyboard away and
 * leaves the search open at the bottom.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BlazeSearchField(
    state: BlazeSearchState,
    modifier: Modifier = Modifier,
    placeholder: String = "Search",
    backdrop: GlassBackdrop? = null,
    dark: Boolean = isBlazeDark(),
    fieldModifier: Modifier = Modifier,
    closeModifier: Modifier = Modifier,
    searchToolbarBehavior: BlazeSearchToolbarBehavior = BlazeSearchToolbarBehavior.Automatic,
) = GlassSearchFieldImpl(
    state = state,
    modifier = modifier,
    placeholder = placeholder,
    backdrop = backdrop,
    dark = dark,
    fieldModifier = fieldModifier,
    closeModifier = closeModifier,
    searchToolbarBehavior = searchToolbarBehavior,
    hideWhenInactive = false,
)

internal fun floatingSearchFieldComposed(mini: Float): Boolean =
    (1f - mini * 2f).coerceIn(0f, 1f) > 0.01f

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GlassSearchFieldImpl(
    state: BlazeSearchState,
    modifier: Modifier = Modifier,
    placeholder: String = "Search",
    backdrop: GlassBackdrop? = null,
    dark: Boolean = isBlazeDark(),
    fieldModifier: Modifier = Modifier,
    closeModifier: Modifier = Modifier,
    searchToolbarBehavior: BlazeSearchToolbarBehavior = BlazeSearchToolbarBehavior.Automatic,
    hideWhenInactive: Boolean = false,
    scopeBarShown: Boolean = false,
    systemButtons: Float = 0f,
) {
    val backdrop = requireGlassBackdrop(backdrop ?: LocalGlassBackdrop.current)
    val bold = blazeBoldText()
    val densityScope = LocalDensity.current
    val density = densityScope.density
    val focusManager = LocalFocusManager.current
    val focus = remember { FocusRequester() }
    var fieldWasFocused by remember(state) { mutableStateOf(false) }
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(state, state.closeRequest, scopeBarShown) { if (!scopeBarShown) state.finishClosing() }
    val keyboard = WindowInsets.imeAnimationTarget.getBottom(densityScope) / density
    val minimized = isSearchMinimized(searchToolbarBehavior, state.focused, state.text)
    val mini = remember { Animatable(if (minimized) 1f else 0f) }
    LaunchedEffect(minimized) { mini.animateTo(if (minimized) 1f else 0f, spring(FOCUS_DAMPING, FOCUS_STIFFNESS, 0.0005f)) }
    LaunchedEffect(state.focused) { state.move.animateTo(if (state.focused) 1f else 0f, spring(FOCUS_DAMPING, FOCUS_STIFFNESS, 0.0005f)) }
    val activeOverlay by remember(hideWhenInactive) { derivedStateOf { !hideWhenInactive || state.focused || state.move.value > 0.001f } }
    val fieldReady by remember { derivedStateOf { floatingSearchFieldComposed(mini.value) } }
    LaunchedEffect(state.editing, activeOverlay, fieldReady) {
        if (state.editing && fieldReady) {
            runCatching { focus.requestFocus() }
            keyboardController?.show()
        }
        state.edit.animateTo(if (state.editing) 1f else 0f, spring(FOCUS_DAMPING, FOCUS_STIFFNESS, 0.0005f))
    }
    val keyboardWatch = remember(state) { SearchKeyboardWatch() }
    LaunchedEffect(keyboardWatch, keyboard > 0f, state.editing) {
        if (keyboardWatch.hiddenBySystem(keyboard > 0f, state.editing)) {
            state.editing = false
            focusManager.clearFocus()
        }
    }
    if (!activeOverlay) return
    val overlayAlpha = if (hideWhenInactive) state.move.value.coerceIn(0f, 1f) else 1f
    BoxWithConstraints(Modifier.excludedFromBackdrop(backdrop).then(modifier).fillMaxSize().graphicsLayer { alpha = overlayAlpha }) {
        val w = maxWidth.value; val h = maxHeight.value
        val clearance = LocalTabBarBottomClearance.current
        val restY = h - floatingSearchRestBottomMargin(clearance, systemButtons) - FIELD_HEIGHT
        val focusedY = if (keyboard > 0f) h - keyboard - KEYBOARD_GAP - FIELD_HEIGHT else restY
        val lift = remember { Animatable(0f) }
        val liftTarget = if (state.editing) restY - focusedY else 0f
        LaunchedEffect(liftTarget) { lift.animateTo(liftTarget, spring(FOCUS_DAMPING, FOCUS_STIFFNESS, 0.01f)) }
        fun fieldRect(): Rect {
            val fullLeft = FIELD_MARGIN + (FOCUSED_MARGIN - FIELD_MARGIN) * state.edit.value
            val fullRight = w - fullLeft - (FOCUSED_GAP + FIELD_HEIGHT) * state.move.value
            val fullTop = restY - lift.value
            val m = mini.value.coerceIn(0f, 1f)
            if (m <= 0.0001f) return Rect(fullLeft, fullTop, fullRight, fullTop + FIELD_HEIGHT)
            val miniRight = w - FIELD_MARGIN
            val miniLeft = (miniRight - MINIMIZED_SEARCH_SIZE).coerceAtLeast(FIELD_MARGIN)
            val miniTop = restY + (FIELD_HEIGHT - MINIMIZED_SEARCH_SIZE) / 2f
            val left = fullLeft + (miniLeft - fullLeft) * m
            val right = fullRight + (miniRight - fullRight) * m
            val top = fullTop + (miniTop - fullTop) * m
            val height = FIELD_HEIGHT + (MINIMIZED_SEARCH_SIZE - FIELD_HEIGHT) * m
            return Rect(left, top, right, top + height)
        }
        LaunchedEffect(Unit) {
            val sink = GlassLensTrace.sink ?: return@LaunchedEffect
            while (true) androidx.compose.runtime.withFrameNanos { now ->
                fieldRect().let { sink("SEARCH $now ${it.left} ${it.top} ${it.width}") }
            }
        }
        val renderer = rememberGlassRenderer(remember(dark) { GlassProfile.regular(FIELD_HEIGHT, button = true, dark = dark) },
            remember(dark) { GlassOptics.regular(FIELD_HEIGHT, button = true, dark = dark) }, 0, null)
        val fw = if (minimized) MINIMIZED_SEARCH_SIZE.toDouble() else (w - 2 * (if (state.editing) FOCUSED_MARGIN else FIELD_MARGIN) -
            (if (state.focused) FOCUSED_GAP + FIELD_HEIGHT else 0f)).toDouble()
        val fh = (if (minimized) MINIMIZED_SEARCH_SIZE else FIELD_HEIGHT).toDouble()
        val press = remember(fw, fh) { GlassPressProfile.forSize(fw, fh) }
        var touch by remember { mutableStateOf<GlassFinger?>(null) }
        fun target(t: GlassFinger) = press.flexTargetForFinger(fw, fh, true, t.down.x.toDouble(), t.down.y.toDouble(),
            t.now.x.toDouble(), t.now.y.toDouble())
        val flex = rememberGlassFlex(press, touch?.let { target(it) } ?: GlassFlex.IDENTITY, tracking = touch != null)
        val glow = rememberGlassGlow(press) {
            touch?.let { t ->
                val sx = t.down.x.toDouble(); val sy = t.down.y.toDouble()
                if (t.now == t.down) (sx to sy) to 0.0
                else target(t).let { f ->
                    val x = fw / 2 + (t.now.x - fw / 2 - f.driftX) / f.scaleX
                    val y = fh / 2 + (t.now.y - fh / 2 - f.driftY) / f.scaleY
                    (x.coerceIn(0.0, fw) to y.coerceIn(0.0, fh)) to hypot(x - sx, y - sy)
                }
            }
        }
        val glowEffect = remember { GlassGlowEffect() }
        var own by remember { mutableStateOf<LayoutCoordinates?>(null) }
        fun glassPx(): Rect {
            val f = flex.value; val r = fieldRect()
            val cx = r.center.x + f.driftX.toFloat(); val cy = r.center.y + f.driftY.toFloat()
            val hw = r.width / 2f * f.scaleX.toFloat(); val hh = r.height / 2f * f.scaleY.toFloat()
            return Rect((cx - hw) * density, (cy - hh) * density, (cx + hw) * density, (cy + hh) * density)
        }
        Box(Modifier.fillMaxSize().onGloballyPositioned { own = it }.graphicsLayer {
            val g = glow.value; val f = flex.value
            val curR = fieldRect().height * density / 2f
            renderEffect = if (!g.visible) null else glassPx().let { r ->
                glowEffect.effect(g, press, fh, r, curR, r.left to r.top,
                    (density * f.scaleX.toFloat()) to (density * f.scaleY.toFloat()), f.scaleX.toFloat() to f.scaleY.toFloat(),
                    littleGain = GlassGlowSpec.littleGain(dark))
            }
        }.drawBehind {
            val f = flex.value
            val curR = fieldRect().height * density / 2f
            drawPresentedGlass(backdrop, own, renderer, glassPx(), curR, scaleX = f.scaleX.toFloat(), scaleY = f.scaleY.toFloat())
        }) {
        Box(Modifier.offset { IntOffset((fieldRect().left * density).roundToInt(), (fieldRect().top * density).roundToInt()) }

            .layout { measurable, _ ->
                val r = fieldRect()
                val p = measurable.measure(Constraints.fixed(r.width.coerceAtLeast(1f).dp.roundToPx(), r.height.coerceAtLeast(1f).dp.roundToPx()))
                layout(p.width, p.height) { p.place(0, 0) }
            }
            .graphicsLayer {
                val f = flex.value
                scaleX = f.scaleX.toFloat(); scaleY = f.scaleY.toFloat()
                translationX = f.driftX.toFloat() * density; translationY = f.driftY.toFloat() * density
            }
            .semantics { if (minimized || state.text.isEmpty()) contentDescription = placeholder }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val down = first.position / density
                    touch = GlassFinger(down, down)
                    try {
                        while (true) {
                            val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == first.id } ?: break
                            if (!c.pressed) {
                                if (c.previousPressed && !c.isConsumed && (c.position / density - down).getDistance() < 12f) {
                                    state.recoverSuggestionsOnTap()
                                }
                                if (!state.editing) { state.focused = true; state.editing = true; focus.requestFocus(); keyboardController?.show() }
                                break
                            }
                            if (touch != null) touch = GlassFinger(down, c.position / density)
                        }
                    } finally { touch = null }
                }
            }.drawBehind {
                val m = mini.value.coerceIn(0f, 1f)
                val glyphX = GLYPH_X + (MINIMIZED_SEARCH_SIZE / 2f - GLYPH_X) * m
                drawBarSymbol(GlassBarSymbol.MAGNIFYINGGLASS, Offset(glyphX * density, size.height / 2f), if (dark) Color.White else Color.Black, bold)
            }) {
            val contentAlpha = (1f - mini.value * 2f).coerceIn(0f, 1f)
            if (floatingSearchFieldComposed(mini.value)) {
                val x = if (bold) 41.33f else 40.67f
                val ink = if (dark) Color.White else Color.Black
                val style = BlazeTextStyle.Body.textStyle(ink, bold).let { if (bold) it else it.copy(fontWeight = FontWeight.Medium) }
                Box(Modifier.padding(start = x.dp, end = if (state.text.isEmpty()) 16.dp else CLEAR_ROOM.dp).fillMaxSize()
                    .graphicsLayer { alpha = contentAlpha }, contentAlignment = Alignment.CenterStart) {
                    if (state.text.isEmpty()) VibrantText(placeholder, style, if (dark) PLACEHOLDER_DARK else PLACEHOLDER_LIGHT, dark)
                    val editor = rememberSearchEditor(state)
                    BasicTextField(editor.value, { state.applyEditorValue(editor, it) }, fieldModifier.fillMaxSize().focusRequester(focus)
                        .focusProperties { canFocus = state.takesInput }
                        .onFocusChanged {
                            if (fieldWasFocused && !it.isFocused) keyboardWatch.editorLostFocus()
                            if (state.losesEditorByClosing(it.isFocused, fieldWasFocused)) keyboardController?.hide()
                            fieldWasFocused = applySearchFieldFocus(state, it.isFocused, fieldWasFocused)
                        },
                        textStyle = style, singleLine = true, cursorBrush = SolidColor(CURSOR),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            state.submitSearch { focusManager.clearFocus(); keyboardController?.hide() }
                        }),
                        decorationBox = { inner -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) { inner() } })
                }
                val clear by animateFloatAsState(if (state.text.isEmpty()) 0f else 1f, tween(CLEAR_FADE_MS), label = "clear")
                if (clear > 0f) Box(Modifier.align(Alignment.CenterEnd).offset((FIELD_HEIGHT / 2f - CLEAR_CENTER).dp).requiredSize(FIELD_HEIGHT.dp)
                    .clickable(remember { MutableInteractionSource() }, null, enabled = state.text.isNotEmpty()) { state.updateText("") }
                    .semantics { contentDescription = "Clear text" }
                    .graphicsLayer { alpha = clear * contentAlpha; compositingStrategy = CompositingStrategy.Offscreen }.drawBehind {
                        drawCircle(ink, CLEAR_DISC / 2f * density)
                        val a = CLEAR_ARM * density; val sw = (if (bold) CLEAR_STROKE_BOLD else CLEAR_STROKE) * density
                        drawLine(Color.Black, center + Offset(-a, -a), center + Offset(a, a), sw, StrokeCap.Round, blendMode = BlendMode.Clear)
                        drawLine(Color.Black, center + Offset(a, -a), center + Offset(-a, a), sw, StrokeCap.Round, blendMode = BlendMode.Clear)
                    })
            }
        }
        }
        val closeShown by remember { derivedStateOf { state.move.value > 0.001f } }
        if (closeShown) {
            Box(Modifier.offset {
                val cx = w - fieldRect().left - FIELD_HEIGHT / 2f
                IntOffset(((cx - FIELD_HEIGHT / 2f) * density).roundToInt(), (fieldRect().top * density).roundToInt())
            }.graphicsLayer {
                val p = state.move.value
                alpha = p.coerceIn(0f, 1f)
                scaleX = CLOSE_START_SCALE + (1f - CLOSE_START_SCALE) * p; scaleY = scaleX
            }) {
                GlassButtonSurface({ state.close() }, backdrop, FIELD_HEIGHT.dp, FIELD_HEIGHT.dp,
                    closeModifier.then(Modifier.semantics { contentDescription = "Close" }), dark = dark) {
                    val ink = LocalBlazeContentColor.current
                    androidx.compose.foundation.Canvas(Modifier.requiredSize(24.dp).graphicsLayer {
                        val sigma = CLOSE_BLUR * (1f - state.move.value) * density
                        renderEffect = if (sigma <= 0.6f) null else ((sigma - 0.5f) / 0.57735f).let { BlurEffect(it, it, TileMode.Decal) }
                    }) { drawBarSymbol(GlassBarSymbol.XMARK, center, ink, bold) }
                }
            }
        }
    }
}

private const val PLACEHOLDER_LIGHT = 0.4f
private const val PLACEHOLDER_DARK = 0.3f

internal const val STACKED_SEARCH_CONTAINER_HEIGHT = 54f
internal const val STACKED_SEARCH_FIELD_HEIGHT = 44f
internal const val STACKED_SEARCH_MARGIN = 16f
internal const val STACKED_SEARCH_CLOSE_GAP = 11f
internal const val STACKED_SEARCH_GLYPH_X = 22.33f
internal const val STACKED_SEARCH_TEXT_X = 39.67f
internal const val STACKED_SEARCH_CLEAR_CENTER = 24.33f
private const val STACKED_SEARCH_CLEAR_WIDTH = 20f
private const val STACKED_SEARCH_CLEAR_TEXT_GAP = 9.67f
internal fun stackedSearchAccessoryTextReserve(
    accessoryWidth: Float,
    accessoryCenterFromEnd: Float,
    textGap: Float,
): Float = accessoryWidth + (accessoryCenterFromEnd - accessoryWidth / 2f).coerceAtLeast(0f) + textGap

internal fun stackedSearchTextEndInset(hasText: Boolean, fontScale: Float): Float = when {
    !hasText -> 16f
    fontScale == 1f -> stackedSearchAccessoryTextReserve(
        STACKED_SEARCH_CLEAR_WIDTH, STACKED_SEARCH_CLEAR_CENTER, STACKED_SEARCH_CLEAR_TEXT_GAP,
    )
    else -> CLEAR_ROOM
}
internal const val STACKED_FOCUS_DAMPING = 0.80f
internal const val STACKED_FOCUS_STIFFNESS = 341.51f
private val STACKED_FILL_LIGHT = Color(118, 118, 128, 31)
private val STACKED_FILL_DARK = Color(118, 118, 128, 61)

internal data class StackedSearchGeometry(
    val fieldRect: Rect,
    val closeRect: Rect,
    val glassAlpha: Float,
    val fillAlpha: Float,
    val closeAlpha: Float,
    val closeScale: Float,
    val closeBlurPt: Float,
    val contentAlpha: Float,
)

internal fun stackedSearchGeometry(
    widthPt: Float,
    sideInsetPt: Float,
    topPt: Float,
    restTopPt: Float,
    visibleHeightPt: Float,
    focusProgress: Float,
): StackedSearchGeometry {
    val hMargin = STACKED_SEARCH_MARGIN + sideInsetPt
    val unfocusedWidth = (widthPt - 2f * hMargin).coerceAtLeast(STACKED_SEARCH_FIELD_HEIGHT)
    val focusedWidth = (unfocusedWidth - STACKED_SEARCH_CLOSE_GAP - STACKED_SEARCH_FIELD_HEIGHT)
        .coerceAtLeast(STACKED_SEARCH_FIELD_HEIGHT)
    val p = focusProgress
    val pc = p.coerceIn(0f, 1f)
    val restFieldH = (visibleHeightPt * STACKED_SEARCH_FIELD_HEIGHT / STACKED_SEARCH_CONTAINER_HEIGHT)
        .coerceIn(0f, STACKED_SEARCH_FIELD_HEIGHT)
    val fieldTop = restTopPt + (topPt - restTopPt) * p
    val fieldWidth = unfocusedWidth + (focusedWidth - unfocusedWidth) * p
    val fieldHeight = restFieldH + (STACKED_SEARCH_FIELD_HEIGHT - restFieldH) * pc
    val fieldRect = Rect(hMargin, fieldTop, hMargin + fieldWidth, fieldTop + fieldHeight)
    val closeLeft = widthPt - hMargin - STACKED_SEARCH_FIELD_HEIGHT
    val closeRect = Rect(closeLeft, fieldTop, closeLeft + STACKED_SEARCH_FIELD_HEIGHT, fieldTop + STACKED_SEARCH_FIELD_HEIGHT)
    val contentAlpha = maxOf(pc, ((fieldHeight - 20f) / (STACKED_SEARCH_FIELD_HEIGHT - 20f)).coerceIn(0f, 1f))
    return StackedSearchGeometry(
        fieldRect = fieldRect,
        closeRect = closeRect,
        glassAlpha = pc,
        fillAlpha = 1f - pc,
        closeAlpha = pc,
        closeScale = CLOSE_START_SCALE + (1f - CLOSE_START_SCALE) * p,
        closeBlurPt = CLOSE_BLUR * (1f - pc),
        contentAlpha = contentAlpha,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GlassStackedSearchBar(
    state: BlazeSearchState,
    topPt: Float,
    restTopPt: () -> Float,
    visibleHeightPt: () -> Float,
    sideInsetPt: Float,
    modifier: Modifier = Modifier,
    placeholder: String = "Search",
    backdrop: GlassBackdrop? = null,
    dark: Boolean = isBlazeDark(),
    isTopPage: Boolean = true,
    scopeBarShown: Boolean = false,
) {
    val backdrop = requireGlassBackdrop(backdrop ?: LocalGlassBackdrop.current)
    val bold = blazeBoldText()
    val densityScope = LocalDensity.current
    val density = densityScope.density
    val focusManager = LocalFocusManager.current
    val focus = remember { FocusRequester() }
    var fieldWasFocused by remember(state) { mutableStateOf(false) }
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(state, state.closeRequest, scopeBarShown) { if (!scopeBarShown) state.finishClosing() }
    val keyboard = WindowInsets.imeAnimationTarget.getBottom(densityScope) / density

    LaunchedEffect(state.focused) {
        state.move.animateTo(
            if (state.focused) 1f else 0f,
            spring(STACKED_FOCUS_DAMPING, STACKED_FOCUS_STIFFNESS, 0.0005f),
        )
    }
    val shown by remember {
        derivedStateOf { state.focused || state.move.value > 0.001f || visibleHeightPt() > 0.5f }
    }
    val fieldReady by remember {
        derivedStateOf { state.move.value > 0.01f || visibleHeightPt() > 0.5f }
    }
    LaunchedEffect(state.editing, isTopPage, shown, fieldReady) {
        if (state.editing && isTopPage) {
            runCatching { focus.requestFocus() }
            keyboardController?.show()
        } else if (!isTopPage && state.editing) {
            focusManager.clearFocus()
            keyboardController?.hide()
        }
        state.edit.animateTo(
            if (state.editing && isTopPage) 1f else 0f,
            spring(STACKED_FOCUS_DAMPING, STACKED_FOCUS_STIFFNESS, 0.0005f),
        )
    }
    val keyboardWatch = remember(state) { SearchKeyboardWatch() }
    LaunchedEffect(keyboardWatch, keyboard > 0f, state.editing, isTopPage) {
        if (keyboardWatch.hiddenBySystem(keyboard > 0f, state.editing && isTopPage)) {
            state.editing = false
            focusManager.clearFocus()
        }
    }

    if (!shown) return

    BoxWithConstraints(Modifier.excludedFromBackdrop(backdrop).then(modifier).fillMaxSize()) {
        val w = maxWidth.value
        fun geom(): StackedSearchGeometry = stackedSearchGeometry(
            widthPt = w,
            sideInsetPt = sideInsetPt,
            topPt = topPt,
            restTopPt = restTopPt(),
            visibleHeightPt = visibleHeightPt(),
            focusProgress = state.move.value,
        )

        val renderer = rememberGlassRenderer(
            remember(dark) { GlassProfile.regular(STACKED_SEARCH_FIELD_HEIGHT, button = true, dark = dark) },
            remember(dark) { GlassOptics.regular(STACKED_SEARCH_FIELD_HEIGHT, button = true, dark = dark) },
            0, null,
        )
        val hMargin = STACKED_SEARCH_MARGIN + sideInsetPt
        val fw = (w - 2f * hMargin - (if (state.focused) STACKED_SEARCH_CLOSE_GAP + STACKED_SEARCH_FIELD_HEIGHT else 0f))
            .coerceAtLeast(STACKED_SEARCH_FIELD_HEIGHT).toDouble()
        val fh = STACKED_SEARCH_FIELD_HEIGHT.toDouble()
        val press = remember(fw, fh) { GlassPressProfile.forSize(fw, fh) }
        var touch by remember { mutableStateOf<GlassFinger?>(null) }
        fun target(t: GlassFinger) = press.flexTargetForFinger(
            fw, fh, true, t.down.x.toDouble(), t.down.y.toDouble(), t.now.x.toDouble(), t.now.y.toDouble(),
        )
        val flex = rememberGlassFlex(press, touch?.let { target(it) } ?: GlassFlex.IDENTITY, tracking = touch != null)
        val glow = rememberGlassGlow(press) {
            touch?.let { t ->
                val sx = t.down.x.toDouble(); val sy = t.down.y.toDouble()
                if (t.now == t.down) (sx to sy) to 0.0
                else target(t).let { f ->
                    val x = fw / 2 + (t.now.x - fw / 2 - f.driftX) / f.scaleX
                    val y = fh / 2 + (t.now.y - fh / 2 - f.driftY) / f.scaleY
                    (x.coerceIn(0.0, fw) to y.coerceIn(0.0, fh)) to hypot(x - sx, y - sy)
                }
            }
        }
        val glowEffect = remember { GlassGlowEffect() }
        var own by remember { mutableStateOf<LayoutCoordinates?>(null) }

        fun glassPx(g: StackedSearchGeometry): Rect {
            val f = flex.value
            val r = g.fieldRect
            val cx = r.center.x + f.driftX.toFloat() * g.glassAlpha
            val cy = r.center.y + f.driftY.toFloat() * g.glassAlpha
            val sx = 1f + (f.scaleX.toFloat() - 1f) * g.glassAlpha
            val sy = 1f + (f.scaleY.toFloat() - 1f) * g.glassAlpha
            val hw = r.width / 2f * sx
            val hh = r.height / 2f * sy
            return Rect((cx - hw) * density, (cy - hh) * density, (cx + hw) * density, (cy + hh) * density)
        }

        Box(
            Modifier.fillMaxSize().drawBehind {
                val g = geom()
                val r = g.fieldRect
                if (r.height <= 0.5f || g.fillAlpha <= 0.001f) return@drawBehind
                val rPx = Rect(r.left * density, r.top * density, r.right * density, r.bottom * density)
                val radiusPx = rPx.height / 2f
                val fill = if (dark) STACKED_FILL_DARK else STACKED_FILL_LIGHT
                drawRoundRect(
                    color = fill.copy(alpha = fill.alpha * g.fillAlpha),
                    topLeft = Offset(rPx.left, rPx.top),
                    size = Size(rPx.width, rPx.height),
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                )
            },
        )
        Box(
            Modifier.fillMaxSize().onGloballyPositioned { own = it }.graphicsLayer {
                val g = geom()
                val gl = glow.value
                val f = flex.value
                val curR = g.fieldRect.height * density / 2f
                renderEffect = if (!gl.visible || g.glassAlpha < 0.05f) null else glassPx(g).let { r ->
                    glowEffect.effect(
                        gl, press, fh, r, curR, r.left to r.top,
                        (density * f.scaleX.toFloat()) to (density * f.scaleY.toFloat()),
                        f.scaleX.toFloat() to f.scaleY.toFloat(),
                        littleGain = GlassGlowSpec.littleGain(dark),
                    )
                }
            },
        ) {
            Box(
                Modifier.fillMaxSize().graphicsLayer { alpha = geom().glassAlpha }.drawBehind {
                    val g = geom()
                    val r = g.fieldRect
                    if (r.height <= 0.5f || g.glassAlpha <= 0.001f) return@drawBehind
                    val f = flex.value
                    val sx = 1f + (f.scaleX.toFloat() - 1f) * g.glassAlpha
                    val sy = 1f + (f.scaleY.toFloat() - 1f) * g.glassAlpha
                    drawPresentedGlass(
                        backdrop, own, renderer, glassPx(g), r.height * density / 2f,
                        scaleX = sx, scaleY = sy,
                    )
                },
            )
            Box(
                Modifier.offset {
                    val r = geom().fieldRect
                    IntOffset((r.left * density).roundToInt(), (r.top * density).roundToInt())
                }.layout { measurable, _ ->
                    val r = geom().fieldRect
                    val p = measurable.measure(
                        Constraints.fixed(
                            r.width.coerceAtLeast(1f).dp.roundToPx(),
                            r.height.coerceAtLeast(0f).dp.roundToPx(),
                        ),
                    )
                    layout(p.width, p.height) { p.place(0, 0) }
                }.clipToBounds().graphicsLayer {
                    val g = geom()
                    val f = flex.value
                    scaleX = 1f + (f.scaleX.toFloat() - 1f) * g.glassAlpha
                    scaleY = 1f + (f.scaleY.toFloat() - 1f) * g.glassAlpha
                    translationX = f.driftX.toFloat() * g.glassAlpha * density
                    translationY = f.driftY.toFloat() * g.glassAlpha * density
                }.semantics {
                    if (state.text.isEmpty()) contentDescription = placeholder
                }.pointerInput(Unit) {
                    awaitEachGesture {
                        val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val down = first.position / density
                        touch = GlassFinger(down, down)
                        try {
                            while (true) {
                                val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == first.id } ?: break
                                if (!c.pressed) {
                                    val moved = (c.position / density - down).getDistance()
                                    if (moved < 12f && c.previousPressed && !c.isConsumed) state.recoverSuggestionsOnTap()
                                    if (moved < 12f && !state.editing) {
                                        state.focused = true
                                        state.editing = true
                                        runCatching { focus.requestFocus() }
                                        keyboardController?.show()
                                    }
                                    break
                                }
                                if (touch != null) touch = GlassFinger(down, c.position / density)
                            }
                        } finally {
                            touch = null
                        }
                    }
                }.drawBehind {
                    val g = geom()
                    if (g.contentAlpha <= 0.01f) return@drawBehind
                    val ink = (if (dark) Color.White else Color.Black).copy(alpha = g.contentAlpha)
                    drawBarSymbol(
                        GlassBarSymbol.MAGNIFYINGGLASS,
                        Offset(STACKED_SEARCH_GLYPH_X * density, size.height / 2f),
                        ink,
                        bold,
                    )
                },
            ) {
                val g = geom()
                if (g.contentAlpha > 0.01f) {
                    val ink = if (dark) Color.White else Color.Black
                    val style = BlazeTextStyle.Body.textStyle(ink, bold).let {
                        if (bold) it else it.copy(fontWeight = FontWeight.Medium)
                    }
                    Box(
                        Modifier.padding(
                            start = STACKED_SEARCH_TEXT_X.dp,
                            end = stackedSearchTextEndInset(state.text.isNotEmpty(), densityScope.fontScale).dp,
                        ).fillMaxSize().graphicsLayer { alpha = g.contentAlpha },
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (state.text.isEmpty()) {
                            if (g.glassAlpha >= 0.5f) {
                                VibrantText(placeholder, style, if (dark) PLACEHOLDER_DARK else PLACEHOLDER_LIGHT, dark)
                            } else {
                                BasicText(
                                    placeholder,
                                    style = style.copy(color = GlassListColors.secondaryLabel(dark)),
                                    maxLines = 1,
                                )
                            }
                        }
                        val editor = rememberSearchEditor(state)
                        BasicTextField(
                            value = editor.value,
                            onValueChange = { state.applyEditorValue(editor, it) },
                            modifier = Modifier.fillMaxSize().focusRequester(focus).focusProperties { canFocus = state.takesInput }.onFocusChanged {
                                if (fieldWasFocused && !it.isFocused) keyboardWatch.editorLostFocus()
                                if (state.losesEditorByClosing(it.isFocused, fieldWasFocused)) keyboardController?.hide()
                                fieldWasFocused = applySearchFieldFocus(state, it.isFocused, fieldWasFocused)
                            }.onPreviewKeyEvent { event ->
                                if (event.key == Key.Enter || event.key == Key.NumPadEnter) {
                                    if (event.type == KeyEventType.KeyUp) {
                                        state.submitSearch { focusManager.clearFocus(); keyboardController?.hide() }
                                    }
                                    true
                                } else {
                                    false
                                }
                            },
                            textStyle = style,
                            singleLine = true,
                            cursorBrush = SolidColor(CURSOR),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                state.submitSearch { focusManager.clearFocus(); keyboardController?.hide() }
                            }),
                            decorationBox = { inner ->
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) { inner() }
                            },
                        )
                    }
                    val clear by animateFloatAsState(if (state.text.isEmpty()) 0f else 1f, tween(CLEAR_FADE_MS), label = "clear")
                    if (clear > 0f) {
                        Box(
                            Modifier.align(Alignment.CenterEnd)
                                .offset((STACKED_SEARCH_FIELD_HEIGHT / 2f - STACKED_SEARCH_CLEAR_CENTER).dp)
                                .requiredSize(STACKED_SEARCH_FIELD_HEIGHT.dp)
                                .clickable(remember { MutableInteractionSource() }, null, enabled = state.text.isNotEmpty()) {
                                    state.updateText("")
                                }
                                .semantics { contentDescription = "Clear text" }
                                .graphicsLayer {
                                    alpha = clear * g.contentAlpha
                                    compositingStrategy = CompositingStrategy.Offscreen
                                }.drawBehind {
                                    drawCircle(ink, CLEAR_DISC / 2f * density)
                                    val a = CLEAR_ARM * density
                                    val sw = (if (bold) CLEAR_STROKE_BOLD else CLEAR_STROKE) * density
                                    drawLine(Color.Black, center + Offset(-a, -a), center + Offset(a, a), sw, StrokeCap.Round, blendMode = BlendMode.Clear)
                                    drawLine(Color.Black, center + Offset(a, -a), center + Offset(-a, a), sw, StrokeCap.Round, blendMode = BlendMode.Clear)
                                },
                        )
                    }
                }
            }
        }

        val closeShown by remember { derivedStateOf { state.move.value > 0.001f } }
        if (closeShown) {
            Box(
                Modifier.offset {
                    val cr = geom().closeRect
                    IntOffset((cr.left * density).roundToInt(), (cr.top * density).roundToInt())
                }.graphicsLayer {
                    val g = geom()
                    alpha = g.closeAlpha
                    scaleX = g.closeScale
                    scaleY = g.closeScale
                },
            ) {
                GlassButtonSurface(
                    onClick = {
                        state.close()
                    },
                    backdrop = backdrop,
                    width = STACKED_SEARCH_FIELD_HEIGHT.dp,
                    height = STACKED_SEARCH_FIELD_HEIGHT.dp,
                    modifier = Modifier.semantics { contentDescription = "Close" },
                    dark = dark,
                ) {
                    val ink = LocalBlazeContentColor.current
                    androidx.compose.foundation.Canvas(
                        Modifier.requiredSize(24.dp).graphicsLayer {
                            val sigma = geom().closeBlurPt * density
                            renderEffect = if (sigma <= 0.6f) null else ((sigma - 0.5f) / 0.57735f).let {
                                BlurEffect(it, it, TileMode.Decal)
                            }
                        },
                    ) { drawBarSymbol(GlassBarSymbol.XMARK, center, ink, bold) }
                }
            }
        }
    }
}
