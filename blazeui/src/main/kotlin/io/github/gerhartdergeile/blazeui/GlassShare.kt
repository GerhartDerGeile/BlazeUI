package io.github.gerhartdergeile.blazeui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource

internal data class SharePayload(val multiple: Boolean, val texts: List<String>, val subject: String?)

internal fun sharePayload(itemTexts: List<String>, subject: String?, message: String?): SharePayload {
    require(itemTexts.isNotEmpty()) { "BlazeShareLink needs at least one item" }
    val texts = (if (message != null) listOf(message) else emptyList()) + itemTexts
    return SharePayload(multiple = itemTexts.size > 1, texts = texts, subject = subject)
}

internal fun shareItemTexts(items: List<*>): List<String> = items.map { item ->
    when (item) {
        is String -> item
        is Uri -> item.toString()
        else -> throw IllegalArgumentException(
            "BlazeShareLink items must be String or Uri, was ${item?.let { it::class } ?: "null"}")
    }
}

internal fun shareIntent(payload: SharePayload): Intent {
    val intent = Intent(if (payload.multiple) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND)
    intent.type = "text/plain"
    if (payload.multiple) {
        intent.putStringArrayListExtra(Intent.EXTRA_TEXT, ArrayList(payload.texts))
    } else {
        intent.putExtra(Intent.EXTRA_TEXT, payload.texts.joinToString("\n\n"))
    }
    payload.subject?.let { intent.putExtra(Intent.EXTRA_SUBJECT, it) }
    return intent
}

internal fun startShare(context: Context, payload: SharePayload) {
    val chooser = Intent.createChooser(shareIntent(payload), null)
    context.startExternalActivity(chooser)
}

internal fun openUrl(context: Context, url: Uri) {
    val intent = Intent(Intent.ACTION_VIEW, url)
    try {
        context.startExternalActivity(intent)
    } catch (e: ActivityNotFoundException) {
    }
}

private fun Context.startExternalActivity(intent: Intent) {
    val hasActivity = generateSequence(this) { (it as? ContextWrapper)?.baseContext }
        .any { it is Activity }
    if (!hasActivity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    startActivity(intent)
}

/** `false` (the default) lets [BlazeLink] open it with the system. */
fun interface BlazeOpenUrlAction {
    /** Handles [url]; `true` = handled, the system must not open it. */
    fun open(url: Uri): Boolean
}

/** The current [BlazeOpenUrlAction], as SwiftUI reads `@Environment`. */
val LocalBlazeOpenUrlAction = compositionLocalOf<BlazeOpenUrlAction> { BlazeOpenUrlAction { false } }

/** Sets [LocalBlazeOpenUrlAction] for everything inside [content], as SwiftUI's `.environment`. */
@Composable
fun ProvideBlazeOpenUrlAction(action: BlazeOpenUrlAction, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBlazeOpenUrlAction provides action, content = content)
}

@Composable
private fun ShareLinkButton(onClick: () -> Unit, modifier: Modifier, enabled: Boolean,
    content: @Composable () -> Unit) {
    if (LocalBlazeButtonStyle.current == BlazeButtonStyle.Automatic) {
        CompositionLocalProvider(LocalBlazeButtonStyle provides BlazeButtonStyle.Borderless) {
            BlazeButton(onClick, modifier, enabled = enabled, content = content)
        }
    } else {
        BlazeButton(onClick, modifier, enabled = enabled, content = content)
    }
}

/**
 * SwiftUI `ShareLink(item:subject:message)` with your own label: a button that opens Android's share sheet
 * (`ACTION_SEND` + chooser) with [item] as its text, as SwiftUI presents the system share sheet for the item. [subject]
 * becomes the intent's subject, [message] rides before the item text.
 *
 * Blaze supports only those two item kinds (and lists of them), for which SwiftUI needs no preview — URLs travel as
 * text. A preview parameter therefore does not exist here yet.
 */
@Composable
fun BlazeShareLink(item: String, subject: String? = null, message: String? = null,
    modifier: Modifier = Modifier, enabled: Boolean = true, label: @Composable () -> Unit) {
    BlazeShareLink(sharePayload(listOf(item), subject, message), modifier, enabled, label)
}

