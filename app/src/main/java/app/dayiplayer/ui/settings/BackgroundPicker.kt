package app.dayiplayer.ui.settings

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.dayiplayer.AppGraph
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.BackgroundKind
import app.dayiplayer.data.BackgroundPhoto
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.BACKGROUND_COLOURS
import app.dayiplayer.ui.theme.BackgroundPicture
import app.dayiplayer.ui.theme.Tokens
import app.dayiplayer.ui.theme.drawBackdrop
import app.dayiplayer.ui.theme.on
import app.dayiplayer.ui.theme.pageBackground
import app.dayiplayer.ui.theme.paletteOf
import app.dayiplayer.ui.welcome.FileBrowser
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Every kind of background as a small screen that shows it behind this theme; OK puts it behind the app. "Your photo" is there once there is one. */
@Composable
internal fun BackgroundPicker(settings: AppSettings, onPick: (BackgroundKind) -> Unit) {
    val context = LocalContext.current.applicationContext
    FlowRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BackgroundKind.entries.filter { it != BackgroundKind.PHOTO || settings.backgroundPhoto != 0L }.forEach { kind ->
            val selected = kind == settings.backgroundKind
            FocusSurface(
                onClick = { onPick(kind) },
                modifier = Modifier.testTag("background_${kind.name.lowercase()}")
                    .then(if (selected) Modifier.border(1.5.dp, Tokens.Cyan, Tokens.SmallShape) else Modifier),
                container = if (selected) Tokens.Selected else Tokens.Cell,
                shape = Tokens.SmallShape,
            ) {
                Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val picture by produceState<BackgroundPicture?>(null, kind, settings.backgroundPhoto) {
                        if (kind.asset != null || kind == BackgroundKind.PHOTO) value = withContext(Dispatchers.IO) { BackgroundPhoto.read(context, kind, settings.backgroundPhoto, 320)?.let { BackgroundPicture.of(it, 0) } }
                    }
                    val palette = remember(settings, picture) { paletteOf(settings.theme).on(settings.copy(backgroundKind = kind), picture) }
                    Canvas(Modifier.size(PREVIEW, 63.dp).clip(Tokens.SmallShape)) { palette.backdrop?.let { drawBackdrop(it) } ?: drawRect(palette.background) }
                    Text(
                        kind.label, modifier = Modifier.width(PREVIEW), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            color = if (selected) Tokens.Cyan else Tokens.Text, fontSize = Tokens.CaptionSize, textAlign = TextAlign.Center,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                    )
                }
            }
        }
    }
}

private val PREVIEW = 112.dp

/** The colours a background can have; one sent from a phone that is not among them stands at the end. */
@Composable
internal fun ColourPicker(current: Int, onPick: (Int) -> Unit) {
    FlowRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        (BACKGROUND_COLOURS + current).distinct().forEach { argb ->
            val name = "#%06X".format(argb and 0xFFFFFF)
            FocusSurface(
                onClick = { onPick(argb) },
                modifier = Modifier.testTag("background_colour_$name").semantics { contentDescription = name },
                container = if (argb == current) Tokens.Selected else Tokens.Cell, shape = Tokens.SmallShape,
            ) {
                Box(
                    Modifier.padding(6.dp).size(40.dp, 30.dp).clip(Tokens.SmallShape)
                        .border(if (argb == current) 2.dp else 1.dp, if (argb == current) Tokens.Cyan else Tokens.Outline, Tokens.SmallShape),
                ) { Canvas(Modifier.fillMaxSize()) { drawRect(Color(argb)) } }
            }
        }
    }
}

/** Saves the photo and puts it behind the app; false when this device can't read it. */
internal suspend fun useBackgroundPhoto(context: Context, graph: AppGraph, open: () -> InputStream?): Boolean = withContext(Dispatchers.IO) {
    val stamp = runCatching { open()?.use { BackgroundPhoto.save(context, it) } }.getOrNull() ?: return@withContext false
    graph.settings.update { it.copy(backgroundPhoto = stamp, backgroundKind = BackgroundKind.PHOTO) }
    BackgroundPhoto.keepOnly(context, stamp)
    true
}

/** What a phone sent: a photo, or a colour as "#rrggbb". False when it is neither. */
internal suspend fun useSentBackground(context: Context, graph: AppGraph, fields: Map<String, String>): Boolean {
    val photo = fields["photo"].orEmpty()
    if (photo.isNotEmpty()) {
        return useBackgroundPhoto(context, graph) { android.util.Base64.decode(photo.substringAfter("base64,"), android.util.Base64.DEFAULT).inputStream() }
    }
    val colour = fields["colour"].orEmpty().removePrefix("#").takeIf { it.length == 6 }?.toIntOrNull(16) ?: return false
    graph.settings.update { it.copy(backgroundColour = colour or (0xFF shl 24), backgroundKind = BackgroundKind.COLOUR) }
    return true
}

/** The device's own picker of photos; [failed] when it has none (most TVs). */
@Composable
internal fun rememberPhotoPicker(onPicked: (Uri) -> Unit, failed: () -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(onPicked) }
    return { runCatching { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }.onFailure { failed() } }
}

/** A photo on a TV, its USB drive or card, picked with the remote. */
@Composable
internal fun PhotoBrowserDialog(onPicked: (Uri) -> Unit, onCancel: () -> Unit, systemPicker: () -> Unit) {
    Dialog(onCancel, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().pageBackground()) {
            FileBrowser({ onPicked(Uri.fromFile(File(it))) }, onCancel, t("Choose a photo"), setOf("jpg", "jpeg", "png", "webp"), systemPicker)
        }
    }
}
