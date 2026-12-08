package com.kotlin.card.photo

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import com.kotlin.card.R
import com.kotlin.card.data.RedactPrefs
import com.kotlin.card.filter.summarizeCounts
import com.kotlin.card.ui.ReviewPrompt
import com.kotlin.card.ui.enableEdgeToEdgeFor
import com.kotlin.card.ui.theme.CardProTheme
import com.kotlin.card.ui.theme.ThemeMode
import com.kotlin.card.ui.theme.successAccent
import com.kotlin.card.ui.typeLabeller
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Cover the sensitive parts of a screenshot or photo.
 *
 * Reached two ways: from the Photo tab's picker, and straight from another app's
 * share sheet ("Share → Card Pro" on a fresh screenshot), which is the quick
 * path. The text in the picture is read on the device and run through the same
 * redactor as typed text; what it hides is covered automatically, and the user
 * drags to cover anything else — a name, an address, a face.
 *
 * No ads on this screen. It is all drags and taps over a picture, which is the
 * worst place on any screen for a banner, and a share-sheet visitor should get
 * back to the app they came from without one.
 *
 * The original picture is only ever read, never written; what leaves is a new
 * image built from pixels, so the original's EXIF data (location, time, camera)
 * does not go with it.
 */
class PhotoRedactActivity : ComponentActivity() {

    private val prefs by lazy { RedactPrefs(this) }

    /**
     * A rating request waiting for the user to come back from the share sheet.
     * Asking while the chooser is opening would put Play's sheet behind it, or
     * have Play drop it.
     */
    private var askWhenBack = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = imageUri(intent)
        setContent {
            val darkTheme = when (prefs.themeMode) {
                ThemeMode.System -> isSystemInDarkTheme()
                ThemeMode.Dark -> true
                ThemeMode.Light -> false
            }
            DisposableEffect(darkTheme) {
                enableEdgeToEdgeFor(darkTheme)
                onDispose {}
            }
            CardProTheme(darkTheme = darkTheme) {
                PhotoRedactScreen(
                    uri = uri,
                    prefs = prefs,
                    onExported = ::onExported,
                    onClose = ::finish
                )
            }
        }
    }

    /**
     * A picture went out. Counts toward the rating request; when it is not
     * asking, tells the Photo tab (if that is who opened this) it may show an
     * interstitial. Share-sheet visitors never see one: nobody reads the result.
     */
    private fun onExported(viaShare: Boolean) {
        if (!ReviewPrompt.countFinished(prefs)) {
            setResult(RESULT_OK)
            return
        }
        // An earlier export this visit may have set OK; one interruption is enough.
        setResult(RESULT_CANCELED)
        if (viaShare) askWhenBack = true else ReviewPrompt.ask(this)
    }

    override fun onResume() {
        super.onResume()
        if (askWhenBack) {
            askWhenBack = false
            ReviewPrompt.ask(this)
        }
    }

    private fun imageUri(intent: Intent): Uri? =
        if (intent.action == Intent.ACTION_SEND) {
            IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent.data
        }
}

private sealed interface Loaded {
    data object Loading : Loaded
    data object Failed : Loaded
    class Ready(val photo: OpenedPhoto) : Loaded
}

