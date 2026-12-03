package com.scanner.offline.ui.screen.tools

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FlashlightOff
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import com.scanner.offline.data.storage.StorageManager
import com.scanner.offline.engine.ocr.BarcodeContentParser
import com.scanner.offline.engine.ocr.BarcodeHit
import com.scanner.offline.engine.ocr.BarcodeScannerEngine
import com.scanner.offline.util.BitmapUtils
import com.scanner.offline.util.UriUtils
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import javax.inject.Inject

@HiltViewModel
class BarcodeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val scanner: BarcodeScannerEngine,
    private val storage: StorageManager
) : ViewModel() {

    fun scan(uriString: String, onDone: (List<BarcodeHit>) -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val bmp = decode(uriString) ?: error("无法读取图片")
                    try {
                        scanner.scan(bmp)
                    } finally {
                        bmp.recycle()
                        storage.deleteCacheFileIfTemp(uriString)
                    }
                }
            }.onSuccess(onDone).onFailure { onError(it.message ?: "识别失败") }
        }
    }

    fun scanBitmap(bitmap: Bitmap, onFound: (List<BarcodeHit>) -> Unit) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.Default) {
                    try {
                        scanner.scan(bitmap)
                    } finally {
                        bitmap.recycle()
                    }
                }
            }.onSuccess { list ->
                if (list.isNotEmpty()) onFound(list)
            }
        }
    }

    /** 直接把 CameraX ImageProxy 交给 MLKit MediaImage 识别，零 Bitmap 拷贝且安全关闭 ImageProxy。 */
    @androidx.annotation.OptIn(ExperimentalGetImage::class)
    fun scanImageProxy(proxy: ImageProxy, onFound: (List<BarcodeHit>) -> Unit) {
        val mediaImage = proxy.image
        if (mediaImage == null) {
            proxy.close()
            return
        }
        viewModelScope.launch {
            try {
                val list = runCatching {
                    scanner.scanMediaImage(mediaImage, proxy.imageInfo.rotationDegrees)
                }.getOrDefault(emptyList())
                if (list.isNotEmpty()) onFound(list)
            } finally {
                proxy.close()
            }
        }
    }

    private fun decode(imageUri: String) =
        File(imageUri).takeIf { it.exists() }?.let { BitmapUtils.decode(it) }
            ?: run {
                val uri = Uri.parse(imageUri)
                if (uri.scheme == "file" || uri.scheme == null) BitmapUtils.decode(File(uri.path ?: imageUri))
                else BitmapUtils.decode(context.contentResolver, uri)
            }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalPermissionsApi::class)
