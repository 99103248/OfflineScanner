package com.scanner.offline.ui.screen.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scanner.offline.R
import com.scanner.offline.util.ShareUtils
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageEditScreen(
    imageUri: String,
    mode: ImageEditMode,
    pageId: Long? = null,
    onBack: () -> Unit,
    viewModel: ImageEditViewModel = hiltViewModel()
) {
    LaunchedEffect(mode) { viewModel.setMode(mode) }
    LaunchedEffect(pageId) { viewModel.bindPage(pageId) }
    LaunchedEffect(imageUri) { viewModel.load(imageUri) }

    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val resources = LocalResources.current

    LaunchedEffect(state.error) {
        state.error?.let { scope.launch { snackbar.showSnackbar(it) } }
    }
    LaunchedEffect(state.lastResult) {
        state.lastResult?.let {
            scope.launch { snackbar.showSnackbar(resources.getString(R.string.success_export, it.displayName)) }
        }
    }
    LaunchedEffect(state.pageSavedMessage) {
        state.pageSavedMessage?.let { msg ->
            viewModel.consumePageSavedMessage()
            scope.launch { snackbar.showSnackbar(msg) }
        }
    }

    val title = when (state.mode) {
        ImageEditMode.CROP -> stringResource(R.string.tool_crop)
        ImageEditMode.ADJUST -> "亮度与对比度"
        ImageEditMode.MARK -> "签名 / 批注 / 水印"
        ImageEditMode.REDACT -> "打码脱敏"
        else -> stringResource(R.string.tool_flip)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::undo, enabled = state.canUndo && !state.saving) {
                        Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "撤销")
                    }
                    IconButton(onClick = viewModel::redo, enabled = state.canRedo && !state.saving) {
                        Icon(Icons.AutoMirrored.Outlined.Redo, contentDescription = "重做")
                    }
                    IconButton(onClick = viewModel::reset, enabled = state.working != null && !state.saving) {
                        Icon(Icons.Outlined.RestartAlt, contentDescription = stringResource(R.string.action_reset))
                    }
                    IconButton(
                        onClick = viewModel::save,
                        enabled = state.working != null && !state.saving && !state.loading
                    ) {
                        Icon(Icons.Outlined.Save, contentDescription = stringResource(R.string.action_save_as))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Black.copy(alpha = 0.6f),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = Color.Black
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(Color.Black)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                when {
                    state.loading -> CircularProgressIndicator(color = Color.White)
                    state.working != null -> UniversalCropEditor(
                        bitmap = state.working!!,
                        mode = state.mode,
                        cropStyle = state.cropStyle,
                        cropRect = state.cropRect,
                        perspectiveCorners = state.perspectiveCorners,
                        freeformPoints = state.freeformPoints,
                        strokes = state.strokes,
                        redactRects = state.redactRects,
                        redactStyle = state.redactStyle,
                        onRectCornerMoved = viewModel::moveCropCorner,
                        onRectEdgeMoved = viewModel::moveCropEdge,
                        onRectTranslate = viewModel::translateCrop,
                        onPerspectiveCornerMoved = viewModel::updatePerspectiveCorner,
                        onPerspectiveEdgeMoved = viewModel::movePerspectiveEdge,
                        onPerspectiveTranslate = viewModel::translatePerspective,
                        onFreeformPointsChanged = viewModel::setFreeformPoints,
                        onStroke = viewModel::addStrokePoint,
                        onRedactRect = viewModel::addRedactRect
                    )
                    else -> Text(
                        stringResource(R.string.error_no_image),
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            EditToolbar(
                state = state,
                saving = state.saving,
                onMode = viewModel::setMode,
                onCropStyle = viewModel::setCropStyle,
                onDetectCorners = viewModel::detectPerspectiveCorners,
                onResetPerspectiveCorners = viewModel::resetPerspectiveToFull,
                onClearFreeform = viewModel::clearFreeformPoints,
                onApplyCrop = viewModel::applyCrop,
                onCropAspect = viewModel::setCropAspect,
                onFlipH = viewModel::flipHorizontal,
                onFlipV = viewModel::flipVertical,
                onRotate = viewModel::rotate90,
                onRotateCcw = viewModel::rotate90Ccw,
                onFreeAngle = viewModel::setFreeAngle,
                onApplyAngle = viewModel::applyFreeAngle,
                onBrightness = viewModel::setBrightness,
                onContrast = viewModel::setContrast,
                onApplyTone = viewModel::applyToneAdjust,
                onFormat = viewModel::setFormat,
                onQuality = viewModel::setQuality,
                onWatermark = viewModel::setWatermark,
                onWatermarkPos = viewModel::setWatermarkPos,
                onApplyWatermark = viewModel::applyWatermark,
                onPenColor = viewModel::setPenColor,
                onPenWidth = viewModel::setPenWidthRatio,
                onUndoStroke = viewModel::undoStroke,
                onClearStrokes = viewModel::clearStrokes,
                onApplyStrokes = viewModel::applyStrokes,
                onRedactStyle = viewModel::setRedactStyle,
                onUndoRedact = viewModel::undoRedactRect,
                onClearRedact = viewModel::clearRedactRects,
                onApplyRedact = viewModel::applyRedaction,
                onShare = { uri, mime -> ShareUtils.share(context, uri, mime) }
            )
        }
    }
}