// Covers go into saved state as one flat array, four floats per box.
private val CoversSaver = Saver<List<Box>, FloatArray>(
    save = { boxes -> FloatArray(boxes.size * 4).also { a -> boxes.forEachIndexed { i, b -> a[i * 4] = b.left; a[i * 4 + 1] = b.top; a[i * 4 + 2] = b.right; a[i * 4 + 3] = b.bottom } } },
    restore = { a -> List(a.size / 4) { i -> Box(a[i * 4], a[i * 4 + 1], a[i * 4 + 2], a[i * 4 + 3]) } }
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhotoRedactScreen(
    uri: Uri?,
    prefs: RedactPrefs,
    onExported: (viaShare: Boolean) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    // Strings through LocalResources, which follows a configuration change
    // (a language switch while the screen is open); LocalContext does not.
    val resources = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var loaded by remember { mutableStateOf<Loaded>(Loaded.Loading) }
    // Saved, so a configuration change keeps the user's edits instead of
    // reading the picture again and throwing them away.
    var covers by rememberSaveable(stateSaver = CoversSaver) { mutableStateOf(emptyList<Box>()) }
    var scanned by rememberSaveable { mutableStateOf(false) }
    var summary by rememberSaveable { mutableStateOf("") }
    var style by remember { mutableStateOf(prefs.coverStyle) }
    val history = remember { mutableStateListOf<List<Box>>() }
    var preview by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun edit(next: List<Box>) {
        history += covers
        covers = next
    }

    LaunchedEffect(uri) {
        if (uri == null) {
            loaded = Loaded.Failed
            return@LaunchedEffect
        }
        val photo = withContext(Dispatchers.IO) { runCatching { openPhoto(context, uri) }.getOrNull() }
        if (photo == null) {
            loaded = Loaded.Failed
            return@LaunchedEffect
        }
        loaded = Loaded.Ready(photo)
        if (!scanned) {
            val plan = withContext(Dispatchers.Default) {
                runCatching { planRegions(PhotoScanner.scan(photo.bitmap), prefs.maskPolicy()) }.getOrNull()
            }
            if (plan != null) {
                covers = covers + plan.regions
                summary = summarizeCounts(plan.counts, typeLabeller(context))
            }
            scanned = true
        }
    }

    val ready = loaded as? Loaded.Ready
    LaunchedEffect(ready, covers, style) {
        val photo = ready?.photo ?: return@LaunchedEffect
        delay(40)
        preview = withContext(Dispatchers.Default) { renderCovered(photo.bitmap, covers, style) }
    }

    fun export(save: Boolean) {
        val photo = ready?.photo ?: return
        if (busy) return
        busy = true
        scope.launch {
            val image = withContext(Dispatchers.Default) { renderCovered(photo.bitmap, covers, style) }
            if (save && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val ok = withContext(Dispatchers.IO) { savePhoto(context, image, photo.isJpeg) }
                if (ok) onExported(false)
                snackbar.showSnackbar(resources.getString(if (ok) R.string.photo_saved else R.string.photo_save_failed))
            } else {
                withContext(Dispatchers.IO) { sharePhoto(context, image, photo.isJpeg) }
                onExported(true)
            }
            busy = false
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = colors.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
        ) {
            // ── Top bar ──────────────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onClose) { Text(stringResource(R.string.photo_close)) }
                Text(
                    text = stringResource(R.string.photo_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onBackground,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    enabled = history.isNotEmpty(),
                    onClick = { covers = history.removeAt(history.lastIndex) }
                ) { Text(stringResource(R.string.photo_undo)) }
            }

            // ── The picture ──────────────────────────────────────────────────
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                when (val state = loaded) {
                    Loaded.Loading -> CircularProgressIndicator()
                    Loaded.Failed -> Text(
                        text = stringResource(R.string.photo_open_failed),
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    is Loaded.Ready -> {
                        val bitmap = state.photo.bitmap
                        var area by remember { mutableStateOf(IntSize.Zero) }
                        var dragFrom by remember { mutableStateOf<Offset?>(null) }
                        var dragTo by remember { mutableStateOf<Offset?>(null) }
                        // How the picture sits in the area: scaled to fit, centred.
                        val scale = if (area.width == 0) 1f else minOf(
                            area.width.toFloat() / bitmap.width,
                            area.height.toFloat() / bitmap.height
                        )
                        val shown = Size(bitmap.width * scale, bitmap.height * scale)
                        val origin = Offset((area.width - shown.width) / 2f, (area.height - shown.height) / 2f)
                        fun toImage(p: Offset) = Offset(
                            ((p.x - origin.x) / scale).coerceIn(0f, bitmap.width.toFloat()),
                            ((p.y - origin.y) / scale).coerceIn(0f, bitmap.height.toFloat())
                        )
                        val minBox = with(density) { 10.dp.toPx() }
                        val description = stringResource(R.string.photo_a11y, covers.size)

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .onSizeChanged { area = it }
                                .semantics { contentDescription = description }
                                .pointerInput(bitmap, area) {
                                    detectTapGestures { tap ->
                                        val p = toImage(tap)
                                        val hit = covers.lastOrNull { it.contains(p.x, p.y) }
                                        if (hit != null) edit(covers - hit)
                                    }
                                }
                                .pointerInput(bitmap, area) {
                                    detectDragGestures(
                                        onDragStart = { dragFrom = it; dragTo = it },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            dragTo = change.position
                                        },
                                        onDragEnd = {
                                            val a = dragFrom
                                            val b = dragTo
                                            if (a != null && b != null &&
                                                kotlin.math.abs(a.x - b.x) >= minBox &&
                                                kotlin.math.abs(a.y - b.y) >= minBox
                                            ) {
                                                val p = toImage(a)
                                                val q = toImage(b)
                                                edit(covers + Box.spanning(p.x, p.y, q.x, q.y))
                                            }
                                            dragFrom = null
                                            dragTo = null
                                        },
                                        onDragCancel = {
                                            dragFrom = null
                                            dragTo = null
                                        }
                                    )
                                }
                        ) {
                            val image = preview ?: bitmap
                            Image(
                                bitmap = image.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                            val outline = colors.primary
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val stroke = Stroke(width = 1.5.dp.toPx())
                                for (box in covers) {
                                    drawRect(
                                        color = outline,
                                        topLeft = Offset(origin.x + box.left * scale, origin.y + box.top * scale),
                                        size = Size(box.width * scale, box.height * scale),
                                        style = stroke
                                    )
                                }
                                val a = dragFrom
                                val b = dragTo
                                if (a != null && b != null) {
                                    val topLeft = Offset(minOf(a.x, b.x), minOf(a.y, b.y))
                                    val size = Size(kotlin.math.abs(a.x - b.x), kotlin.math.abs(a.y - b.y))
                                    drawRect(color = outline.copy(alpha = 0.35f), topLeft = topLeft, size = size)
                                    drawRect(color = outline, topLeft = topLeft, size = size, style = stroke)
                                }
                            }
                            if (!scanned) {
                                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                            }
                        }
                    }
                }
            }

            // ── Status, style and actions ────────────────────────────────────
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text(
                    text = when {
                        loaded is Loaded.Failed -> ""
                        !scanned -> stringResource(R.string.photo_reading)
                        summary.isNotEmpty() -> stringResource(R.string.photo_found, summary)
                        else -> stringResource(R.string.photo_none)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (summary.isNotEmpty()) colors.successAccent else colors.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.photo_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val styles = listOf(
                        stringResource(R.string.photo_style_solid) to CoverStyle.Solid,
                        stringResource(R.string.photo_style_pixelate) to CoverStyle.Pixelate
                    )
                    styles.forEachIndexed { index, (label, option) ->
                        SegmentedButton(
                            selected = style == option,
                            onClick = {
                                style = option
                                prefs.coverStyle = option
                            },
                            shape = SegmentedButtonDefaults.itemShape(index, styles.size)
                        ) { Text(label) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        modifier = Modifier.weight(2f),
                        enabled = ready != null && scanned && !busy,
                        onClick = { export(save = false) }
                    ) { Text(stringResource(R.string.photo_share), maxLines = 1) }
                    if (canSaveWithoutPermission) {
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            enabled = ready != null && scanned && !busy,
                            onClick = { export(save = true) }
                        ) { Text(stringResource(R.string.photo_save), maxLines = 1) }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.photo_privacy),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant
                )
            }
        }
    }
}
