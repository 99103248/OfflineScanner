package com.scanner.offline.ui.screen.tools

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scanner.offline.domain.model.ExportFormat
import com.scanner.offline.domain.model.StitchMode
import com.scanner.offline.domain.usecase.SaveEditedImageUseCase
import com.scanner.offline.engine.export.BitmapStitcher
import com.scanner.offline.util.BitmapUtils
import com.scanner.offline.util.Time
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@HiltViewModel
class StitchViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val saveEdited: SaveEditedImageUseCase,
    private val storage: com.scanner.offline.data.storage.StorageManager
) : ViewModel() {
    fun stitch(uris: List<String>, mode: StitchMode, onDone: (String) -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val bmps = uris.mapNotNull { decode(it) }
                    try {
                        require(bmps.size >= 2) { "至少选两张图" }
                        val out = BitmapStitcher.stitch(bmps, mode)
                        try {
                            val r = saveEdited(out, ExportFormat.JPG, Time.nowDocName("stitch"))
                            // 仅在拼接并保存成功后清理临时缓存，失败时保留以便重试
                            uris.forEach { storage.deleteCacheFileIfTemp(it) }
                            r.displayName
                        } finally {
                            out.recycle()
                        }
                    } finally {
                        bmps.forEach { if (!it.isRecycled) it.recycle() }
                    }
                }
            }.onSuccess(onDone).onFailure { onError(it.message ?: "拼接失败") }
        }
    }
    private fun decode(imageUri: String): Bitmap? {
        File(imageUri).takeIf { it.exists() }?.let { return BitmapUtils.decode(it) }
        val uri = Uri.parse(imageUri)
        return if (uri.scheme == "file" || uri.scheme == null) BitmapUtils.decode(File(uri.path ?: imageUri))
        else BitmapUtils.decode(context.contentResolver, uri)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StitchScreen(onBack: () -> Unit, viewModel: StitchViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var uris by remember { mutableStateOf<List<String>>(emptyList()) }
    var mode by remember { mutableStateOf(StitchMode.VERTICAL) }
    var running by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { list ->
        if (list.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            running = true
            val copied = withContext(Dispatchers.IO) {
                list.mapNotNull { com.scanner.offline.util.UriUtils.copyUriToCache(context, it) }
            }
            uris = copied
            running = false
        }
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text("图片拼接") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
        })
    }, snackbarHost = { SnackbarHost(snack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (running) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Button(onClick = { pick.launch(arrayOf("image/*")) }, enabled = !running) { Text("选择多张图片") }
            Text("已选 ${uris.size} 张")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StitchMode.entries.forEach { m ->
                    FilterChip(
                        selected = mode == m,
                        onClick = { mode = m },
                        label = { Text(m.displayName) },
                        enabled = !running
                    )
                }
            }
            Button(onClick = {
                running = true
                viewModel.stitch(uris, mode,
                    onDone = {
                        running = false
                        uris = emptyList()
                        scope.launch { snack.showSnackbar("已保存 $it") }
                    },
                    onError = {
                        running = false
                        scope.launch { snack.showSnackbar(it) }
                    })
            }, enabled = uris.size >= 2 && !running, modifier = Modifier.fillMaxWidth()) {
                Text(if (running) "拼接中..." else "开始拼接")
            }
        }
    }
}