/** SwiftUI `ShareLink(item)` for a `URL` item; see [BlazeShareLink] with a [String] item. */
@Composable
fun BlazeShareLink(item: Uri, subject: String? = null, message: String? = null,
    modifier: Modifier = Modifier, enabled: Boolean = true, label: @Composable () -> Unit) {
    BlazeShareLink(sharePayload(listOf(item.toString()), subject, message), modifier, enabled, label)
}

/**
 * SwiftUI `ShareLink(items:subject:message)`: several items at once (`ACTION_SEND_MULTIPLE`); each item is a [String]
 * or a [Uri] (URLs as their text). See [BlazeShareLink] with one item.
 */
@Composable
fun BlazeShareLink(items: List<*>, subject: String? = null, message: String? = null,
    modifier: Modifier = Modifier, enabled: Boolean = true, label: @Composable () -> Unit) {
    BlazeShareLink(sharePayload(shareItemTexts(items), subject, message), modifier, enabled, label)
}

@Composable
private fun DefaultShareLabel() {
    BlazeLabel(stringResource(R.string.blazeui_share_link_default), symbol = BlazeSymbol.SquareAndArrowUp)
}

/**
 * SwiftUI `ShareLink(item)` without a label closure: the default label ("Share…"/"Teilen …" with the share symbol). See
 * [BlazeShareLink] with a label.
 */
@Composable
fun BlazeShareLink(item: String, subject: String? = null, message: String? = null,
    modifier: Modifier = Modifier, enabled: Boolean = true) {
    BlazeShareLink(item, subject, message, modifier, enabled) { DefaultShareLabel() }
}

/** SwiftUI `ShareLink(item)` without a label closure for a `URL` item; see [BlazeShareLink]. */
@Composable
fun BlazeShareLink(item: Uri, subject: String? = null, message: String? = null,
    modifier: Modifier = Modifier, enabled: Boolean = true) {
    BlazeShareLink(item, subject, message, modifier, enabled) { DefaultShareLabel() }
}

/** SwiftUI `ShareLink(_:items:…)`: [title] as the (text-only) label. See [BlazeShareLink]. */
@Composable
fun BlazeShareLink(title: String, item: String, subject: String? = null, message: String? = null,
    modifier: Modifier = Modifier, enabled: Boolean = true) {
    BlazeShareLink(item, subject, message, modifier, enabled) { BlazeText(title) }
}

/** SwiftUI `ShareLink(_:item)` for a `URL` item; see [BlazeShareLink]. */
@Composable
fun BlazeShareLink(title: String, item: Uri, subject: String? = null, message: String? = null,
    modifier: Modifier = Modifier, enabled: Boolean = true) {
    BlazeShareLink(item, subject, message, modifier, enabled) { BlazeText(title) }
}

@Composable
private fun BlazeShareLink(payload: SharePayload, modifier: Modifier, enabled: Boolean,
    label: @Composable () -> Unit) {
    val context = LocalContext.current
    ShareLinkButton(onClick = { startShare(context, payload) }, modifier = modifier, enabled = enabled,
        content = label)
}

/**
 * SwiftUI `Link(destination) { label }`: a button that opens [destination] — in the app that handles it (a Universal
 * Link's app where there is one) or the default browser. An [BlazeOpenUrlAction] in the environment may handle the URL
 * first (see [BlazeOpenUrlAction]).
 */
@Composable
fun BlazeLink(destination: Uri, modifier: Modifier = Modifier, enabled: Boolean = true,
    label: @Composable () -> Unit) {
    val context = LocalContext.current
    val handler = LocalBlazeOpenUrlAction.current
    ShareLinkButton(
        onClick = { if (!handler.open(destination)) openUrl(context, destination) },
        modifier = modifier, enabled = enabled, content = label)
}

/** SwiftUI `Link(_:destination)`: [title] as the label. See [BlazeLink] with a label. */
@Composable
fun BlazeLink(title: String, destination: Uri, modifier: Modifier = Modifier, enabled: Boolean = true) {
    BlazeLink(destination, modifier, enabled) { BlazeText(title) }
}
