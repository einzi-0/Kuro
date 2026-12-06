package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class ParsedPartyInvite(
    val roomCode: String,
    val passphrase: String = ""
)

/**
 * Pure-Kotlin ISO/IEC 18004 QR Code encoder & Watch Party invite payload parser powered by ZXing Core.
 */
object KuroQrCodec {

    fun buildInvitePayload(roomCode: String, passphrase: String = ""): String {
        val cleanCode = roomCode.trim().uppercase().replace(Regex("[^A-Z0-9_-]"), "").take(12)
        val cleanPass = passphrase.trim().take(64)
        return if (cleanPass.isNotBlank()) "KURO:$cleanCode:$cleanPass" else "KURO:$cleanCode"
    }

    fun encodeQrMatrix(payload: String, size: Int = 256): BitMatrix? = runCatching {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 1
        )
        QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, size, size, hints)
    }.getOrNull()

    /**
     * Parses any Kuro Watch Party QR payload:
     * - `KURO:ABC123`
     * - `KURO:ABC123:secretpass`
     * - `kuro://party/ABC123?pass=secretpass`
     * - Raw 4..10 alphanumeric room code (`ABC123`)
     */
    fun parseInvitePayload(raw: String): ParsedPartyInvite? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null

        if (trimmed.startsWith("kuro://party/", ignoreCase = true)) {
            val after = trimmed.substringAfter("kuro://party/", "")
            val codePart = after.substringBefore("?").substringBefore("/").trim().uppercase()
                .replace(Regex("[^A-Z0-9_-]"), "")
            val query = after.substringAfter("?", "")
            val pass = query.split("&")
                .firstOrNull { it.startsWith("pass=", ignoreCase = true) }
                ?.substringAfter("=")
                .orEmpty()
            if (codePart.length in 4..12) {
                return ParsedPartyInvite(roomCode = codePart, passphrase = pass.trim())
            }
            return null
        }

        if (trimmed.startsWith("KURO:", ignoreCase = true)) {
            val rest = trimmed.substring(5)
            val firstColon = rest.indexOf(':')
            val codePart = if (firstColon >= 0) rest.substring(0, firstColon) else rest
            val passPart = if (firstColon >= 0) rest.substring(firstColon + 1) else ""
            val cleanCode = codePart.trim().uppercase().replace(Regex("[^A-Z0-9_-]"), "")
            if (cleanCode.length in 4..12) {
                return ParsedPartyInvite(roomCode = cleanCode, passphrase = passPart.trim())
            }
            return null
        }

        val rawUpper = trimmed.uppercase()
        if (rawUpper.matches(Regex("^[A-Z0-9]{4,10}$"))) {
            return ParsedPartyInvite(roomCode = rawUpper)
        }
        return null
    }
}

/**
 * Genuine ISO-scannable QR Code rendered cleanly on a high-contrast rounded card.
 */
