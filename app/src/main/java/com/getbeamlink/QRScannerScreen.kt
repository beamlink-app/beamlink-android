package com.getbeamlink

import android.Manifest
import android.content.pm.PackageManager
import android.util.Size
import android.util.Patterns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import org.json.JSONException
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class QRPayload(
    val name: String,
    val host: String,
    val tailscaleHost: String?,
    val port: Int,
    val fingerprint: String,
    val protocol: String,
    val version: Int,
    /** Mac 화면 QR 의 1회용 페어링 비밀. 맞으면 Mac 이 승인 알럿 없이 페어링한다. 옛 Mac QR 에는 없다. */
    val pairingSecret: String? = null,
) {
    /** 화면·로그에 그대로 찍혀도 비밀이 새지 않게 가린다(data class 기본 toString 은 모든 필드를 쓴다). */
    override fun toString(): String =
        "QRPayload(name=$name, host=$host, tailscaleHost=$tailscaleHost, port=$port, " +
            "fingerprint=$fingerprint, protocol=$protocol, version=$version, " +
            "pairingSecret=${if (pairingSecret == null) "null" else "***"})"

    companion object {
        /*
         * 페어링 QR 의 1회용 비밀
         *
         * 변경 전 정책 - QR 은 연결 정보(이름·주소·포트·지문)만 읽었고, 모든 QR 페어링이 Mac 승인 알럿을 거쳤다.
         * 변경 후 정책 - 선택 키 `pairing_secret` 을 읽어 PAIRING_REQUEST 에 그대로 돌려준다. 없으면(옛 Mac) 지금과 같다.
         * 변경 이유 - Mac 화면 앞에서 QR 을 스캔한 폰은 알럿 없이 페어링되게(QR 한 번으로 끝).
         * 영향 범위 - QR 스캔 결과만. 수동 입력·저장 기기 연결은 비밀이 없다.
         */
        fun parse(rawValue: String): QRPayload {
            val json = try {
                JSONObject(rawValue)
            } catch (error: JSONException) {
                throw IllegalArgumentException("QR payload must be valid JSON", error)
            }

            return QRPayload(
                name = json.requireString("name"),
                host = json.requireString("host"),
                tailscaleHost = json.optionalString("tailscale_host"),
                port = json.requireInt("port"),
                fingerprint = json.requireString("fingerprint"),
                protocol = json.requireString("protocol"),
                version = json.requireInt("version"),
                // 길이가 맞지 않는 값은 버린다(알럿 경로로 간다) — Mac 은 256바이트를 넘는 비밀을 보지 않는다.
                pairingSecret = json.optionalString("pairing_secret")?.takeIf { it.length <= 256 },
            ).validated()
        }
    }
}

