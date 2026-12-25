package io.github.gerhartdergeile.blazeui

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType as ImeKeyboardType
import androidx.compose.ui.text.input.KeyboardCapitalization as ImeCapitalization
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

internal object GlassTextFieldMetrics {
    const val CARET_WIDTH = 2f
    const val CARET_OVERHANG = 1f
    const val SINGLE_LINE_EXTRA = 2f
    const val KEYBOARD_GAP = 3.67f
    val BLINK_STEPS = listOf(1f to 537.5f, 0.75f to 37.5f, 0.5f to 37.5f, 0.25f to 37.5f, 0f to 237.5f,
        0.25f to 37.5f, 0.5f to 37.5f, 0.75f to 37.5f)

    fun placeholder(dark: Boolean) =
        if (dark) Color(0xEB / 255f, 0xEB / 255f, 0xF5 / 255f, 0.298039f) else Color(0x3C / 255f, 0x3C / 255f, 0x43 / 255f, 0.298039f)
    fun tint(dark: Boolean) = if (dark) Color(0, 145, 255) else Color(0, 136, 255)
    const val SELECTION_ALPHA_LIGHT = 0.20f
    const val SELECTION_ALPHA_DARK = 0.35f
    fun selectionBackground(dark: Boolean) = tint(dark).copy(alpha = if (dark) SELECTION_ALPHA_DARK else SELECTION_ALPHA_LIGHT)

    const val EDITOR_INSET_TOP = 8f
    const val EDITOR_INSET_BOTTOM = 8f
    const val EDITOR_LINE_PADDING = 5f

    fun textEditorHeight(lines: Int, lineHeight: Float): Float {
        val n = lines.coerceAtLeast(1)
        if (n == 1) return EDITOR_INSET_TOP + lineHeight
        return lineHeight * n - if (n > 2) EDITOR_INSET_TOP * (n - 2) else 0f
    }

    fun editorHeight(fieldLines: Int, promptLines: Int, showPrompt: Boolean, lineHeight: Float): Float {
        val lines = (if (showPrompt && promptLines > fieldLines) promptLines else fieldLines).coerceAtLeast(1)
        return if (showPrompt) EDITOR_INSET_TOP + lineHeight * lines else textEditorHeight(lines, lineHeight)
    }
}

/**
 * SwiftUI `.lineLimit(min...max)` for a vertical [BlazeTextField]: grow within [lines], then scroll inside the field
 * without truncating the edited text. Constraints from the parent still apply. The last line limit wins.
 * A horizontal field, [BlazeSecureField] and [BlazeTextEditor] keep their own sizing.
 */
fun Modifier.lineLimit(lines: IntRange): Modifier {
    require(lines.first > 0 && !lines.isEmpty()) { "lineLimit must be a non-empty range of positive line counts" }
    return this then TextFieldLineLimitElement(lines)
}

private class TextFieldLineLimitNode : Modifier.Node()

private data class TextFieldLineLimitElement(val lines: IntRange) : ModifierNodeElement<TextFieldLineLimitNode>() {
    override fun create() = TextFieldLineLimitNode()
    override fun update(node: TextFieldLineLimitNode) = Unit
}

internal fun textFieldLineLimitOf(
    modifier: Modifier, axis: Orientation, secure: Boolean, editor: Boolean,
): IntRange? {
    if (axis != Orientation.Vertical || secure || editor) return null
    return modifier.foldIn<IntRange?>(null) { limit, element ->
        if (element is TextFieldLineLimitElement) element.lines else limit
    }
}

