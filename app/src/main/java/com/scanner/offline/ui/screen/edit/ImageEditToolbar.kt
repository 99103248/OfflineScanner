package com.scanner.offline.ui.screen.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.Rotate90DegreesCcw
import androidx.compose.material.icons.outlined.Rotate90DegreesCw
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.scanner.offline.R
import com.scanner.offline.domain.model.CropAspect
import com.scanner.offline.domain.model.CropStyle
import com.scanner.offline.domain.model.ExportFormat
import com.scanner.offline.domain.model.RedactStyle
import com.scanner.offline.domain.model.WatermarkPosition

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditToolbar(
    state: ImageEditUiState,
    saving: Boolean,
    onMode: (ImageEditMode) -> Unit,
    onCropStyle: (CropStyle) -> Unit,
    onDetectCorners: () -> Unit,
    onResetPerspectiveCorners: () -> Unit,
    onClearFreeform: () -> Unit,
    onApplyCrop: () -> Unit,
    onCropAspect: (CropAspect) -> Unit,
    onFlipH: () -> Unit,
    onFlipV: () -> Unit,
    onRotate: () -> Unit,
    onRotateCcw: () -> Unit,
    onFreeAngle: (Float) -> Unit,
    onApplyAngle: () -> Unit,
    onBrightness: (Float) -> Unit,
    onContrast: (Float) -> Unit,
    onApplyTone: () -> Unit,
    onFormat: (ExportFormat) -> Unit,
    onQuality: (Int) -> Unit,
    onWatermark: (String) -> Unit,
    onWatermarkPos: (WatermarkPosition) -> Unit,
    onApplyWatermark: () -> Unit,
    onPenColor: (Int) -> Unit,
    onPenWidth: (Float) -> Unit,
    onUndoStroke: () -> Unit,
    onClearStrokes: () -> Unit,
    onApplyStrokes: () -> Unit,
    onRedactStyle: (RedactStyle) -> Unit,
    onUndoRedact: () -> Unit,
    onClearRedact: () -> Unit,
    onApplyRedact: () -> Unit,
    onShare: (android.net.Uri, String) -> Unit
) {
    val mode = state.mode
    val format = state.format
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.85f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(selected = mode == ImageEditMode.CROP, onClick = { onMode(ImageEditMode.CROP) }, label = { Text("裁剪") })
            FilterChip(selected = mode == ImageEditMode.FLIP, onClick = { onMode(ImageEditMode.FLIP) }, label = { Text("翻转") })
            FilterChip(selected = mode == ImageEditMode.ADJUST, onClick = { onMode(ImageEditMode.ADJUST) }, label = { Text("调色") })
            FilterChip(selected = mode == ImageEditMode.MARK, onClick = { onMode(ImageEditMode.MARK) }, label = { Text("签名/批注") })
            FilterChip(selected = mode == ImageEditMode.REDACT, onClick = { onMode(ImageEditMode.REDACT) }, label = { Text("打码") })
        }

        if (mode == ImageEditMode.CROP) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CropStyle.entries.forEach { s ->
                    FilterChip(
                        selected = state.cropStyle == s,
                        onClick = { onCropStyle(s) },
                        label = { Text(s.displayName) }
                    )
                }
            }
        }

        val scroll = rememberScrollState()
        Row(
            modifier = Modifier.horizontalScroll(scroll),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when (mode) {
                ImageEditMode.CROP -> {
                    when (state.cropStyle) {
                        CropStyle.RECTANGLE -> {
                            CropAspect.entries.forEach { a ->
                                FilterChip(selected = state.cropAspect == a, onClick = { onCropAspect(a) }, label = { Text(a.displayName) })
                            }
                            TextButton(onClick = onApplyCrop, enabled = !saving) {
                                Text("应用裁剪", color = Color.White)
                            }
                        }
                        CropStyle.PERSPECTIVE -> {
                            TextButton(onClick = onDetectCorners, enabled = !saving) {
                                Text("自动识别", color = Color.White)
                            }
                            TextButton(onClick = onResetPerspectiveCorners, enabled = !saving) {
                                Text("铺满", color = Color.White)
                            }
                            TextButton(onClick = onApplyCrop, enabled = !saving && state.perspectiveCorners.size == 4) {
                                Text("应用拉平", color = Color.White)
                            }
                        }
                        CropStyle.FREEFORM -> {
                            TextButton(onClick = onClearFreeform, enabled = !saving && state.freeformPoints.isNotEmpty()) {
                                Text("重画", color = Color.White)
                            }
                            Text(
                                text = if (state.freeformPoints.isEmpty()) "手绘封闭轮廓" else "已形成套索",
                                color = Color.White.copy(alpha = 0.7f),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                            TextButton(onClick = onApplyCrop, enabled = !saving && state.freeformPoints.size >= 3) {
                                Text("应用裁剪", color = Color.White)
                            }
                        }
                    }
                }
                ImageEditMode.FLIP -> {
                    IconButton(onClick = onFlipH, enabled = !saving) {
                        Icon(Icons.Outlined.Flip, "水平翻转", tint = Color.White)
                    }
                    IconButton(onClick = onFlipV, enabled = !saving) {
                        Icon(Icons.Outlined.SwapVert, "垂直翻转", tint = Color.White)
                    }
                    IconButton(onClick = onRotate, enabled = !saving) {
                        Icon(Icons.Outlined.Rotate90DegreesCw, "顺时针", tint = Color.White)
                    }
                    IconButton(onClick = onRotateCcw, enabled = !saving) {
                        Icon(Icons.Outlined.Rotate90DegreesCcw, "逆时针", tint = Color.White)
                    }
                }
                ImageEditMode.ADJUST -> {
                    TextButton(onClick = onApplyTone, enabled = !saving) {
                        Text("应用调色", color = Color.White)
                    }
                }
                ImageEditMode.MARK -> {
                    listOf(
                        android.graphics.Color.BLACK to "黑签",
                        android.graphics.Color.rgb(21, 101, 192) to "蓝签",
                        android.graphics.Color.RED to "红批"
                    ).forEach { (c, label) ->
                        FilterChip(
                            selected = state.penColor == c,
                            onClick = { onPenColor(c) },
                            label = { Text(label) }
                        )
                    }
                    listOf(0.003f to "细", 0.006f to "中", 0.011f to "粗").forEach { (w, label) ->
                        FilterChip(
                            selected = kotlin.math.abs(state.penWidthRatio - w) < 0.001f,
                            onClick = { onPenWidth(w) },
                            label = { Text(label) }
                        )
                    }
                    TextButton(onClick = onUndoStroke, enabled = !saving && state.strokes.isNotEmpty()) {
                        Text("撤销笔画", color = Color.White)
                    }
                    TextButton(onClick = onClearStrokes, enabled = !saving && state.strokes.isNotEmpty()) {
                        Text("清空", color = Color.White)
                    }
                    TextButton(onClick = onApplyStrokes, enabled = !saving && state.strokes.isNotEmpty()) {
                        Text("应用签名", color = Color.White)
                    }
                    TextButton(onClick = onApplyWatermark, enabled = !saving && state.watermark.isNotBlank()) {
                        Text("加水印", color = Color.White)
                    }
                }
                ImageEditMode.REDACT -> {
                    RedactStyle.entries.forEach { s ->
                        FilterChip(
                            selected = state.redactStyle == s,
                            onClick = { onRedactStyle(s) },
                            label = { Text(s.displayName) }
                        )
                    }
                    TextButton(onClick = onUndoRedact, enabled = !saving && state.redactRects.isNotEmpty()) {
                        Text("撤销框选", color = Color.White)
                    }
                    TextButton(onClick = onClearRedact, enabled = !saving && state.redactRects.isNotEmpty()) {
                        Text("清空", color = Color.White)
                    }
                    TextButton(onClick = onApplyRedact, enabled = !saving && state.redactRects.isNotEmpty()) {
                        Text("应用打码", color = Color.White)
                    }
                }
            }
            Spacer(Modifier.size(8.dp))
            Text("另存为", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge)
            listOf(ExportFormat.JPG, ExportFormat.PNG, ExportFormat.WEBP).forEach { f ->
                FilterChip(selected = format == f, onClick = { onFormat(f) }, label = { Text(f.extension.uppercase()) }, enabled = !saving)
            }
        }

        if (mode == ImageEditMode.FLIP) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("角度 ${state.freeAngle.toInt()}°", color = Color.White, modifier = Modifier.width(88.dp))
                Slider(
                    value = state.freeAngle,
                    onValueChange = onFreeAngle,
                    valueRange = -45f..45f,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onApplyAngle) { Text("旋转", color = Color.White) }
            }
        }
        if (mode == ImageEditMode.ADJUST) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("亮度 ${state.brightness.toInt()}", color = Color.White, modifier = Modifier.width(88.dp))
                Slider(
                    value = state.brightness,
                    onValueChange = onBrightness,
                    valueRange = -80f..80f,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("对比 ${(state.contrast * 100).toInt()}%", color = Color.White, modifier = Modifier.width(88.dp))
                Slider(
                    value = state.contrast,
                    onValueChange = onContrast,
                    valueRange = 0.5f..2.0f,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        if (mode == ImageEditMode.MARK) {
            BasicTextField(
                value = state.watermark,
                onValueChange = onWatermark,
                textStyle = TextStyle(color = Color.White),
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White.copy(alpha = 0.1f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                decorationBox = { inner ->
                    Box {
                        if (state.watermark.isEmpty()) Text("输入水印文字（支持全屏斜向平铺）", color = Color.White.copy(0.5f))
                        inner()
                    }
                }
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WatermarkPosition.entries.forEach { p ->
                    FilterChip(selected = state.watermarkPos == p, onClick = { onWatermarkPos(p) }, label = { Text(p.displayName) })
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("质量 ${state.quality}", color = Color.White, style = MaterialTheme.typography.labelLarge)
            Slider(
                value = state.quality.toFloat(),
                onValueChange = { onQuality(it.toInt()) },
                valueRange = 40f..100f,
                modifier = Modifier.weight(1f)
            )
        }
        if (saving) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                Text("正在保存...", color = Color.White, style = MaterialTheme.typography.bodySmall)
            }
        }
        state.lastResult?.let { r ->
            AssistChip(
                onClick = { onShare(r.shareUri, r.mimeType) },
                label = { Text(stringResource(R.string.action_share)) },
                leadingIcon = { Icon(Icons.Outlined.IosShare, null) }
            )
        }
    }
}