@Composable
fun QRScannerScreen(
    onQRScanned: (QRPayload) -> Unit,
    onCancel: () -> Unit,
    onNeedHostHelp: () -> Unit,
) {
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var scanError by remember { mutableStateOf(false) }
    val cancelLocked = remember { AtomicBoolean(false) }

    fun cancelScanner() {
        if (cancelLocked.compareAndSet(false, true)) {
            onCancel()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    BackHandler(onBack = ::cancelScanner)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (hasCameraPermission) {
            QRScannerPreview(
                onQRScanned = onQRScanned,
                onInvalidQRCode = { scanError = true },
                modifier = Modifier.fillMaxSize()
            )
            QRScannerOverlay(
                scanError = scanError,
                onCancel = ::cancelScanner,
                onNeedHostHelp = onNeedHostHelp,
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
            )
        } else {
            CameraPermissionRequired(
                onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                onCancel = ::cancelScanner,
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}

@Composable
private fun QRScannerPreview(
    onQRScanned: (QRPayload) -> Unit,
    onInvalidQRCode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraProviderFuture = remember { ProcessCameraProvider.getInstance(context) }
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val scanLocked = remember { AtomicBoolean(false) }
    val disposed = remember { AtomicBoolean(false) }
    var boundCameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var boundImageAnalysis by remember { mutableStateOf<ImageAnalysis?>(null) }
    val reader = remember { BeamLinkQRCodeReader() }

    DisposableEffect(Unit) {
        onDispose {
            disposed.set(true)
            val imageAnalysis = boundImageAnalysis
            val cameraProvider = boundCameraProvider
            mainExecutor.execute {
                imageAnalysis?.clearAnalyzer()
                cameraProvider?.unbindAll()
            }
            cameraExecutor.shutdown()
        }
    }

    AndroidView(
        factory = { viewContext ->
            PreviewView(viewContext).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FIT_CENTER
                cameraProviderFuture.addListener(
                    {
                        val cameraProvider = runCatching { cameraProviderFuture.get() }.getOrNull() ?: return@addListener
                        if (disposed.get()) {
                            cameraProvider.unbindAll()
                            return@addListener
                        }
                        val preview = Preview.Builder().build().also { preview ->
                            preview.setSurfaceProvider(surfaceProvider)
                        }
                        val imageAnalysis = ImageAnalysis.Builder()
                            .setTargetResolution(Size(1280, 720))
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                            .also { analysis ->
                                analysis.setAnalyzer(
                                    cameraExecutor,
                                    QRCodeAnalyzer(
                                        reader = reader,
                                        scanLocked = scanLocked,
                                        mainExecutor = mainExecutor,
                                        onQRScanned = onQRScanned,
                                        onInvalidQRCode = onInvalidQRCode,
                                    )
                                )
                            }

                        boundCameraProvider = cameraProvider
                        boundImageAnalysis = imageAnalysis
                        cameraProvider.unbindAll()
                        cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            imageAnalysis,
                        )
                    },
                    mainExecutor
                )
            }
        },
        modifier = modifier
    )
}

@Composable
private fun QRScannerOverlay(
    scanError: Boolean,
    onCancel: () -> Unit,
    onNeedHostHelp: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 40.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.qr_scan_title),
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
            IconButton(onClick = onCancel) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.qr_cancel),
                    tint = Color.White,
                )
            }
        }

        ScannerFrame(modifier = Modifier.align(Alignment.Center))

        Card(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .padding(20.dp),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.72f))
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.QrCodeScanner,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = if (scanError) stringResource(R.string.qr_invalid) else stringResource(R.string.qr_place_hint),
                    color = if (scanError) Color(0xFFFFB4AB) else Color.White,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.qr_no_qr),
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                )
                OutlinedButton(
                    onClick = onNeedHostHelp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(R.string.install_download),
                        color = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun ScannerFrame(modifier: Modifier = Modifier) {
    val cornerColor = MaterialTheme.colorScheme.primary
    Canvas(
        modifier = modifier.size(260.dp)
    ) {
        val strokeWidth = 8.dp.toPx()
        val cornerLength = 58.dp.toPx()
        val width = size.width
        val height = size.height

        drawLine(cornerColor, Offset(0f, 0f), Offset(cornerLength, 0f), strokeWidth, StrokeCap.Round)
        drawLine(cornerColor, Offset(0f, 0f), Offset(0f, cornerLength), strokeWidth, StrokeCap.Round)
        drawLine(cornerColor, Offset(width, 0f), Offset(width - cornerLength, 0f), strokeWidth, StrokeCap.Round)
        drawLine(cornerColor, Offset(width, 0f), Offset(width, cornerLength), strokeWidth, StrokeCap.Round)
        drawLine(cornerColor, Offset(0f, height), Offset(cornerLength, height), strokeWidth, StrokeCap.Round)
        drawLine(cornerColor, Offset(0f, height), Offset(0f, height - cornerLength), strokeWidth, StrokeCap.Round)
        drawLine(cornerColor, Offset(width, height), Offset(width - cornerLength, height), strokeWidth, StrokeCap.Round)
        drawLine(cornerColor, Offset(width, height), Offset(width, height - cornerLength), strokeWidth, StrokeCap.Round)
    }
}

@Composable
private fun CameraPermissionRequired(
    onRequestPermission: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = Icons.Default.QrCodeScanner,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp)
            )
            Text(
                text = stringResource(R.string.qr_camera_permission_title),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.qr_camera_permission_body),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Button(onClick = onRequestPermission, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.qr_allow_camera))
            }
            OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.cancel))
            }
        }
    }
}

private class QRCodeAnalyzer(
    private val reader: BeamLinkQRCodeReader,
    private val scanLocked: AtomicBoolean,
    private val mainExecutor: java.util.concurrent.Executor,
    private val onQRScanned: (QRPayload) -> Unit,
    private val onInvalidQRCode: () -> Unit,
) : ImageAnalysis.Analyzer {
    override fun analyze(imageProxy: ImageProxy) {
        if (scanLocked.get()) {
            imageProxy.close()
            return
        }

        try {
            reader.decode(imageProxy)?.let { rawValue ->
                runCatching { QRPayload.parse(rawValue) }
                    .onSuccess { payload ->
                        if (scanLocked.compareAndSet(false, true)) {
                            mainExecutor.execute { onQRScanned(payload) }
                        }
                    }
                    .onFailure {
                        mainExecutor.execute { onInvalidQRCode() }
                    }
            }
        } finally {
            imageProxy.close()
        }
    }
}

private class BeamLinkQRCodeReader {
    private val reader = MultiFormatReader().apply {
        setHints(
            mapOf<DecodeHintType, Any>(
                DecodeHintType.POSSIBLE_FORMATS to listOf(com.google.zxing.BarcodeFormat.QR_CODE),
                DecodeHintType.CHARACTER_SET to "UTF-8",
                DecodeHintType.TRY_HARDER to true,
                DecodeHintType.ALSO_INVERTED to true,
            )
        )
    }

