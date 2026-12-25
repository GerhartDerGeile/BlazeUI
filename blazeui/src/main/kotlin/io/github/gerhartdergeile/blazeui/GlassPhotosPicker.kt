package io.github.gerhartdergeile.blazeui

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * SwiftUI `PhotosPicker(selection:, matching: .images) { label }`: tapping [label] opens the system's photo picker (on
 * Android its own, as the iPhone shows the iOS), and the picked image arrives in [onPick]. With [glass] it is drawn as
 * `.buttonStyle(.glass)` ([BlazeButton]), otherwise as a plain button.
 */
@Composable
fun BlazePhotosPicker(onPick: (ImageBitmap) -> Unit, modifier: Modifier = Modifier, glass: Boolean = false,
    label: @Composable () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pick = rememberUpdatedState(onPick)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val image = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
                }.getOrNull()
            }
            if (image != null) pick.value(image)
        }
    }
    val open = { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    if (glass) BlazeButton(onClick = open, modifier = modifier, content = label)
    else androidx.compose.foundation.layout.Box(modifier.clickable(onClick = open)) { label() }
}