@Composable
fun KuroQrCodeImage(
    payload: String,
    modifier: Modifier = Modifier
) {
    val matrix = remember(payload) { KuroQrCodec.encodeQrMatrix(payload, size = 1) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.White,
        modifier = modifier
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp)
        ) {
            if (matrix == null) return@Canvas
            val cols = matrix.width
            val rows = matrix.height
            if (cols <= 0 || rows <= 0) return@Canvas
            val cellW = size.width / cols
            val cellH = size.height / rows
            for (y in 0 until rows) {
                for (x in 0 until cols) {
                    if (matrix.get(x, y)) {
                        drawRect(
                            color = Color(0xFF0A0E12),
                            topLeft = Offset(x * cellW, y * cellH),
                            size = Size(cellW + 0.6f, cellH + 0.6f)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Real-time CameraX + ZXing QR Scanner Dialog with zero-permission Photo Picker screenshot fallback.
 */
@Composable
fun KuroQrScannerDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    onInviteScanned: (ParsedPartyInvite) -> Unit,
    onError: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scheme = MaterialTheme.colorScheme

    var hasCameraPermission by remember(visible) {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var torchEnabled by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    val scanConsumed = remember(visible) { AtomicBoolean(false) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    val galleryQrLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val decoded = decodeQrFromUri(context, uri)
        val parsed = decoded?.let { KuroQrCodec.parseInvitePayload(it) }
        if (parsed != null) {
            onInviteScanned(parsed)
            onDismiss()
        } else {
            onError("No valid Kuro Watch Party QR code found in that image.")
        }
    }

    LaunchedEffect(visible) {
        if (visible && !hasCameraPermission) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    KuroDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = "Scan Watch Party QR",
        subtitle = "Point your camera at a friend's Kuro invite QR or scan from a screenshot.",
        dismissAction = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
        confirmAction = {
            OutlinedButton(
                onClick = {
                    galleryQrLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                modifier = Modifier.testTag("qr_scan_from_photo_button")
            ) {
                Icon(Icons.Rounded.PhotoLibrary, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("From Photo")
            }
        }
    ) {
        if (!hasCameraPermission) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.Rounded.CameraAlt,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(40.dp)
                )
                Text(
                    "Camera access lets you scan a friend's Watch Party QR instantly, or choose From Photo below.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Button(onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) }) {
                    Icon(Icons.Rounded.QrCodeScanner, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Grant Camera Permission")
                }
            }
        } else {
            val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
            val reader = remember {
                MultiFormatReader().apply {
                    setHints(
                        mapOf(
                            DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                            DecodeHintType.TRY_HARDER to true
                        )
                    )
                }
            }

            DisposableEffect(visible) {
                onDispose {
                    boundCamera = null
                    analysisExecutor.shutdown()
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.Black)
                    .testTag("qr_camera_preview_box")
            ) {
                AndroidView(
                    factory = { ctx ->
                        val previewView = PreviewView(ctx).apply {
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                        }
                        val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                        cameraProviderFuture.addListener({
                            runCatching {
                                val provider = cameraProviderFuture.get()
                                val preview = Preview.Builder().build().also {
                                    it.surfaceProvider = previewView.surfaceProvider
                                }
                                val analysis = ImageAnalysis.Builder()
                                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                    .build()
                                    .also { ia ->
                                        ia.setAnalyzer(analysisExecutor) { imageProxy ->
                                            try {
                                                if (!scanConsumed.get()) {
                                                    val plane = imageProxy.planes.firstOrNull()
                                                    if (plane != null) {
                                                        val buffer = plane.buffer
                                                        val bytes = ByteArray(buffer.remaining())
                                                        buffer.get(bytes)
                                                        val source = PlanarYUVLuminanceSource(
                                                            bytes,
                                                            imageProxy.width,
                                                            imageProxy.height,
                                                            0,
                                                            0,
                                                            imageProxy.width,
                                                            imageProxy.height,
                                                            false
                                                        )
                                                        val bitmap = BinaryBitmap(HybridBinarizer(source))
                                                        val result = runCatching { reader.decodeWithState(bitmap) }.getOrNull()
                                                        reader.reset()
                                                        val parsed = result?.text?.let { KuroQrCodec.parseInvitePayload(it) }
                                                        if (parsed != null && scanConsumed.compareAndSet(false, true)) {
                                                            ContextCompat.getMainExecutor(ctx).execute {
                                                                onInviteScanned(parsed)
                                                                onDismiss()
                                                            }
                                                        }
                                                    }
                                                }
                                            } finally {
                                                imageProxy.close()
                                            }
                                        }
                                    }
                                provider.unbindAll()
                                boundCamera = provider.bindToLifecycle(
                                    lifecycleOwner,
                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                    preview,
                                    analysis
                                )
                            }
                        }, ContextCompat.getMainExecutor(ctx))
                        previewView
                    },
                    modifier = Modifier.fillMaxSize()
                )

                // Viewfinder corner brackets
                Canvas(modifier = Modifier.fillMaxSize().padding(34.dp)) {
                    val stroke = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                    val len = 28.dp.toPx()
                    val color = scheme.primary
                    // Top-left
                    drawLine(color, Offset(0f, 0f), Offset(len, 0f), stroke.width, StrokeCap.Round)
                    drawLine(color, Offset(0f, 0f), Offset(0f, len), stroke.width, StrokeCap.Round)
                    // Top-right
                    drawLine(color, Offset(size.width, 0f), Offset(size.width - len, 0f), stroke.width, StrokeCap.Round)
                    drawLine(color, Offset(size.width, 0f), Offset(size.width, len), stroke.width, StrokeCap.Round)
                    // Bottom-left
                    drawLine(color, Offset(0f, size.height), Offset(len, size.height), stroke.width, StrokeCap.Round)
                    drawLine(color, Offset(0f, size.height), Offset(0f, size.height - len), stroke.width, StrokeCap.Round)
                    // Bottom-right
                    drawLine(color, Offset(size.width, size.height), Offset(size.width - len, size.height), stroke.width, StrokeCap.Round)
                    drawLine(color, Offset(size.width, size.height), Offset(size.width, size.height - len), stroke.width, StrokeCap.Round)
                }

                // Torch button
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.Black.copy(alpha = 0.55f)
                    ) {
                        IconButton(
                            onClick = {
                                val next = !torchEnabled
                                torchEnabled = next
                                boundCamera?.cameraControl?.enableTorch(next)
                            }
                        ) {
                            Icon(
                                if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                                contentDescription = "Toggle flashlight",
                                tint = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun decodeQrFromUri(context: android.content.Context, uri: Uri): String? = runCatching {
    val bmp = context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream)
    } ?: return null
    val width = bmp.width
    val height = bmp.height
    val pixels = IntArray(width * height)
    bmp.getPixels(pixels, 0, width, 0, 0, width, height)
    val source = RGBLuminanceSource(width, height, pixels)
    val binary = BinaryBitmap(HybridBinarizer(source))
    val reader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true
            )
        )
    }
    reader.decode(binary).text
}.getOrNull()
