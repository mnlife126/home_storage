package com.mnlife.homestorage.document

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mnlife.homestorage.R
import com.mnlife.homestorage.data.Account
import com.mnlife.homestorage.data.AccountStore
import com.mnlife.homestorage.data.StorageFile
import com.mnlife.homestorage.data.storage.StorageProvider
import com.mnlife.homestorage.data.storage.StorageProviders
import com.mnlife.homestorage.integration.Playback
import com.mnlife.homestorage.ui.theme.HomeStorageTheme
import com.mnlife.homestorage.util.FileTypes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Built-in document/photo viewer/editor. Opens a [StorageFile] from any storage backend (WebDAV,
 * local SAF, NFS) by resolving its [StorageProvider] and downloading the content:
 *
 *  - PDF files are rendered read-only, page by page, with the platform [PdfRenderer].
 *  - Raster images (see [FileTypes.isViewableImage]) are shown online in a pinch-to-zoom viewer, and
 *    can also be handed off to an external app.
 *  - Plain-text files (see [FileTypes.isEditableText]) open in an editable field and can be saved
 *    back to the same location via [StorageProvider.writeFile].
 */
class DocumentActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val accountId = intent.getStringExtra(EXTRA_ACCOUNT_ID)
        val filePath = intent.getStringExtra(EXTRA_FILE_PATH)
        val fileName = intent.getStringExtra(EXTRA_FILE_NAME)
        val account = accountId?.let { AccountStore.get(this).get(it) }
        if (account == null || filePath == null || fileName == null) {
            finish()
            return
        }

        val provider = StorageProviders.create(this, account)
        val file = StorageFile(path = filePath, name = fileName, isDirectory = false)

        setContent {
            HomeStorageTheme {
                DocumentScreen(
                    provider = provider,
                    file = file,
                    onBack = { finish() },
                )
            }
        }
    }

    companion object {
        private const val EXTRA_ACCOUNT_ID = "extra_account_id"
        private const val EXTRA_FILE_PATH = "extra_file_path"
        private const val EXTRA_FILE_NAME = "extra_file_name"

        /** Launch the viewer/editor for [file] from [account]. */
        fun start(context: Context, account: Account, file: StorageFile) {
            val intent = Intent(context, DocumentActivity::class.java).apply {
                putExtra(EXTRA_ACCOUNT_ID, account.id)
                putExtra(EXTRA_FILE_PATH, file.path)
                putExtra(EXTRA_FILE_NAME, file.name)
                if (context !is ComponentActivity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DocumentScreen(
    provider: StorageProvider,
    file: StorageFile,
    onBack: () -> Unit,
) {
    val isPdf = FileTypes.isPdf(file)
    val isImage = FileTypes.isViewableImage(file)
    var text by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(file.name, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    if (isImage) {
                        IconButton(onClick = {
                            if (!Playback.openExternal(context, provider, file)) {
                                android.widget.Toast.makeText(
                                    context,
                                    context.getString(R.string.no_external_player),
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }) {
                            Icon(
                                Icons.Filled.OpenInNew,
                                contentDescription = stringResource(R.string.open_with),
                            )
                        }
                    }
                    if (!isPdf && !isImage) {
                        val current = text
                        IconButton(
                            enabled = current != null && !saving,
                            onClick = {
                                if (current == null) return@IconButton
                                saving = true
                                scope.launch {
                                    val ok = runCatching {
                                        provider.writeFile(
                                            file.path,
                                            "text/plain; charset=utf-8",
                                            current.toByteArray(Charsets.UTF_8),
                                        )
                                    }.isSuccess
                                    saving = false
                                    android.widget.Toast.makeText(
                                        context,
                                        context.getString(
                                            if (ok) R.string.document_saved
                                            else R.string.document_save_failed,
                                        ),
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                        ) {
                            Icon(
                                Icons.Filled.Save,
                                contentDescription = stringResource(R.string.document_save),
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when {
                isPdf -> PdfContent(provider = provider, file = file)
                isImage -> ImageContent(provider = provider, file = file)
                else -> TextContent(
                    provider = provider,
                    file = file,
                    text = text,
                    onTextChange = { text = it },
                    onLoaded = { text = it },
                )
            }
        }
    }
}

@Composable
private fun TextContent(
    provider: StorageProvider,
    file: StorageFile,
    text: String?,
    onTextChange: (String) -> Unit,
    onLoaded: (String) -> Unit,
) {
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(file.path) {
        if (text != null) return@LaunchedEffect
        runCatching {
            withContext(Dispatchers.IO) {
                val buffer = ByteArrayOutputStream()
                provider.download(file.path, buffer)
                buffer.toString(Charsets.UTF_8.name())
            }
        }.onSuccess { onLoaded(it) }
            .onFailure { error = it.message ?: "error" }
    }

    when {
        error != null -> CenteredMessage(stringResource(R.string.document_load_failed))
        text == null -> Loading()
        else -> TextField(
            value = text,
            onValueChange = onTextChange,
            modifier = Modifier.fillMaxSize(),
            textStyle = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun PdfContent(provider: StorageProvider, file: StorageFile) {
    val context = LocalContext.current
    var pages by remember { mutableStateOf<List<Bitmap>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(file.path) {
        runCatching {
            withContext(Dispatchers.IO) {
                val temp = File.createTempFile("doc", ".pdf", context.cacheDir)
                try {
                    temp.outputStream().use { provider.download(file.path, it) }
                    renderPdf(temp)
                } finally {
                    temp.delete()
                }
            }
        }.onSuccess { pages = it }
            .onFailure { error = it.message ?: "error" }
    }

    val loaded = pages
    when {
        error != null -> CenteredMessage(stringResource(R.string.document_load_failed))
        loaded == null -> Loading()
        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(loaded) { bitmap ->
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxWidth(),
                    contentScale = ContentScale.FillWidth,
                )
            }
        }
    }
}

@Composable
private fun ImageContent(provider: StorageProvider, file: StorageFile) {
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(file.path) {
        runCatching {
            withContext(Dispatchers.IO) {
                val buffer = ByteArrayOutputStream()
                provider.download(file.path, buffer)
                decodeSampledBitmap(buffer.toByteArray())
                    ?: throw java.io.IOException("Cannot decode image")
            }
        }.onSuccess { bitmap = it }
            .onFailure { error = it.message ?: "error" }
    }

    val loaded = bitmap
    when {
        error != null -> CenteredMessage(stringResource(R.string.document_load_failed))
        loaded == null -> Loading()
        else -> ZoomableImage(bitmap = loaded)
    }
}

/** Show [bitmap] filling the screen with pinch-to-zoom and pan support. */
@Composable
private fun ZoomableImage(bitmap: Bitmap) {
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val state = rememberTransformableState { zoomChange, panChange, _ ->
        scale = (scale * zoomChange).coerceIn(1f, 5f)
        offset = if (scale <= 1f) Offset.Zero else offset + panChange
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .transformable(state),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y,
                ),
        )
    }
}

@Composable
private fun Loading() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
private fun CenteredMessage(message: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        SelectionContainer { Text(message) }
    }
}

/**
 * Decode [bytes] into a bitmap, downsampling large images to about [maxDimension] px on the longest
 * edge to keep memory in check for the on-screen viewer.
 */
private fun decodeSampledBitmap(bytes: ByteArray, maxDimension: Int = 2048): Bitmap? {
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    while (longest > 0 && longest / sample > maxDimension) {
        sample *= 2
    }
    val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
    return android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
}

/** Render every page of [file] to a bitmap sized to a fixed display width. */
private fun renderPdf(file: File): List<Bitmap> {
    val targetWidth = 1080
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
        PdfRenderer(pfd).use { renderer ->
            return (0 until renderer.pageCount).map { index ->
                renderer.openPage(index).use { page ->
                    val scale = targetWidth.toFloat() / page.width
                    val height = (page.height * scale).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(targetWidth, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
        }
    }
}