/**
 * [axis] `Vertical` is `TextField(title, text:, axis: .vertical)`: it wraps and grows line by line. While it is being
 * edited, the page it is on scrolls so the caret stays just above the keyboard, as SwiftUI does without being asked.
 * With [Modifier.lineLimit] a vertical field grows to the maximum specified number of lines, then scrolls internally.
 *
 * ```
 * BlazeTextField("Title", text = title, onTextChange = { title = it })
 * ```
 *
 * SwiftUI's input modifiers go on [modifier]: [Modifier.keyboardType], [Modifier.textInputAutocapitalization] (without
 * it sentences start with a capital, as in UIKit), [Modifier.focused] with a [rememberBlazeFocusState],
 * [Modifier.submitLabel] for the keyboard's submit key and [Modifier.onSubmit] for its action.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BlazeTextField(
    title: String,
    text: String,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    style: BlazeTextStyle = BlazeTextStyle.Body,
    axis: Orientation = Orientation.Horizontal,
) {
    GlassTextFieldImpl(title, text, onTextChange, modifier, style, axis, secure = false)
}

/**
 * SwiftUI `SecureField(title, text: $text)`: like [BlazeTextField], but the text shows as secure dots behind
 * [Modifier.password] masking in the same text style, as UIKit's `SecureField` does (its dots are excluded from
 * screenshots by the system; the field's own size is the text line's).
 *
 * ```
 * BlazeSecureField("Password", password, { password = it }, Modifier.submitLabel(BlazeSubmitLabel.Go).onSubmit { saved = true })
 * ```
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BlazeSecureField(
    title: String,
    text: String,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    style: BlazeTextStyle = BlazeTextStyle.Body,
) {
    GlassTextFieldImpl(title, text, onTextChange, modifier, style, Orientation.Horizontal, secure = true)
}

/**
 * SwiftUI's input modifiers on [modifier] apply as for [BlazeTextField] ([Modifier.keyboardType],
 * [Modifier.textInputAutocapitalization], [Modifier.focused]); the submit key inserts a newline, as in SwiftUI.
 *
 * ```
 * BlazeTextEditor(note, { note = it }, Modifier.focused(focus, Field.Note), prompt = "Write a note…")
 * ```
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BlazeTextEditor(
    text: String,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    prompt: String? = null,
    style: BlazeTextStyle = BlazeTextStyle.Body,
) {
    GlassTextFieldImpl(prompt ?: "", text, onTextChange, modifier, style, Orientation.Vertical, secure = false, editor = true)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GlassTextFieldImpl(
    title: String,
    text: String,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    style: BlazeTextStyle = BlazeTextStyle.Body,
    axis: Orientation = Orientation.Horizontal,
    secure: Boolean,
    editor: Boolean = false,
    caret: Color? = null,
    promptColor: Color? = null,
) {
    val dark = isBlazeDark()
    val density = LocalDensity.current
    val single = axis == Orientation.Horizontal
    val lineLimit = textFieldLineLimitOf(modifier, axis, secure, editor)
    var value by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    if (value.text != text) {
        value = value.copy(text = text, selection = TextRange(safeExternalTextCaret(text, value.selection.end)))
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var promptLines by remember { mutableStateOf(1) }
    var focused by remember { mutableStateOf(false) }
    val caretAlpha = remember { mutableFloatStateOf(1f) }
    val requester = remember { BringIntoViewRequester() }
    val traits = textInputTraitsOf(modifier)
    val focusRequester = remember { FocusRequester() }
    val focusBinding = traits.focus
    val wanted = focusBinding != null && focusBinding.state.value == focusBinding.value
    LaunchedEffect(wanted) {
        if (wanted && !focused) {
            androidx.compose.runtime.withFrameNanos { }
            runCatching { focusRequester.requestFocus() }
        }
    }
    val unfocusManager = LocalFocusManager.current
    val released = focusBinding != null && focusBinding.state.value == null
    LaunchedEffect(released) { if (released && focused) unfocusManager.clearFocus() }
    val color = LocalBlazeContentColor.current
    val (typeModifier, typeSize) = rememberDynamicTypeSize()
    val typeScale = textFieldTypeScale(style, typeSize, density.fontScale)
    val lineHeight = (if (single) style.fontHeight + GlassTextFieldMetrics.SINGLE_LINE_EXTRA else style.lineHeight) * typeScale
    val textStyle = style.textStyle(color, blazeBoldText()).copy(fontSize = (style.size * typeScale).sp, lineHeight = lineHeight.sp,
        lineHeightStyle = LineHeightStyle(if (single) LineHeightStyle.Alignment.Center else LineHeightStyle.Alignment.Top,
            LineHeightStyle.Trim.None))

    fun caretRect(): Rect? {
        val l = layout ?: return null
        if (!value.selection.collapsed) return null
        val offset = value.selection.end.coerceIn(0, l.layoutInput.text.length)
        val line = l.getLineForOffset(offset)
        val x = l.getCursorRect(offset).left
        val over = GlassTextFieldMetrics.CARET_OVERHANG * density.density
        val insetX = if (editor) GlassTextFieldMetrics.EDITOR_LINE_PADDING * density.density else 0f
        val insetY = if (editor) GlassTextFieldMetrics.EDITOR_INSET_TOP * density.density else 0f
        val top = if (single) 0f else l.getLineTop(line) - over + insetY
        val bottom = if (single) l.size.height.toFloat() else l.getLineBottom(line) + over + insetY
        return Rect(Offset(x + insetX, top), Size(GlassTextFieldMetrics.CARET_WIDTH * density.density, bottom - top))
    }

    LaunchedEffect(focused, value.selection, value.text, lineLimit) {
        caretAlpha.floatValue = 1f
        if (!focused || lineLimit != null) return@LaunchedEffect
        while (true) for ((alpha, ms) in GlassTextFieldMetrics.BLINK_STEPS) { caretAlpha.floatValue = alpha; delay(ms.toLong()) }
    }
    val ime = WindowInsets.ime.getBottom(density)
    val imeTarget = WindowInsets.imeAnimationTarget.getBottom(density)
    val focusManager = LocalFocusManager.current
    var imeSeen by remember { mutableStateOf(false) }
    LaunchedEffect(focused, ime > 0, imeTarget > 0) {
        if (!focused) imeSeen = false
        else if (ime > 0 || imeTarget > 0) {
            if (imeTarget > 0) imeSeen = true
            else if (imeSeen) { imeSeen = false; focusManager.clearFocus() }
        } else if (imeSeen) { imeSeen = false; focusManager.clearFocus() }
    }
    LaunchedEffect(focused, ime, value.selection, layout, lineLimit) {
        if (!focused) return@LaunchedEffect
        if (lineLimit != null) {
            requester.bringIntoView()
        } else {
            val r = caretRect() ?: return@LaunchedEffect
            requester.bringIntoView(r.copy(bottom = r.bottom + GlassTextFieldMetrics.KEYBOARD_GAP * density.density))
        }
    }

    val tint = GlassTextFieldMetrics.tint(dark)
    val handleColor = if (value.selection.collapsed) Color.Transparent else tint
    CompositionLocalProvider(LocalTextSelectionColors provides TextSelectionColors(handleColor, GlassTextFieldMetrics.selectionBackground(dark))) {
        BasicTextField(
            value = value,
            onValueChange = { value = it; if (it.text != text) onTextChange(it.text) },
            modifier = modifier
                .then(typeModifier)
                .bringIntoViewRequester(requester)
                .focusRequester(focusRequester)
                .onFocusChanged {
                    if (focused != it.isFocused) focusBinding?.report(it.isFocused)
                    focused = it.isFocused
                }
                .then(when {
                    single -> Modifier.height(with(density) { lineHeight.sp.toDp() })
                    editor -> Modifier.height(with(density) {
                        GlassTextFieldMetrics.editorHeight(layout?.lineCount ?: 1, promptLines,
                            value.text.isEmpty() && title.isNotEmpty(), lineHeight).sp.toDp()
                    })
                    else -> Modifier
                })
                .then(if (lineLimit != null) Modifier else Modifier.drawWithContent {
                    drawContent()
                    if (focused) caretRect()?.let { drawRect(caret ?: tint, it.topLeft, it.size, alpha = caretAlpha.floatValue) }
                }),
            textStyle = textStyle,
            singleLine = single,
            minLines = lineLimit?.first ?: 1,
            maxLines = lineLimit?.last ?: if (single) 1 else Int.MAX_VALUE,
            keyboardOptions = traits.keyboardOptions(secure, singleLine = single),
            keyboardActions = if (single) blazeFieldKeyboardActions(traits.onSubmit) else KeyboardActions.Default,
            visualTransformation = if (secure) androidx.compose.ui.text.input.PasswordVisualTransformation()
                else androidx.compose.ui.text.input.VisualTransformation.None,
            cursorBrush = SolidColor(if (lineLimit != null) tint else Color.Transparent),
            onTextLayout = { layout = it },
            decorationBox = { inner ->
                val content: @Composable () -> Unit = {
                    if (value.text.isEmpty()) {
                        androidx.compose.foundation.text.BasicText(title,
                            style = textStyle.copy(color = promptColor ?: GlassTextFieldMetrics.placeholder(dark)),
                            maxLines = if (editor) Int.MAX_VALUE else 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            onTextLayout = { if (editor) promptLines = it.lineCount })
                    }
                    inner()
                }
                if (editor) {
                    Box(Modifier.padding(
                        start = with(density) { GlassTextFieldMetrics.EDITOR_LINE_PADDING.dp },
                        top = with(density) { GlassTextFieldMetrics.EDITOR_INSET_TOP.dp },
                        end = with(density) { GlassTextFieldMetrics.EDITOR_LINE_PADDING.dp },
                    )) { content() }
                } else {
                    Box { content() }
                }
            },
        )
    }
}

@Composable
private fun blazeFieldKeyboardActions(field: (() -> Unit)?): KeyboardActions {
    val form = LocalBlazeFormSubmit.current
    val other = LocalBlazeFormOtherSubmit.current
    if (field == null && form == null && other == null) return KeyboardActions.Default
    val submit = field?.let { presentationAction(it) }
    val next = if (field != null || form != null) presentationAction {
        form?.invoke(BlazeFormSubmitAction.Next)
        field?.invoke()
    } else null
    val done = if (field != null || form != null) presentationAction {
        form?.invoke(BlazeFormSubmitAction.Done)
        field?.invoke()
    } else null
    val go = if (field != null || other != null) presentationAction {
        other?.invoke(BlazeSubmitLabel.Go)
        field?.invoke()
    } else null
    val search = if (field != null || other != null) presentationAction {
        other?.invoke(BlazeSubmitLabel.Search)
        field?.invoke()
    } else null
    val send = if (field != null || other != null) presentationAction {
        other?.invoke(BlazeSubmitLabel.Send)
        field?.invoke()
    } else null
    return KeyboardActions(
        onGo = go?.let { { it() } },
        onDone = done?.let { { it() } },
        onNext = next?.let { { it() } },
        onSearch = search?.let { { it() } },
        onSend = send?.let { { it() } },
        onPrevious = submit?.let { { it() } },
    )
}

internal fun safeExternalTextCaret(text: String, oldEnd: Int): Int {
    val offset = oldEnd.coerceIn(0, text.length)
    return if (offset in 1 until text.length &&
        text[offset - 1].isHighSurrogate() && text[offset].isLowSurrogate()
    ) offset + 1 else offset
}

internal fun textFieldTypeScale(style: BlazeTextStyle, typeSize: BlazeDynamicTypeSize?, fontScale: Float): Float =
    if (typeSize == null) 1f else style.pointSize(typeSize) / style.size / fontScale

internal fun TextInputTraits.keyboardOptions(secure: Boolean, singleLine: Boolean = true): KeyboardOptions = if (secure) {
    KeyboardOptions(
        capitalization = ImeCapitalization.None,
        autoCorrectEnabled = false,
        keyboardType = if (keyboardType == BlazeKeyboardType.NumberPad) ImeKeyboardType.NumberPassword else ImeKeyboardType.Password,
        imeAction = submitLabel.imeAction,
    )
} else {
    KeyboardOptions(capitalization = autocapitalization.compose, keyboardType = keyboardType.compose,
        imeAction = if (singleLine) submitLabel.imeAction else BlazeSubmitLabel.Automatic.imeAction)
}
