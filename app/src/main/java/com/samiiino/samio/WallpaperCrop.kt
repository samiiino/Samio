package com.samiiino.samio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val MAX_CROP_ZOOM = 8f
private const val CROP_JPEG_QUALITY = 95

/** Crop area as fractions (0..1) of the source image's width and height. */
internal data class WallpaperCropRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

private data class CropTransform(val scale: Float, val x: Float, val y: Float)

private fun initialCropTransform(frame: Rect, imageWidth: Int, imageHeight: Int, minScale: Float): CropTransform {
    val x = frame.left + (frame.width - imageWidth * minScale) / 2f
    val y = frame.top + (frame.height - imageHeight * minScale) / 2f
    return CropTransform(minScale, x, y)
}

/** Keeps the image zoomed in enough, and positioned so it always fully covers the crop frame. */
private fun clampCropTransform(
    transform: CropTransform,
    frame: Rect,
    imageWidth: Int,
    imageHeight: Int,
    minScale: Float
): CropTransform {
    val scale = transform.scale.coerceIn(minScale, minScale * MAX_CROP_ZOOM)
    val scaledWidth = imageWidth * scale
    val scaledHeight = imageHeight * scale
    val minX = min(frame.right - scaledWidth, frame.left)
    val minY = min(frame.bottom - scaledHeight, frame.top)
    return CropTransform(
        scale = scale,
        x = transform.x.coerceIn(minX, frame.left),
        y = transform.y.coerceIn(minY, frame.top)
    )
}

/**
 * Full-screen wallpaper cropper. The crop frame always matches the device's screen shape, so
 * the saved wallpaper fills Home exactly. Pinch to zoom and drag to reposition.
 */
