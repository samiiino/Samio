package com.samiiino.samio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One page in the edited document. [source] is the page index in the original PDF; the other
 * fields are the edits applied on top of it. [id] is unique even for duplicated pages.
 */
internal data class PdfPageEdit(
    val id: Long,
    val source: Int,
    val rotation: Int = 0,
    val flipH: Boolean = false,
    val flipV: Boolean = false
)

private var pdfEditIdCounter = 0L
private fun nextPdfEditId(): Long = ++pdfEditIdCounter

/**
 * Wraps a [PdfRenderer] so thumbnails and export can share it safely. PdfRenderer allows only one
 * open page at a time, so every call is serialized.
 */
private class PdfEditSession(private val descriptor: ParcelFileDescriptor) : AutoCloseable {
    private val renderer = PdfRenderer(descriptor)
    private val lock = Any()
    val pageCount: Int = renderer.pageCount

    /** Page size in PDF points (1/72 inch). */
    fun pageSize(index: Int): Pair<Int, Int> = synchronized(lock) {
        renderer.openPage(index).use { it.width to it.height }
    }

    fun render(index: Int, maxEdge: Int, maxPixels: Long): Bitmap = synchronized(lock) {
        renderer.openPage(index).use { page ->
            val scale = minOf(
                maxEdge.toFloat() / max(page.width, page.height),
                sqrt(maxPixels.toDouble() / (page.width.toLong() * page.height)).toFloat()
            )
            val width = (page.width * scale).toInt().coerceAtLeast(1)
            val height = (page.height * scale).toInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        }
    }

    override fun close() {
        synchronized(lock) {
            runCatching { renderer.close() }
            runCatching { descriptor.close() }
        }
    }
}

private fun openPdfDescriptor(context: Context, file: File?, uri: String?): ParcelFileDescriptor =
    if (file != null) {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    } else {
        requireNotNull(context.contentResolver.openFileDescriptor(Uri.parse(requireNotNull(uri)), "r")) {
            "Unable to open the PDF"
        }
    }

// ---------------------------------------------------------------------------------------------
// Export: a small streaming PDF writer. Every page is rendered one at a time, compressed to JPEG
// and written straight to disk, so memory stays flat even for long documents on weak devices.
// ---------------------------------------------------------------------------------------------

private class CountingStream(private val out: OutputStream) : OutputStream() {
    var count = 0L
        private set

    override fun write(b: Int) {
        out.write(b)
        count++
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        out.write(b, off, len)
        count += len
    }

    override fun flush() = out.flush()
    override fun close() = out.close()
}

/** 2x3 affine matrix [a b c d e f], applied as x' = a*x + c*y + e, y' = b*x + d*y + f. */
private fun affineMultiply(left: DoubleArray, right: DoubleArray): DoubleArray = doubleArrayOf(
    left[0] * right[0] + left[2] * right[1],
    left[1] * right[0] + left[3] * right[1],
    left[0] * right[2] + left[2] * right[3],
    left[1] * right[2] + left[3] * right[3],
    left[0] * right[4] + left[2] * right[5] + left[4],
    left[1] * right[4] + left[3] * right[5] + left[5]
)

private fun pageMatrix(edit: PdfPageEdit, pageW: Int, pageH: Int, outW: Int, outH: Int): DoubleArray {
    val clockwise = edit.rotation * PI / 180.0
    val translateToCentre = doubleArrayOf(1.0, 0.0, 0.0, 1.0, outW / 2.0, outH / 2.0)
    // PDF's y axis points up, so a clockwise turn on screen is a negative angle here.
    val rotate = doubleArrayOf(cos(-clockwise), sin(-clockwise), -sin(-clockwise), cos(-clockwise), 0.0, 0.0)
    val flip = doubleArrayOf(if (edit.flipH) -1.0 else 1.0, 0.0, 0.0, if (edit.flipV) -1.0 else 1.0, 0.0, 0.0)
    val toPageSize = doubleArrayOf(pageW.toDouble(), 0.0, 0.0, pageH.toDouble(), 0.0, 0.0)
    val centreImage = doubleArrayOf(1.0, 0.0, 0.0, 1.0, -0.5, -0.5)
    return affineMultiply(
        translateToCentre,
        affineMultiply(rotate, affineMultiply(flip, affineMultiply(toPageSize, centreImage)))
    )
}

private fun formatNumber(value: Double): String =
    String.format(java.util.Locale.US, "%.4f", value).trimEnd('0').trimEnd('.').ifEmpty { "0" }

