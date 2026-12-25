package io.github.gerhartdergeile.blazeui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType as ComposeKeyboardType

/** The keyboard a [BlazeTextField] asks for, like UIKit's `UIKeyboardType` in SwiftUI's `.keyboardType(_)`. */
enum class BlazeKeyboardType(internal val compose: ComposeKeyboardType) {
    Default(ComposeKeyboardType.Text),
    PhonePad(ComposeKeyboardType.Phone),
    EmailAddress(ComposeKeyboardType.Email),
    NumberPad(ComposeKeyboardType.Number),
    DecimalPad(ComposeKeyboardType.Decimal),
    URL(ComposeKeyboardType.Uri),
}

/** How a [BlazeTextField] capitalizes, like SwiftUI's `TextInputAutocapitalization`. */
enum class BlazeTextInputAutocapitalization(internal val compose: KeyboardCapitalization) {
    Sentences(KeyboardCapitalization.Sentences),
    Words(KeyboardCapitalization.Words),
    Characters(KeyboardCapitalization.Characters),
    Never(KeyboardCapitalization.None),
}

/** SwiftUI `.keyboardType(type)` on a [BlazeTextField]. */
fun Modifier.keyboardType(type: BlazeKeyboardType): Modifier = this then KeyboardTypeElement(type)

/** SwiftUI `.textInputAutocapitalization(_)` on a [BlazeTextField]. */
fun Modifier.textInputAutocapitalization(autocapitalization: BlazeTextInputAutocapitalization): Modifier =
    this then AutocapitalizationElement(autocapitalization)

/**
 * What the keyboard's submit key says, like SwiftUI's `SubmitLabel`: [Go] shows "Go", [Done] "Done", [Search] "Search",
 * [Send] "Send", [Next] "Next"; [Return], [Continue], [Join] and [Route] have no distinct Android key and show the
 * plain enter key, as does [Automatic].
 */
enum class BlazeSubmitLabel(internal val imeAction: ImeAction) {
    Automatic(ImeAction.Unspecified),
    Continue(ImeAction.Unspecified),
    Done(ImeAction.Done),
    Go(ImeAction.Go),
    Join(ImeAction.Unspecified),
    Next(ImeAction.Next),
    Return(ImeAction.Unspecified),
    Route(ImeAction.Unspecified),
    Search(ImeAction.Search),
    Send(ImeAction.Send),
}

/** SwiftUI `.submitLabel(_)` on a [BlazeTextField] (single-line fields). */
fun Modifier.submitLabel(label: BlazeSubmitLabel): Modifier = this then SubmitLabelElement(label)

/**
 * SwiftUI `.onSubmit { … }` on a [BlazeTextField]: runs when the keyboard's submit key is pressed. On a multiline
 * (vertical) field the submit key inserts a newline instead, as in SwiftUI, and [action] does not run.
 *
 * On a single-line field, this handler replaces the default keyboard action rather than running before it.
 * With [BlazeSubmitLabel.Next], a handler that only saves text does not advance focus. Set
 * [BlazeFocusState.value] to the intended field if the handler should also move focus.
 */
fun Modifier.onSubmit(action: () -> Unit): Modifier = this then OnSubmitElement(action)

/**
 * SwiftUI's `@FocusState`: which field has the keyboard, or null. Set [value] to move the keyboard to the field marked
 * with that value ([focused]), or to null to close it; it follows the user's taps.
 */
@Stable
class BlazeFocusState<T> internal constructor(initial: T?) {
    var value: T? by mutableStateOf(initial)
}

/** SwiftUI `@FocusState private var focus: T?`; [initial] as `.defaultFocus($focus, initial)`. */
@Composable
fun <T> rememberBlazeFocusState(initial: T? = null): BlazeFocusState<T> = remember { BlazeFocusState(initial) }

/** SwiftUI `.focused($state, equals: value)` on a [BlazeTextField]. */
fun <T> Modifier.focused(state: BlazeFocusState<T>, equals: T): Modifier = this then FocusBindingElement(state, equals)

private data class KeyboardTypeElement(val type: BlazeKeyboardType) : ModifierNodeElement<TextInputNode>() {
    override fun create() = TextInputNode()
    override fun update(node: TextInputNode) = Unit
}

private data class AutocapitalizationElement(val autocapitalization: BlazeTextInputAutocapitalization) : ModifierNodeElement<TextInputNode>() {
    override fun create() = TextInputNode()
    override fun update(node: TextInputNode) = Unit
}

private data class SubmitLabelElement(val label: BlazeSubmitLabel) : ModifierNodeElement<TextInputNode>() {
    override fun create() = TextInputNode()
    override fun update(node: TextInputNode) = Unit
}

private data class OnSubmitElement(val action: () -> Unit) : ModifierNodeElement<TextInputNode>() {
    override fun create() = TextInputNode()
    override fun update(node: TextInputNode) = Unit
}

internal data class FocusBindingElement(val state: BlazeFocusState<*>, val value: Any?) : ModifierNodeElement<TextInputNode>() {
    override fun create() = TextInputNode()
    override fun update(node: TextInputNode) = Unit
}

internal class TextInputNode : Modifier.Node()

internal class TextInputTraits(val keyboardType: BlazeKeyboardType, val autocapitalization: BlazeTextInputAutocapitalization,
    val focus: FocusBindingElement?, val submitLabel: BlazeSubmitLabel, val onSubmit: (() -> Unit)?)

internal fun textInputTraitsOf(modifier: Modifier): TextInputTraits {
    var type = BlazeKeyboardType.Default
    var caps = BlazeTextInputAutocapitalization.Sentences
    var focus: FocusBindingElement? = null
    var submit = BlazeSubmitLabel.Automatic
    var onSubmit: (() -> Unit)? = null
    modifier.foldIn(Unit) { _, e ->
        when (e) {
            is KeyboardTypeElement -> type = e.type
            is AutocapitalizationElement -> caps = e.autocapitalization
            is FocusBindingElement -> focus = e
            is SubmitLabelElement -> submit = e.label
            is OnSubmitElement -> onSubmit = e.action
        }
    }
    return TextInputTraits(type, caps, focus, submit, onSubmit)
}

@Suppress("UNCHECKED_CAST")
internal fun FocusBindingElement.report(focused: Boolean) {
    val s = state as BlazeFocusState<Any?>
    if (focused) s.value = value else if (s.value == value) s.value = null
}
