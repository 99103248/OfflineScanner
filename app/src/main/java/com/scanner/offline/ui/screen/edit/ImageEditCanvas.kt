package com.scanner.offline.ui.screen.edit

import android.graphics.Bitmap
import android.graphics.PointF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.scanner.offline.domain.model.CropStyle
import com.scanner.offline.domain.model.RedactStyle
import com.scanner.offline.engine.image.ColoredStroke
import com.scanner.offline.engine.image.NormalizedCropRect
import kotlin.math.hypot

@Composable
internal fun UniversalCropEditor(
    bitmap: Bitmap,
    mode: ImageEditMode,
    cropStyle: CropStyle,
    cropRect: NormalizedCropRect,
    perspectiveCorners: List<PointF>,
    freeformPoints: List<PointF>,
    strokes: List<ColoredStroke>,
    redactRects: List<NormalizedCropRect>,
    redactStyle: RedactStyle,
    onRectCornerMoved: (Int, Float, Float) -> Unit,
    onRectEdgeMoved: (Int, Float) -> Unit,
    onRectTranslate: (Float, Float) -> Unit,
    onPerspectiveCornerMoved: (Int, PointF) -> Unit,
    onPerspectiveEdgeMoved: (Int, Float, Float) -> Unit,
    onPerspectiveTranslate: (Float, Float) -> Unit,
    onFreeformPointsChanged: (List<PointF>) -> Unit,
    onStroke: (Float, Float, Boolean) -> Unit,
    onRedactRect: (NormalizedCropRect) -> Unit
) {
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val handleRadiusPx = with(density) { 14.dp.toPx() }
    val cornerSlopPx = with(density) { 40.dp.toPx() }
    val edgeSlopPx = with(density) { 26.dp.toPx() }

    val displayRect = remember(canvasSize, bitmap.width, bitmap.height) {
        calcDisplayRect(canvasSize, bitmap.width, bitmap.height)
    }
    val currentDisplayRect by rememberUpdatedState(displayRect)
    val imageBitmap = remember(bitmap) {
        if (!bitmap.isRecycled) bitmap.asImageBitmap() else null
    }

    var localFreeformPoints by remember { mutableStateOf(freeformPoints) }
    LaunchedEffect(freeformPoints) {
        localFreeformPoints = freeformPoints
    }
    var localRedactRect by remember { mutableStateOf<NormalizedCropRect?>(null) }

    val currentCropRect by rememberUpdatedState(cropRect)
    val currentPerspectiveCorners by rememberUpdatedState(perspectiveCorners)
    val currentOnRectCornerMoved by rememberUpdatedState(onRectCornerMoved)
    val currentOnRectEdgeMoved by rememberUpdatedState(onRectEdgeMoved)
    val currentOnRectTranslate by rememberUpdatedState(onRectTranslate)
    val currentOnPerspectiveCornerMoved by rememberUpdatedState(onPerspectiveCornerMoved)
    val currentOnPerspectiveEdgeMoved by rememberUpdatedState(onPerspectiveEdgeMoved)
    val currentOnPerspectiveTranslate by rememberUpdatedState(onPerspectiveTranslate)
    val currentOnFreeformChanged by rememberUpdatedState(onFreeformPointsChanged)
    val currentOnStroke by rememberUpdatedState(onStroke)
    val currentOnRedactRect by rememberUpdatedState(onRedactRect)

    var activeCornerIndex by remember { mutableIntStateOf(-1) }
    var activeEdgeIndex by remember { mutableIntStateOf(-1) }

    val isCropMode = mode == ImageEditMode.CROP
    val isMarkMode = mode == ImageEditMode.MARK
    val isRedactMode = mode == ImageEditMode.REDACT

    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { canvasSize = it }
                .pointerInput(isCropMode, isMarkMode, isRedactMode, cropStyle) {
                    awaitPointerEventScope {
                        while (true) {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val rect = currentDisplayRect
                            if (rect.width <= 0f || rect.height <= 0f) continue
                            val downPos = down.position

                            if (isMarkMode) {
                                down.consume()
                                val rel = displayRectInverse(downPos, rect)
                                currentOnStroke(rel.x, rel.y, true)

                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    change.consume()
                                    val curRel = displayRectInverse(change.position, rect)
                                    currentOnStroke(curRel.x, curRel.y, false)
                                }
                            } else if (isRedactMode) {
                                down.consume()
                                val start = displayRectInverse(downPos, rect)
                                var current = NormalizedCropRect(start.x, start.y, start.x, start.y)
                                localRedactRect = current
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) break
                                        change.consume()
                                        val p = displayRectInverse(change.position, rect)
                                        current = NormalizedCropRect(
                                            left = minOf(start.x, p.x),
                                            top = minOf(start.y, p.y),
                                            right = maxOf(start.x, p.x),
                                            bottom = maxOf(start.y, p.y)
                                        )
                                        localRedactRect = current
                                    }
                                } finally {
                                    if (current.width >= 0.02f && current.height >= 0.02f) {
                                        currentOnRedactRect(current)
                                    }
                                    localRedactRect = null
                                }
                            } else if (isCropMode) {
                                when (cropStyle) {
                                    CropStyle.RECTANGLE -> {
                                        val crop = currentCropRect
                                        val corner = findNearestRectHandle(downPos, crop, rect, cornerSlopPx)
                                        val edge = if (corner < 0) findNearestRectEdge(downPos, crop, rect, edgeSlopPx) else -1
                                        val isInside = if (corner < 0 && edge < 0) isInsideCropRect(downPos, crop, rect) else false

                                        if (corner < 0 && edge < 0 && !isInside) continue

                                        down.consume()
                                        activeCornerIndex = corner
                                        activeEdgeIndex = edge

                                        val cornerAnchorOffset = if (corner in 0..3) {
                                            val cp = getRectCornerOffset(corner, crop, rect)
                                            downPos - cp
                                        } else Offset.Zero

                                        var lastPos = downPos

                                        try {
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                if (!change.pressed) break

                                                val curPos = change.position
                                                val delta = curPos - lastPos
                                                lastPos = curPos
                                                change.consume()

                                                if (corner >= 0) {
                                                    val targetPixelPos = curPos - cornerAnchorOffset
                                                    val rel = displayRectInverse(targetPixelPos, rect)
                                                    currentOnRectCornerMoved(corner, rel.x, rel.y)
                                                } else if (edge >= 0) {
                                                    val rel = displayRectInverse(curPos, rect)
                                                    val pos = if (edge == 0 || edge == 2) rel.y else rel.x
                                                    currentOnRectEdgeMoved(edge, pos)
                                                } else if (isInside) {
                                                    val dxNorm = delta.x / rect.width
                                                    val dyNorm = delta.y / rect.height
                                                    currentOnRectTranslate(dxNorm, dyNorm)
                                                }
                                            }
                                        } finally {
                                            activeCornerIndex = -1
                                            activeEdgeIndex = -1
                                        }
                                    }
                                    CropStyle.PERSPECTIVE -> {
                                        val pts = currentPerspectiveCorners
                                        val corner = findNearestPerspectiveCorner(downPos, pts, rect, cornerSlopPx)
                                        val edge = if (corner < 0) findNearestPerspectiveEdge(downPos, pts, rect, edgeSlopPx) else -1
                                        val isInside = if (corner < 0 && edge < 0) isPointInPerspectivePolygon(downPos, pts, rect) else false

                                        if (corner < 0 && edge < 0 && !isInside) continue

                                        down.consume()
                                        activeCornerIndex = corner
                                        activeEdgeIndex = edge

                                        val initialAnchorOffset = if (corner in pts.indices) {
                                            val cp = pts[corner]
                                            val pixelCp = Offset(rect.left + cp.x * rect.width, rect.top + cp.y * rect.height)
                                            downPos - pixelCp
                                        } else Offset.Zero

                                        var lastPos = downPos

                                        try {
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                if (!change.pressed) break

                                                val curPos = change.position
                                                val delta = curPos - lastPos
                                                lastPos = curPos
                                                change.consume()

                                                val dxNorm = delta.x / rect.width
                                                val dyNorm = delta.y / rect.height

                                                if (corner >= 0) {
                                                    val targetPixelPos = curPos - initialAnchorOffset
                                                    val rel = displayRectInverse(targetPixelPos, rect)
                                                    currentOnPerspectiveCornerMoved(corner, rel)
                                                } else if (edge >= 0) {
                                                    currentOnPerspectiveEdgeMoved(edge, dxNorm, dyNorm)
                                                } else if (isInside) {
                                                    currentOnPerspectiveTranslate(dxNorm, dyNorm)
                                                }
                                            }
                                        } finally {
                                            activeCornerIndex = -1
                                            activeEdgeIndex = -1
                                        }
                                    }
                                    CropStyle.FREEFORM -> {
                                        down.consume()
                                        val pts = mutableListOf(displayRectInverse(downPos, rect))
                                        localFreeformPoints = pts.toList()
                                        var lastPxPos = downPos

                                        try {
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                if (!change.pressed) break
                                                change.consume()
                                                val curPos = change.position
                                                if (hypot(curPos.x - lastPxPos.x, curPos.y - lastPxPos.y) >= 6f) {
                                                    lastPxPos = curPos
                                                    pts.add(displayRectInverse(curPos, rect))
                                                    localFreeformPoints = pts.toList()
                                                }
                                            }
                                        } finally {
                                            if (pts.size >= 3) {
                                                currentOnFreeformChanged(pts.toList())
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
        ) {
            drawScaledImage(imageBitmap, bitmap.width, bitmap.height, displayRect)

            if (isCropMode) {
                when (cropStyle) {
                    CropStyle.RECTANGLE -> drawRectCropOverlay(
                        crop = cropRect,
                        rect = displayRect,
                        handleRadius = handleRadiusPx,
                        activeCorner = activeCornerIndex,
                        activeEdge = activeEdgeIndex
                    )
                    CropStyle.PERSPECTIVE -> drawPerspectiveOverlay(
                        corners = perspectiveCorners,
                        rect = displayRect,
                        handleRadius = handleRadiusPx,
                        activeCorner = activeCornerIndex,
                        activeEdge = activeEdgeIndex
                    )
                    CropStyle.FREEFORM -> drawFreeformOverlay(
                        points = localFreeformPoints,
                        rect = displayRect
                    )
                }
            }

            val minDisplayEdge = minOf(displayRect.width, displayRect.height).coerceAtLeast(1f)
            strokes.forEach { stroke ->
                val pts = stroke.points
                if (pts.size < 2) return@forEach
                val p = Path()
                p.moveTo(displayRect.left + pts.first().first * displayRect.width, displayRect.top + pts.first().second * displayRect.height)
                pts.drop(1).forEach { (x, y) ->
                    p.lineTo(displayRect.left + x * displayRect.width, displayRect.top + y * displayRect.height)
                }
                drawPath(
                    p,
                    color = Color(stroke.color),
                    style = Stroke(width = (minDisplayEdge * stroke.widthRatio).coerceAtLeast(2.5f))
                )
            }

            if (isRedactMode) {
                redactRects.forEach { rect ->
                    drawRedactRect(rect, displayRect, redactStyle, active = false)
                }
                localRedactRect?.let { rect ->
                    drawRedactRect(rect, displayRect, redactStyle, active = true)
                }
            }
        }

        if (isCropMode && cropStyle == CropStyle.FREEFORM && localFreeformPoints.isEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 16.dp)
                    .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Text(
                    "手指在画面上滑动绘制任意封闭形状",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}