/**
 * Writes [pages] to [target] as a new PDF. Throws on failure. [onProgress] gets the number of
 * finished pages. Pages are stored as images, so text in the result is not selectable.
 */
private fun writeEditedPdf(
    session: PdfEditSession,
    pages: List<PdfPageEdit>,
    target: File,
    onProgress: (Int) -> Unit,
    checkActive: () -> Unit
) {
    val lowEnd = PerformanceMode.lowEnd
    val maxEdge = if (lowEnd) 1700 else 2400
    val maxPixels = if (lowEnd) 1_900_000L else 4_000_000L
    val jpegQuality = if (lowEnd) 80 else 88

    val offsets = LongArray(3 + pages.size * 3 + 1)
    val out = CountingStream(FileOutputStream(target).buffered(64 * 1024))
    out.use {
        fun text(value: String) = it.write(value.toByteArray(Charsets.ISO_8859_1))
        fun beginObject(number: Int) {
            offsets[number] = it.count
            text("$number 0 obj\n")
        }

        text("%PDF-1.4\n")
        it.write(byteArrayOf('%'.code.toByte(), 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), '\n'.code.toByte()))

        beginObject(1)
        text("<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")

        beginObject(2)
        text("<< /Type /Pages /Count ${pages.size} /Kids [")
        pages.indices.forEach { index -> text(" ${3 + index * 3} 0 R") }
        text(" ] >>\nendobj\n")

        pages.forEachIndexed { index, edit ->
            checkActive()
            val (pageW, pageH) = session.pageSize(edit.source)
            val sideways = edit.rotation % 180 != 0
            val outW = if (sideways) pageH else pageW
            val outH = if (sideways) pageW else pageH

            val bitmap = session.render(edit.source, maxEdge, maxPixels)
            val jpeg = try {
                ByteArrayOutputStream(bitmap.byteCount / 8).also { buffer ->
                    check(bitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, buffer)) {
                        "Could not compress page ${index + 1}"
                    }
                }.toByteArray()
            } finally {
                bitmap.recycle()
            }

            val pageObject = 3 + index * 3
            val contentObject = pageObject + 1
            val imageObject = pageObject + 2

            beginObject(pageObject)
            text(
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $outW $outH] " +
                    "/Resources << /XObject << /Im0 $imageObject 0 R >> >> /Contents $contentObject 0 R >>\nendobj\n"
            )

            val m = pageMatrix(edit, pageW, pageH, outW, outH)
            val content = "q ${m.joinToString(" ") { formatNumber(it) }} cm /Im0 Do Q\n"
            beginObject(contentObject)
            text("<< /Length ${content.length} >>\nstream\n$content" + "endstream\nendobj\n")

            val (imageW, imageH) = jpegSize(jpeg)
            beginObject(imageObject)
            text(
                "<< /Type /XObject /Subtype /Image /Width $imageW " +
                    "/Height $imageH /ColorSpace /DeviceRGB /BitsPerComponent 8 " +
                    "/Filter /DCTDecode /Length ${jpeg.size} >>\nstream\n"
            )
            it.write(jpeg)
            text("\nendstream\nendobj\n")
            onProgress(index + 1)
        }

        val xrefStart = it.count
        val objectCount = 3 + pages.size * 3
        text("xref\n0 $objectCount\n")
        text("0000000000 65535 f \n")
        for (number in 1 until objectCount) {
            text(String.format(java.util.Locale.US, "%010d 00000 n \n", offsets[number]))
        }
        text("trailer\n<< /Size $objectCount /Root 1 0 R >>\nstartxref\n$xrefStart\n%%EOF\n")
    }
}

/** Reads a JPEG's pixel size from its start-of-frame marker. */
private fun jpegSize(jpeg: ByteArray): Pair<Int, Int> {
    var i = 2
    while (i + 9 < jpeg.size) {
        if (jpeg[i] != 0xFF.toByte()) {
            i++
            continue
        }
        val marker = jpeg[i + 1].toInt() and 0xFF
        if (marker == 0xFF) {
            i++
            continue
        }
        val length = ((jpeg[i + 2].toInt() and 0xFF) shl 8) or (jpeg[i + 3].toInt() and 0xFF)
        // SOF0..SOF15 except DHT (C4), JPG (C8) and DAC (CC) carry the frame size.
        if (marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC) {
            val height = ((jpeg[i + 5].toInt() and 0xFF) shl 8) or (jpeg[i + 6].toInt() and 0xFF)
            val width = ((jpeg[i + 7].toInt() and 0xFF) shl 8) or (jpeg[i + 8].toInt() and 0xFF)
            return width to height
        }
        i += 2 + length
    }
    error("Unreadable page image")
}