@Composable
internal fun WallpaperCropScreen(
    sourceUri: Uri,
    isSaving: Boolean,
    onCancel: () -> Unit,
    onConfirm: (WallpaperCropRect) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val metrics = context.resources.displayMetrics
    val aspect = metrics.widthPixels.toFloat() / metrics.heightPixels.coerceAtLeast(1).toFloat()

    BackHandler(enabled = !isSaving) { onCancel() }

    val loaded by produceState<Result<ImageBitmap>?>(initialValue = null, sourceUri) {
        value = withContext(Dispatchers.IO) {
            runCatching { decodeWallpaperForScreen(context, sourceUri) ?: error("Could not decode image") }
        }
    }
    val image = loaded?.getOrNull()

    LaunchedEffect(loaded) {
        if (loaded?.isFailure == true) {
            Toast.makeText(context, "Couldn't open this image for cropping.", Toast.LENGTH_LONG).show()
            onCancel()
        }
    }

    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    val insetTop = WindowInsets.safeDrawing.getTop(density).toFloat()
    val insetBottom = WindowInsets.safeDrawing.getBottom(density).toFloat()

    val frame: Rect? = remember(viewSize, aspect, insetTop, insetBottom) {
        if (viewSize.width <= 0 || viewSize.height <= 0) {
            null
        } else with(density) {
            val sidePadding = 24.dp.toPx()
            val topReserve = insetTop + 84.dp.toPx()
            val bottomReserve = insetBottom + 96.dp.toPx()
            val availableWidth = viewSize.width - sidePadding * 2
            val availableHeight = (viewSize.height - topReserve - bottomReserve).coerceAtLeast(1f)
            var frameWidth = availableWidth
            var frameHeight = frameWidth / aspect
            if (frameHeight > availableHeight) {
                frameHeight = availableHeight
                frameWidth = frameHeight * aspect
            }
            val left = (viewSize.width - frameWidth) / 2f
            val top = topReserve + (availableHeight - frameHeight) / 2f
            Rect(left, top, left + frameWidth, top + frameHeight)
        }
    }

    val minScale = if (image != null && frame != null) {
        max(frame.width / image.width, frame.height / image.height)
    } else 1f

    var transform by remember(image, frame) {
        mutableStateOf(
            if (image != null && frame != null) initialCropTransform(frame, image.width, image.height, minScale)
            else CropTransform(1f, 0f, 0f)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { viewSize = it }
    ) {
        if (image != null && frame != null) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(image, frame, isSaving) {
                        if (isSaving) return@pointerInput
                        detectTransformGestures { centroid, pan, zoom, _ ->
                            val current = transform
                            val newScale = (current.scale * zoom).coerceIn(minScale, minScale * MAX_CROP_ZOOM)
                            val ratio = newScale / current.scale
                            val nextX = centroid.x - (centroid.x - current.x) * ratio + pan.x
                            val nextY = centroid.y - (centroid.y - current.y) * ratio + pan.y
                            transform = clampCropTransform(
                                CropTransform(newScale, nextX, nextY),
                                frame, image.width, image.height, minScale
                            )
                        }
                    }
            ) {
                val t = transform
                drawImage(
                    image = image,
                    dstOffset = IntOffset(t.x.roundToInt(), t.y.roundToInt()),
                    dstSize = IntSize(
                        (image.width * t.scale).roundToInt(),
                        (image.height * t.scale).roundToInt()
                    ),
                    filterQuality = FilterQuality.Medium
                )

                // Dim everything outside the crop frame.
                val scrim = Color.Black.copy(alpha = 0.66f)
                drawRect(scrim, Offset.Zero, Size(size.width, frame.top))
                drawRect(scrim, Offset(0f, frame.bottom), Size(size.width, size.height - frame.bottom))
                drawRect(scrim, Offset(0f, frame.top), Size(frame.left, frame.height))
                drawRect(scrim, Offset(frame.right, frame.top), Size(size.width - frame.right, frame.height))

                // Rule-of-thirds guides and frame outline.
                val guide = Color.White.copy(alpha = 0.3f)
                val guideWidth = 1.dp.toPx()
                for (i in 1..2) {
                    val gx = frame.left + frame.width * i / 3f
                    val gy = frame.top + frame.height * i / 3f
                    drawLine(guide, Offset(gx, frame.top), Offset(gx, frame.bottom), guideWidth)
                    drawLine(guide, Offset(frame.left, gy), Offset(frame.right, gy), guideWidth)
                }
                drawRect(
                    color = Color.White,
                    topLeft = frame.topLeft,
                    size = frame.size,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        } else if (loaded == null) {
            Text(
                "Loading image…",
                color = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.align(Alignment.Center)
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 16.dp)
        ) {
            Text(
                "Crop wallpaper",
                color = Color.White,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(2.dp))
            Text(
                "Pinch to zoom, drag to reposition.",
                color = Color.White.copy(alpha = 0.7f),
                style = MaterialTheme.typography.bodyMedium
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = onCancel,
                enabled = !isSaving,
                colors = ButtonDefaults.textButtonColors(contentColor = Color.White)
            ) { Text("Cancel") }
            TextButton(
                onClick = {
                    if (image != null && frame != null) {
                        transform = initialCropTransform(frame, image.width, image.height, minScale)
                    }
                },
                enabled = !isSaving && image != null,
                colors = ButtonDefaults.textButtonColors(contentColor = Color.White)
            ) { Text("Reset") }
            Button(
                onClick = {
                    val img = image ?: return@Button
                    val f = frame ?: return@Button
                    val t = transform
                    val scaledWidth = img.width * t.scale
                    val scaledHeight = img.height * t.scale
                    onConfirm(
                        WallpaperCropRect(
                            left = (f.left - t.x) / scaledWidth,
                            top = (f.top - t.y) / scaledHeight,
                            right = (f.right - t.x) / scaledWidth,
                            bottom = (f.bottom - t.y) / scaledHeight
                        )
                    )
                },
                enabled = !isSaving && image != null && frame != null
            ) { Text(if (isSaving) "Saving…" else "Apply") }
        }
    }
}

/**
 * Crops [sourceUri] to [crop] and stores the result as the new private wallpaper file.
 * The output is capped near screen resolution so it stays within the launcher's decode limits.
 * Returns null when the image could not be cropped or saved.
 */
internal fun cropWallpaperToInternalStorage(
    context: Context,
    sourceUri: Uri,
    crop: WallpaperCropRect
): Uri {
    val directory = File(context.filesDir, "wallpapers")
    if (!directory.exists() && !directory.mkdirs()) error("cannot create wallpaper folder")

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(sourceUri)?.use { input ->
        BitmapFactory.decodeStream(input, null, bounds)
    } ?: error("cannot open the picked image")
    val sourceWidth = bounds.outWidth
    val sourceHeight = bounds.outHeight
    if (sourceWidth <= 0 || sourceHeight <= 0) error("unreadable image size")

    val left = (crop.left.coerceIn(0f, 1f) * sourceWidth).roundToInt().coerceIn(0, sourceWidth - 1)
    val top = (crop.top.coerceIn(0f, 1f) * sourceHeight).roundToInt().coerceIn(0, sourceHeight - 1)
    val right = (crop.right.coerceIn(0f, 1f) * sourceWidth).roundToInt().coerceIn(left + 1, sourceWidth)
    val bottom = (crop.bottom.coerceIn(0f, 1f) * sourceHeight).roundToInt().coerceIn(top + 1, sourceHeight)
    val regionWidth = right - left
    val regionHeight = bottom - top

    // Never upscale; cap by screen size and the launcher's pixel budget.
    val metrics = context.resources.displayMetrics
    val maxWidth = (metrics.widthPixels * PerformanceMode.wallpaperScreenFactor).toFloat()
    val maxHeight = (metrics.heightPixels * PerformanceMode.wallpaperScreenFactor).toFloat()
    val pixelScale = sqrt(PerformanceMode.wallpaperMaxPixels.toDouble() / (regionWidth.toDouble() * regionHeight))
        .toFloat()
    val scale = minOf(1f, maxWidth / regionWidth, maxHeight / regionHeight, pixelScale)
    val outWidth = (regionWidth * scale).roundToInt().coerceAtLeast(1)
    val outHeight = (regionHeight * scale).roundToInt().coerceAtLeast(1)

    var sampleSize = 1
    while (regionWidth / (sampleSize * 2) >= outWidth && regionHeight / (sampleSize * 2) >= outHeight) {
        sampleSize *= 2
    }

    val decoded: Bitmap = decodeCropRegion(
        context, sourceUri, android.graphics.Rect(left, top, right, bottom), sampleSize
    ) ?: decodeCropFallback(context, sourceUri, crop) ?: error("cannot decode the image")

    val output = if (decoded.width != outWidth || decoded.height != outHeight) {
        Bitmap.createScaledBitmap(decoded, outWidth, outHeight, true).also {
            if (it !== decoded) decoded.recycle()
        }
    } else decoded

    val temporaryFile = File.createTempFile("wallpaper-", ".tmp", directory)
    try {
        val bytes = ByteArrayOutputStream().use { stream ->
            if (!output.compress(Bitmap.CompressFormat.JPEG, CROP_JPEG_QUALITY, stream)) error("cannot save the image")
            stream.toByteArray()
        }
        temporaryFile.writeBytes(bytes)

        var target = File(directory, "custom-wallpaper-${System.currentTimeMillis()}.img")
        while (target.exists()) {
            target = File(directory, "custom-wallpaper-${System.currentTimeMillis()}-${target.name.hashCode()}.img")
        }
        if (!temporaryFile.renameTo(target)) error("cannot store the cropped file")
        val targetUri = Uri.fromFile(target)
        if (decodeWallpaperForScreen(context, targetUri) == null) {
            runCatching { target.delete() }
            error("cropped image failed validation")
        }
        return targetUri
    } finally {
        runCatching { temporaryFile.delete() }
        output.recycle()
    }
}

@Suppress("DEPRECATION")
private fun decodeCropRegion(
    context: Context,
    uri: Uri,
    region: android.graphics.Rect,
    sampleSize: Int
): Bitmap? = runCatching {
    context.contentResolver.openInputStream(uri)?.use { input ->
        // isShareable = false copies the data, so the stream can be closed afterwards.
        val decoder = BitmapRegionDecoder.newInstance(input, false) ?: return@use null
        try {
            decoder.decodeRegion(
                region,
                BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
            )
        } finally {
            decoder.recycle()
        }
    }
}.getOrNull()

/** For formats the region decoder cannot handle: crop the screen-sized decode instead. */
private fun decodeCropFallback(context: Context, uri: Uri, crop: WallpaperCropRect): Bitmap? = runCatching {
    val full = decodeWallpaperForScreen(context, uri)?.asAndroidBitmap() ?: return@runCatching null
    val left = (crop.left.coerceIn(0f, 1f) * full.width).roundToInt().coerceIn(0, full.width - 1)
    val top = (crop.top.coerceIn(0f, 1f) * full.height).roundToInt().coerceIn(0, full.height - 1)
    val right = (crop.right.coerceIn(0f, 1f) * full.width).roundToInt().coerceIn(left + 1, full.width)
    val bottom = (crop.bottom.coerceIn(0f, 1f) * full.height).roundToInt().coerceIn(top + 1, full.height)
    Bitmap.createBitmap(full, left, top, right - left, bottom - top)
}.getOrNull()