    fun decode(imageProxy: ImageProxy): String? {
        val frame = imageProxy.toLuminanceFrame()
        return decode(frame.centerSquareSource())
            ?: decode(frame.rotateClockwise().centerSquareSource())
            ?: decode(frame.rotateCounterClockwise().centerSquareSource())
            ?: decode(frame.rotateHalfTurn().centerSquareSource())
    }

    private fun decode(source: LuminanceSource): String? {
        return try {
            reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text
        } catch (_: NotFoundException) {
            null
        } finally {
            reader.reset()
        }
    }
}

private data class LuminanceFrame(
    val data: ByteArray,
    val width: Int,
    val height: Int,
) {
    fun toSource(): PlanarYUVLuminanceSource {
        return PlanarYUVLuminanceSource(
            data,
            width,
            height,
            0,
            0,
            width,
            height,
            false,
        )
    }

    fun centerSquareSource(): PlanarYUVLuminanceSource {
        val side = minOf(width, height)
        val left = (width - side) / 2
        val top = (height - side) / 2
        return PlanarYUVLuminanceSource(
            data,
            width,
            height,
            left,
            top,
            side,
            side,
            false,
        )
    }

    fun rotateClockwise(): LuminanceFrame {
        val rotated = ByteArray(data.size)
        for (y in 0 until height) {
            for (x in 0 until width) {
                rotated[x * height + (height - y - 1)] = data[y * width + x]
            }
        }
        return LuminanceFrame(rotated, height, width)
    }

    fun rotateCounterClockwise(): LuminanceFrame {
        val rotated = ByteArray(data.size)
        for (y in 0 until height) {
            for (x in 0 until width) {
                rotated[(width - x - 1) * height + y] = data[y * width + x]
            }
        }
        return LuminanceFrame(rotated, height, width)
    }

    fun rotateHalfTurn(): LuminanceFrame {
        val rotated = ByteArray(data.size)
        for (index in data.indices) {
            rotated[data.lastIndex - index] = data[index]
        }
        return LuminanceFrame(rotated, width, height)
    }
}

private fun ImageProxy.toLuminanceFrame(): LuminanceFrame {
    val plane = planes.first()
    val buffer = plane.buffer.duplicate()
    val width = this.width
    val height = this.height
    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride
    val luminance = ByteArray(width * height)

    if (pixelStride == 1 && rowStride == width) {
        buffer.rewind()
        buffer.get(luminance)
    } else {
        var offset = 0
        for (y in 0 until height) {
            for (x in 0 until width) {
                luminance[offset++] = buffer.get(y * rowStride + x * pixelStride)
            }
        }
    }

    return LuminanceFrame(luminance, width, height)
}

private fun QRPayload.validated(): QRPayload {
    require(protocol == "beamlink") { "QR protocol must be beamlink" }
    require(version == 1) { "Unsupported QR version: $version" }
    require(name.isNotBlank()) { "Device name is required" }
    require(isValidHost(host)) { "Invalid host format" }
    tailscaleHost?.let { require(isValidHost(it)) { "Invalid Tailscale host format" } }
    require(port in 1..65535) { "Invalid port range" }
    require(isValidFingerprint(fingerprint)) { "Invalid fingerprint format" }
    return copy(
        name = name.trim(),
        host = host.trim(),
        tailscaleHost = tailscaleHost?.trim(),
        fingerprint = fingerprint.trim().uppercase(Locale.US),
        protocol = protocol.trim(),
    )
}

private fun JSONObject.requireString(key: String): String {
    require(has(key)) { "Missing QR field: $key" }
    val value = getString(key).trim()
    require(value.isNotEmpty()) { "Empty QR field: $key" }
    return value
}

private fun JSONObject.optionalString(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return getString(key).trim().takeIf { it.isNotEmpty() }
}

private fun JSONObject.requireInt(key: String): Int {
    require(has(key)) { "Missing QR field: $key" }
    return try {
        getInt(key)
    } catch (error: JSONException) {
        throw IllegalArgumentException("Invalid QR field: $key", error)
    }
}

private fun isValidHost(host: String): Boolean {
    val value = host.trim()
    if (value.isEmpty() || value.length > 253 || value.any(Char::isWhitespace)) return false
    if (value.contains("://") || value.contains('/') || value.contains('@')) return false
    if (value.equals("localhost", ignoreCase = true)) return true
    if (Patterns.IP_ADDRESS.matcher(value).matches()) return true
    return value.split('.').all { label ->
        label.length in 1..63 &&
            label.first().isLetterOrDigit() &&
            label.last().isLetterOrDigit() &&
            label.all { it.isLetterOrDigit() || it == '-' }
    }
}

private fun isValidFingerprint(fingerprint: String): Boolean {
    val value = fingerprint.trim()
    val colonSeparatedHex = Regex("^([0-9A-Fa-f]{2}:){5,}[0-9A-Fa-f]{2}$")
    val plainHex = Regex("^[0-9A-Fa-f]{32,128}$")
    return colonSeparatedHex.matches(value) || plainHex.matches(value)
}