// ---------------------------------------------------------------------------------------------
// Editor UI
// ---------------------------------------------------------------------------------------------

private sealed interface SaveTarget {
    data class NewCopy(val uri: Uri) : SaveTarget
    data object Overwrite : SaveTarget
}

/**
 * Full-screen PDF page editor. [onSavedCopy] is called with the new file's URI and name after
 * "Save as new"; [onOverwritten] after the original file was replaced.
 */
@Composable
internal fun PdfEditorScreen(
    title: String,
    pdfFile: File?,
    pdfUri: String?,
    originalUri: String,
    onClose: () -> Unit,
    onSavedCopy: (Uri, String) -> Unit,
    onOverwritten: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fg = MaterialTheme.colorScheme.onSurface

    var sessionError by remember { mutableStateOf<String?>(null) }
    val session = remember(pdfFile, pdfUri) {
        runCatching { PdfEditSession(openPdfDescriptor(context, pdfFile, pdfUri)) }
            .onFailure { sessionError = it.message ?: "Could not open the PDF for editing." }
            .getOrNull()
    }
    DisposableEffect(session) { onDispose { session?.close() } }

    if (session == null) {
        AlertDialog(
            onDismissRequest = onClose,
            title = { Text("Can't edit this PDF") },
            text = { Text(sessionError ?: "Could not open the PDF.") },
            confirmButton = { TextButton(onClick = onClose) { Text("OK") } }
        )
        return
    }

    val initial = remember(session) { List(session.pageCount) { PdfPageEdit(nextPdfEditId(), it) } }
    var pages by remember(session) { mutableStateOf(initial) }
    var undoStack by remember(session) { mutableStateOf(listOf<List<PdfPageEdit>>()) }
    var selected by remember(session) { mutableStateOf(setOf<Long>()) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var confirmOverwrite by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var saveProgress by remember { mutableStateOf<Int?>(null) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var saveJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    val dirty = pages != initial
    val thumbEdge = if (PerformanceMode.lowEnd) 180 else 260
    val thumbPixels = if (PerformanceMode.lowEnd) 45_000L else 90_000L
    val thumbCache = remember(session) {
        object : LruCache<Int, Bitmap>(
            (Runtime.getRuntime().maxMemory() / 24L).coerceIn(1L * 1024L * 1024L, 8L * 1024L * 1024L).toInt()
        ) {
            override fun sizeOf(key: Int, value: Bitmap): Int = value.byteCount
        }
    }

    fun commit(next: List<PdfPageEdit>) {
        undoStack = (undoStack + listOf(pages)).takeLast(20)
        pages = next
    }

    // Rotate/flip apply to the selection, or to every page when nothing is selected.
    fun targets(): Set<Long> = if (selected.isEmpty()) pages.map { it.id }.toSet() else selected

    fun rotate(degrees: Int) {
        val ids = targets()
        commit(pages.map { if (it.id in ids) it.copy(rotation = (it.rotation + degrees + 360) % 360) else it })
    }

    fun flipHorizontal() {
        val ids = targets()
        commit(pages.map {
            if (it.id !in ids) it
            else if (it.rotation % 180 == 0) it.copy(flipH = !it.flipH) else it.copy(flipV = !it.flipV)
        })
    }

    fun flipVertical() {
        val ids = targets()
        commit(pages.map {
            if (it.id !in ids) it
            else if (it.rotation % 180 == 0) it.copy(flipV = !it.flipV) else it.copy(flipH = !it.flipH)
        })
    }

    fun deleteSelected() {
        if (selected.isEmpty()) return
        val remaining = pages.filterNot { it.id in selected }
        if (remaining.isEmpty()) {
            Toast.makeText(context, "A PDF needs at least one page.", Toast.LENGTH_SHORT).show()
            return
        }
        commit(remaining)
        selected = emptySet()
    }

    fun keepSelectedOnly() {
        if (selected.isEmpty()) return
        commit(pages.filter { it.id in selected })
        selected = emptySet()
    }

    fun duplicateSelected() {
        if (selected.isEmpty()) return
        commit(pages.flatMap { if (it.id in selected) listOf(it, it.copy(id = nextPdfEditId())) else listOf(it) })
    }

    fun moveSelected(direction: Int) {
        if (selected.isEmpty()) return
        val list = pages.toMutableList()
        val indices = if (direction < 0) list.indices else list.indices.reversed()
        var moved = false
        for (index in indices) {
            val neighbour = index + direction
            if (list[index].id in selected && neighbour in list.indices && list[neighbour].id !in selected) {
                val page = list[index]
                list[index] = list[neighbour]
                list[neighbour] = page
                moved = true
            }
        }
        if (moved) commit(list)
    }

    fun requestClose() {
        if (saveProgress != null) return
        if (dirty) confirmDiscard = true else onClose()
    }

    fun startSave(target: SaveTarget) {
        val snapshot = pages
        saveError = null
        saveProgress = 0
        saveJob = scope.launch {
            val temp = File(context.cacheDir, "pdf_edit_${System.currentTimeMillis()}.tmp")
            try {
                withContext(Dispatchers.IO) {
                    writeEditedPdf(
                        session, snapshot, temp,
                        onProgress = { done -> saveProgress = done },
                        checkActive = { ensureActive() }
                    )
                    // Never replace a file with something that does not open again.
                    ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY).use { verifyDescriptor ->
                        PdfRenderer(verifyDescriptor).use { renderer ->
                            check(renderer.pageCount == snapshot.size) { "The saved file failed verification." }
                        }
                    }
                    val destination = when (target) {
                        is SaveTarget.NewCopy -> target.uri
                        SaveTarget.Overwrite -> Uri.parse(originalUri)
                    }
                    val output = context.contentResolver.openOutputStream(destination, "wt")
                        ?: error("The file could not be opened for writing.")
                    output.use { stream -> temp.inputStream().use { it.copyTo(stream, 64 * 1024) } }
                }
                saveProgress = null
                showSaveDialog = false
                when (target) {
                    is SaveTarget.NewCopy -> {
                        val name = withContext(Dispatchers.IO) {
                            context.contentResolver.query(target.uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                                ?.use { if (it.moveToFirst()) it.getString(0) else null }
                        } ?: "$title (edited).pdf"
                        Toast.makeText(context, "Saved. Added to your library.", Toast.LENGTH_SHORT).show()
                        onSavedCopy(target.uri, name)
                    }
                    SaveTarget.Overwrite -> {
                        Toast.makeText(context, "Original PDF replaced.", Toast.LENGTH_SHORT).show()
                        onOverwritten()
                    }
                }
            } catch (cancel: CancellationException) {
                saveProgress = null
                throw cancel
            } catch (error: SecurityException) {
                saveProgress = null
                saveError = if (target == SaveTarget.Overwrite) {
                    "Android didn't give Samio permission to change this file. Your edits are kept. " +
                        "Use Save as new, or remove the book and add it again to allow overwriting."
                } else "Samio isn't allowed to write there. Choose another location."
            } catch (error: OutOfMemoryError) {
                saveProgress = null
                saveError = "The device ran out of memory while saving. Close other apps and try again."
            } catch (error: Exception) {
                saveProgress = null
                saveError = "Couldn't save the PDF: ${error.message ?: error.javaClass.simpleName}. Your edits are kept."
            } finally {
                runCatching { temp.delete() }
            }
        }
    }

    val createDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) startSave(SaveTarget.NewCopy(uri))
    }

    BackHandler(enabled = true) { requestClose() }

    BuiltInToolScaffold(
        header = {
            BuiltInToolHeader(
                title = {
                    Column {
                        Text(
                            "Edit PDF",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = fg,
                            maxLines = 1
                        )
                        Text(
                            "${pages.size} page${if (pages.size == 1) "" else "s"}" +
                                if (selected.isNotEmpty()) " · ${selected.size} selected" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { requestClose() }) {
                        Icon(
                            painterResource(R.drawable.ic_symbol_arrow_back),
                            contentDescription = "Close editor",
                            tint = fg,
                            modifier = Modifier.size(LauncherIconTokens.standard)
                        )
                    }
                },
                actions = {
                    TextButton(
                        onClick = { undoStack.lastOrNull()?.let { pages = it; undoStack = undoStack.dropLast(1); selected = emptySet() } },
                        enabled = undoStack.isNotEmpty() && saveProgress == null
                    ) { Text("Undo") }
                    TextButton(
                        onClick = { showSaveDialog = true },
                        enabled = dirty && saveProgress == null
                    ) { Text("Save", fontWeight = FontWeight.Bold) }
                }
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val hasSelection = selected.isNotEmpty()
                    AssistChip(onClick = { rotate(-90) }, label = { Text("Rotate ⟲") })
                    AssistChip(onClick = { rotate(90) }, label = { Text("Rotate ⟳") })
                    AssistChip(onClick = { flipHorizontal() }, label = { Text("Flip ↔") })
                    AssistChip(onClick = { flipVertical() }, label = { Text("Flip ↕") })
                    AssistChip(onClick = { moveSelected(-1) }, enabled = hasSelection, label = { Text("Move ◀") })
                    AssistChip(onClick = { moveSelected(1) }, enabled = hasSelection, label = { Text("Move ▶") })
                    AssistChip(onClick = { duplicateSelected() }, enabled = hasSelection, label = { Text("Duplicate") })
                    AssistChip(onClick = { deleteSelected() }, enabled = hasSelection, label = { Text("Delete") })
                    AssistChip(onClick = { keepSelectedOnly() }, enabled = hasSelection, label = { Text("Keep only") })
                    AssistChip(onClick = { commit(pages.reversed()) }, label = { Text("Reverse order") })
                    AssistChip(
                        onClick = { selected = if (selected.size == pages.size) emptySet() else pages.map { it.id }.toSet() },
                        label = { Text(if (selected.size == pages.size) "Clear" else "Select all") }
                    )
                    AssistChip(
                        onClick = { commit(initial); selected = emptySet() },
                        enabled = dirty,
                        label = { Text("Reset") }
                    )
                }
            }
        }
    ) {
        Column(Modifier.fillMaxSize()) {
            Text(
                if (selected.isEmpty()) "Tap pages to select. Rotate and flip apply to every page when none are selected."
                else "Rotate, flip, move, duplicate or delete the selected pages.",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 104.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(pages, key = { _, page -> page.id }) { index, edit ->
                    val isSelected = edit.id in selected
                    val position = index + 1
                    val thumb by produceState<Bitmap?>(thumbCache.get(edit.source), edit.source) {
                        value = thumbCache.get(edit.source) ?: withContext(Dispatchers.IO) {
                            runCatching { session.render(edit.source, thumbEdge, thumbPixels) }.getOrNull()
                        }?.also { thumbCache.put(edit.source, it) }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    selected = if (isSelected) selected - edit.id else selected + edit.id
                                },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                if (isSelected) 3.dp else 1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(6.dp)) {
                                thumb?.let { bitmap ->
                                    Image(
                                        bitmap = bitmap.asImageBitmap(),
                                        contentDescription = "Page $position",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                // Scale first, then rotate: the same order the exporter uses.
                                                scaleX = if (edit.flipH) -1f else 1f
                                                scaleY = if (edit.flipV) -1f else 1f
                                                rotationZ = edit.rotation.toFloat()
                                            }
                                    )
                                }
                            }
                        }
                        Text(
                            "$position",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else fg.copy(alpha = 0.7f),
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }
        }
    }

    if (showSaveDialog && saveProgress == null) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false; saveError = null },
            title = { Text("Save PDF") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Edited pages are saved as images, so text in the saved file can't be selected. " +
                            "Your original stays untouched unless you overwrite it.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    saveError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                    TextButton(
                        onClick = { createDocument.launch("$title (edited).pdf") },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Save as new copy", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start) }
                    TextButton(
                        onClick = { confirmOverwrite = true },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Overwrite original", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start) }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showSaveDialog = false; saveError = null }) { Text("Cancel") } }
        )
    }

    if (confirmOverwrite) {
        AlertDialog(
            onDismissRequest = { confirmOverwrite = false },
            title = { Text("Overwrite original?") },
            text = { Text("This replaces the original PDF with the edited version. It can't be undone.") },
            confirmButton = {
                TextButton(onClick = { confirmOverwrite = false; startSave(SaveTarget.Overwrite) }) { Text("Overwrite") }
            },
            dismissButton = { TextButton(onClick = { confirmOverwrite = false }) { Text("Cancel") } }
        )
    }

    saveProgress?.let { done ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Saving…") },
            text = {
                Text(
                    "Page $done of ${pages.size}",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            confirmButton = {
                TextButton(onClick = { saveJob?.cancel() }) { Text("Cancel") }
            }
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard edits?") },
            text = { Text("Your changes haven't been saved.") },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; onClose() }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") } }
        )
    }
}