@Composable
fun BarcodeScreen(onBack: () -> Unit, viewModel: BarcodeViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val cameraPermission = rememberPermissionState(Manifest.permission.CAMERA)

    var hits by remember { mutableStateOf<List<BarcodeHit>>(emptyList()) }
    var liveScan by remember { mutableStateOf(false) }
    var torchOn by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { boundCamera?.cameraControl?.enableTorch(false) }
            runCatching { cameraProvider?.unbindAll() }
            runCatching { analysisExecutor.shutdown() }
        }
    }

    DisposableEffect(liveScan) {
        onDispose {
            if (!liveScan) {
                runCatching { boundCamera?.cameraControl?.enableTorch(false) }
                runCatching { cameraProvider?.unbindAll() }
                boundCamera = null
                torchOn = false
            }
        }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { u ->
            liveScan = false
            runCatching { boundCamera?.cameraControl?.enableTorch(false) }
            runCatching { cameraProvider?.unbindAll() }
            boundCamera = null
            torchOn = false
            scope.launch {
                val path = withContext(Dispatchers.IO) {
                    UriUtils.copyUriToCache(context, u) ?: u.toString()
                }
                viewModel.scan(
                    path,
                    onDone = {
                        hits = it
                        if (it.isEmpty()) scope.launch { snack.showSnackbar("未识别到条码") }
                    },
                    onError = { scope.launch { snack.showSnackbar(it) } }
                )
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("扫码 / 条码") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
                },
                actions = {
                    if (liveScan) {
                        IconButton(onClick = {
                            torchOn = !torchOn
                            runCatching { boundCamera?.cameraControl?.enableTorch(torchOn) }
                        }) {
                            Icon(
                                if (torchOn) Icons.Outlined.FlashlightOn else Icons.Outlined.FlashlightOff,
                                contentDescription = "手电筒"
                            )
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snack) }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = {
                        if (liveScan) {
                            liveScan = false
                            torchOn = false
                            runCatching { boundCamera?.cameraControl?.enableTorch(false) }
                            runCatching { cameraProvider?.unbindAll() }
                            boundCamera = null
                        } else {
                            if (!cameraPermission.status.isGranted) {
                                cameraPermission.launchPermissionRequest()
                            }
                            liveScan = true
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.PhotoCamera, null)
                    Spacer(Modifier.padding(horizontal = 3.dp))
                    Text(if (liveScan) "停止相机扫码" else "相机实时扫码")
                }
                OutlinedButton(
                    onClick = {
                        pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.PhotoLibrary, null)
                    Spacer(Modifier.padding(horizontal = 3.dp))
                    Text("从相册识别")
                }
            }

            if (liveScan) {
                if (cameraPermission.status.isGranted) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp)
                            .clip(RoundedCornerShape(12.dp))
                    ) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                val previewView = PreviewView(ctx).apply {
                                    scaleType = PreviewView.ScaleType.FILL_CENTER
                                }
                                val future = ProcessCameraProvider.getInstance(ctx)
                                future.addListener({
                                    val provider = future.get()
                                    cameraProvider = provider
                                    val preview = Preview.Builder().build().apply {
                                        setSurfaceProvider(previewView.surfaceProvider)
                                    }
                                    var lastTs = 0L
                                    val analysis = ImageAnalysis.Builder()
                                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                        .build()
                                        .apply {
                                            setAnalyzer(analysisExecutor) { proxy ->
                                                val now = System.currentTimeMillis()
                                                if (now - lastTs < 300L) {
                                                    proxy.close()
                                                    return@setAnalyzer
                                                }
                                                lastTs = now
                                                viewModel.scanImageProxy(proxy) { found ->
                                                    hits = found
                                                    liveScan = false
                                                    torchOn = false
                                                    runCatching { boundCamera?.cameraControl?.enableTorch(false) }
                                                    boundCamera = null
                                                    runCatching { provider.unbindAll() }
                                                }
                                            }
                                        }
                                    runCatching {
                                        provider.unbindAll()
                                        val cam = provider.bindToLifecycle(
                                            lifecycleOwner,
                                            CameraSelector.DEFAULT_BACK_CAMERA,
                                            preview,
                                            analysis
                                        )
                                        boundCamera = cam
                                        cam.cameraControl.enableTorch(torchOn)
                                    }
                                }, ContextCompat.getMainExecutor(ctx))
                                previewView
                            }
                        )
                    }
                } else {
                    Text(
                        "请授予相机权限以使用实时扫码，或点击「从相册识别」",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            hits.forEach { h ->
                val parsed = remember(h.rawValue) { BarcodeContentParser.parse(h.rawValue) }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${h.format} · ${parsed.type.displayName}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (parsed.fields.isNotEmpty()) {
                            parsed.fields.forEach { (k, v) ->
                                Text("$k：$v", style = MaterialTheme.typography.bodyMedium)
                            }
                        } else {
                            Text(h.rawValue, style = MaterialTheme.typography.bodyLarge)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AssistChip(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("barcode", parsed.primaryCopyValue))
                                    scope.launch { snack.showSnackbar("已${parsed.primaryCopyLabel}") }
                                },
                                label = { Text(parsed.primaryCopyLabel) },
                                leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) }
                            )
                            if (parsed.primaryCopyValue != h.rawValue) {
                                AssistChip(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("barcode_raw", h.rawValue))
                                        scope.launch { snack.showSnackbar("已复制原始内容") }
                                    },
                                    label = { Text("复制原文") }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
