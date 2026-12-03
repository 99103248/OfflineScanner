package com.scanner.offline.ui.screen.edit

import android.graphics.PointF
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.IntSize
import com.scanner.offline.domain.model.RedactStyle
import com.scanner.offline.engine.image.NormalizedCropRect
import kotlin.math.abs
import kotlin.math.hypot

internal data class DisplayRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
)

internal fun calcDisplayRect(canvas: IntSize, bw: Int, bh: Int): DisplayRect {
    if (canvas.width == 0 || canvas.height == 0 || bw == 0 || bh == 0) {
        return DisplayRect(0f, 0f, canvas.width.toFloat(), canvas.height.toFloat())
    }
    val cAspect = canvas.width.toFloat() / canvas.height
    val bAspect = bw.toFloat() / bh
    return if (bAspect > cAspect) {
        val w = canvas.width.toFloat()
        val h = w / bAspect
        DisplayRect(0f, (canvas.height - h) / 2f, w, h)
    } else {
        val h = canvas.height.toFloat()
        val w = h * bAspect
        DisplayRect((canvas.width - w) / 2f, 0f, w, h)
    }
}

internal fun displayRectInverse(p: Offset, rect: DisplayRect): PointF {
    val x = ((p.x - rect.left) / rect.width).coerceIn(0f, 1f)
    val y = ((p.y - rect.top) / rect.height).coerceIn(0f, 1f)
    return PointF(x, y)
}

internal fun getRectCornerOffset(index: Int, crop: NormalizedCropRect, rect: DisplayRect): Offset {
    val l = rect.left + crop.left * rect.width
    val t = rect.top + crop.top * rect.height
    val r = rect.left + crop.right * rect.width
    val b = rect.top + crop.bottom * rect.height
    return when (index) {
        0 -> Offset(l, t)
        1 -> Offset(r, t)
        2 -> Offset(r, b)
        3 -> Offset(l, b)
        else -> Offset(l, t)
    }
}

internal fun findNearestRectHandle(
    p: Offset,
    crop: NormalizedCropRect,
    rect: DisplayRect,
    slop: Float
): Int {
    val corners = listOf(
        getRectCornerOffset(0, crop, rect),
        getRectCornerOffset(1, crop, rect),
        getRectCornerOffset(2, crop, rect),
        getRectCornerOffset(3, crop, rect)
    )
    var best = -1
    var bestD = Float.MAX_VALUE
    corners.forEachIndexed { i, c ->
        val d = hypot(p.x - c.x, p.y - c.y)
        if (d < bestD) {
            bestD = d
            best = i
        }
    }
    return if (bestD <= slop) best else -1
}

internal fun findNearestRectEdge(
    p: Offset,
    crop: NormalizedCropRect,
    rect: DisplayRect,
    slop: Float
): Int {
    val l = rect.left + crop.left * rect.width
    val t = rect.top + crop.top * rect.height
    val r = rect.left + crop.right * rect.width
    val b = rect.top + crop.bottom * rect.height

    val distTop = if (p.x in (l - slop)..(r + slop)) abs(p.y - t) else Float.MAX_VALUE
    val distRight = if (p.y in (t - slop)..(b + slop)) abs(p.x - r) else Float.MAX_VALUE
    val distBottom = if (p.x in (l - slop)..(r + slop)) abs(p.y - b) else Float.MAX_VALUE
    val distLeft = if (p.y in (t - slop)..(b + slop)) abs(p.x - l) else Float.MAX_VALUE

    val dists = listOf(distTop, distRight, distBottom, distLeft)
    var bestEdge = -1
    var minD = Float.MAX_VALUE
    dists.forEachIndexed { i, d ->
        if (d < minD) {
            minD = d
            bestEdge = i
        }
    }
    return if (minD <= slop) bestEdge else -1
}

internal fun isInsideCropRect(p: Offset, crop: NormalizedCropRect, rect: DisplayRect): Boolean {
    val l = rect.left + crop.left * rect.width
    val t = rect.top + crop.top * rect.height
    val r = rect.left + crop.right * rect.width
    val b = rect.top + crop.bottom * rect.height
    return p.x in l..r && p.y in t..b
}

internal fun findNearestPerspectiveCorner(
    p: Offset,
    corners: List<PointF>,
    rect: DisplayRect,
    slop: Float
): Int {
    var best = -1
    var bestD = Float.MAX_VALUE
    corners.forEachIndexed { i, c ->
        val cx = rect.left + c.x * rect.width
        val cy = rect.top + c.y * rect.height
        val d = hypot(p.x - cx, p.y - cy)
        if (d < bestD) {
            bestD = d
            best = i
        }
    }
    return if (bestD <= slop) best else -1
}

internal fun findNearestPerspectiveEdge(
    p: Offset,
    corners: List<PointF>,
    rect: DisplayRect,
    slop: Float
): Int {
    if (corners.size != 4) return -1
    var bestEdge = -1
    var bestD = Float.MAX_VALUE
    for (i in 0..3) {
        val c1 = corners[i]
        val c2 = corners[(i + 1) % 4]
        val p1 = Offset(rect.left + c1.x * rect.width, rect.top + c1.y * rect.height)
        val p2 = Offset(rect.left + c2.x * rect.width, rect.top + c2.y * rect.height)
        val d = distanceToSegment(p, p1, p2)
        if (d < bestD) {
            bestD = d
            bestEdge = i
        }
    }
    return if (bestD <= slop) bestEdge else -1
}

private fun distanceToSegment(p: Offset, a: Offset, b: Offset): Float {
    val l2 = (b.x - a.x) * (b.x - a.x) + (b.y - a.y) * (b.y - a.y)
    if (l2 < 0.0001f) return hypot(p.x - a.x, p.y - a.y)
    val t = (((p.x - a.x) * (b.x - a.x) + (p.y - a.y) * (b.y - a.y)) / l2).coerceIn(0f, 1f)
    val proj = Offset(a.x + t * (b.x - a.x), a.y + t * (b.y - a.y))
    return hypot(p.x - proj.x, p.y - proj.y)
}

internal fun isPointInPerspectivePolygon(p: Offset, corners: List<PointF>, rect: DisplayRect): Boolean {
    if (corners.size < 3) return false
    val pts = corners.map { Offset(rect.left + it.x * rect.width, rect.top + it.y * rect.height) }
    var inside = false
    var j = pts.size - 1
    for (i in pts.indices) {
        val pi = pts[i]
        val pj = pts[j]
        if ((pi.y > p.y) != (pj.y > p.y) &&
            p.x < (pj.x - pi.x) * (p.y - pi.y) / (pj.y - pi.y) + pi.x
        ) {
            inside = !inside
        }
        j = i
    }
    return inside
}

internal fun DrawScope.drawRedactRect(
    rect: NormalizedCropRect,
    display: DisplayRect,
    style: RedactStyle,
    active: Boolean
) {
    val left = display.left + rect.left * display.width
    val top = display.top + rect.top * display.height
    val w = rect.width * display.width
    val h = rect.height * display.height
    if (w <= 0f || h <= 0f) return
    val fill = if (style == RedactStyle.BLACK) {
        Color.Black.copy(alpha = 0.78f)
    } else {
        Color(0xFF9C27B0).copy(alpha = 0.35f)
    }
    drawRect(color = fill, topLeft = Offset(left, top), size = Size(w, h))
    drawRect(
        color = Color.White.copy(alpha = if (active) 0.95f else 0.7f),
        topLeft = Offset(left, top),
        size = Size(w, h),
        style = Stroke(width = if (active) 3f else 2f)
    )
}

internal fun DrawScope.drawScaledImage(
    image: ImageBitmap?,
    sourceWidth: Int,
    sourceHeight: Int,
    rect: DisplayRect
) {
    if (image == null || sourceWidth <= 0 || sourceHeight <= 0) return
    val sx = rect.width / sourceWidth
    val sy = rect.height / sourceHeight
    translate(left = rect.left, top = rect.top) {
        scale(scaleX = sx, scaleY = sy, pivot = Offset.Zero) {
            drawImage(image)
        }
    }
}

internal fun DrawScope.drawRectCropOverlay(
    crop: NormalizedCropRect,
    rect: DisplayRect,
    handleRadius: Float,
    activeCorner: Int = -1,
    activeEdge: Int = -1
) {
    val l = rect.left + crop.left * rect.width
    val t = rect.top + crop.top * rect.height
    val r = rect.left + crop.right * rect.width
    val b = rect.top + crop.bottom * rect.height
    val path = Path().apply {
        moveTo(l, t)
        lineTo(r, t)
        lineTo(r, b)
        lineTo(l, b)
        close()
    }

    drawRect(Color(0x66000000), topLeft = Offset(rect.left, rect.top), size = Size(rect.width, (t - rect.top).coerceAtLeast(0f)))
    drawRect(Color(0x66000000), topLeft = Offset(rect.left, b), size = Size(rect.width, (rect.top + rect.height - b).coerceAtLeast(0f)))
    drawRect(Color(0x66000000), topLeft = Offset(rect.left, t), size = Size((l - rect.left).coerceAtLeast(0f), (b - t).coerceAtLeast(0f)))
    drawRect(Color(0x66000000), topLeft = Offset(r, t), size = Size((rect.left + rect.width - r).coerceAtLeast(0f), (b - t).coerceAtLeast(0f)))

    val w = r - l
    val h = b - t
    val gridColor = Color.White.copy(alpha = 0.25f)
    if (w > 20f && h > 20f) {
        drawLine(gridColor, Offset(l + w / 3f, t), Offset(l + w / 3f, b), strokeWidth = 1.5f)
        drawLine(gridColor, Offset(l + w * 2f / 3f, t), Offset(l + w * 2f / 3f, b), strokeWidth = 1.5f)
        drawLine(gridColor, Offset(l, t + h / 3f), Offset(r, t + h / 3f), strokeWidth = 1.5f)
        drawLine(gridColor, Offset(l, t + h * 2f / 3f), Offset(r, t + h * 2f / 3f), strokeWidth = 1.5f)
    }

    drawPath(path, color = Color.White, style = Stroke(width = 3.5f))

    val midTop = Offset((l + r) / 2f, t)
    val midRight = Offset(r, (t + b) / 2f)
    val midBottom = Offset((l + r) / 2f, b)
    val midLeft = Offset(l, (t + b) / 2f)

    drawEdgeBar(midTop, isHorizontal = true, active = activeEdge == 0)
    drawEdgeBar(midRight, isHorizontal = false, active = activeEdge == 1)
    drawEdgeBar(midBottom, isHorizontal = true, active = activeEdge == 2)
    drawEdgeBar(midLeft, isHorizontal = false, active = activeEdge == 3)

    val corners = listOf(Offset(l, t), Offset(r, t), Offset(r, b), Offset(l, b))
    corners.forEachIndexed { i, p ->
        val isActive = activeCorner == i
        val curR = if (isActive) handleRadius * 1.25f else handleRadius
        drawCircle(Color.White, radius = curR, center = p)
        drawCircle(if (isActive) Color(0xFF1E88E5) else Color(0xFF2D6CDF), radius = (curR - 3.5f).coerceAtLeast(2f), center = p)
        drawCircle(Color.White, radius = 3.5f, center = p)
    }
}

private fun DrawScope.drawEdgeBar(center: Offset, isHorizontal: Boolean, active: Boolean) {
    val barColor = if (active) Color(0xFF64B5F6) else Color.White
    val length = 24f
    val thickness = 4.5f
    val halfL = length / 2f
    val halfT = thickness / 2f

    val topLeft = if (isHorizontal) {
        Offset(center.x - halfL, center.y - halfT)
    } else {
        Offset(center.x - halfT, center.y - halfL)
    }
    val size = if (isHorizontal) {
        Size(length, thickness)
    } else {
        Size(thickness, length)
    }

    drawRoundRect(
        color = barColor,
        topLeft = topLeft,
        size = size,
        cornerRadius = CornerRadius(halfT, halfT)
    )
}

internal fun DrawScope.drawPerspectiveOverlay(
    corners: List<PointF>,
    rect: DisplayRect,
    handleRadius: Float,
    activeCorner: Int = -1,
    activeEdge: Int = -1
) {
    if (corners.size < 4) return
    val pixelCorners = corners.map {
        Offset(rect.left + it.x * rect.width, rect.top + it.y * rect.height)
    }

    val polyPath = Path()
    pixelCorners.forEachIndexed { i, p ->
        if (i == 0) polyPath.moveTo(p.x, p.y) else polyPath.lineTo(p.x, p.y)
    }
    polyPath.close()

    runCatching {
        clipPath(polyPath, clipOp = ClipOp.Difference) {
            drawRect(
                Color(0x66000000),
                topLeft = Offset(rect.left, rect.top),
                size = Size(rect.width, rect.height)
            )
        }
    }

    drawPath(polyPath, color = Color(0x332D6CDF))
    drawPerspectiveGrid(pixelCorners)
    drawPath(polyPath, color = Color.White, style = Stroke(width = 3.5f))

    if (activeEdge in 0..3) {
        val p1 = pixelCorners[activeEdge]
        val p2 = pixelCorners[(activeEdge + 1) % 4]
        drawLine(
            color = Color(0xFF64B5F6),
            start = p1,
            end = p2,
            strokeWidth = 5.5f
        )
    }

    for (i in 0..3) {
        val p1 = pixelCorners[i]
        val p2 = pixelCorners[(i + 1) % 4]
        val mid = Offset((p1.x + p2.x) / 2f, (p1.y + p2.y) / 2f)
        val isEdgeActive = activeEdge == i
        val midR = if (isEdgeActive) 7f else 5.5f
        drawCircle(Color.White, radius = midR + 2f, center = mid)
        drawCircle(if (isEdgeActive) Color(0xFF64B5F6) else Color(0xFF2D6CDF), radius = midR, center = mid)
    }

    pixelCorners.forEachIndexed { i, p ->
        val isActive = activeCorner == i
        val curRadius = if (isActive) handleRadius * 1.25f else handleRadius
        drawCircle(Color.White, radius = curRadius, center = p)
        drawCircle(
            color = if (isActive) Color(0xFF1E88E5) else Color(0xFF2D6CDF),
            radius = (curRadius - 3.5f).coerceAtLeast(2f),
            center = p
        )
        drawCircle(Color.White, radius = 3.5f, center = p)
    }
}

private fun DrawScope.drawPerspectiveGrid(pixelCorners: List<Offset>) {
    if (pixelCorners.size != 4) return
    val tl = pixelCorners[0]
    val tr = pixelCorners[1]
    val br = pixelCorners[2]
    val bl = pixelCorners[3]
    val gridColor = Color.White.copy(alpha = 0.28f)
    val stroke = Stroke(width = 1.5f)

    for (i in 1..2) {
        val fraction = i / 3f
        val topP = lerpOffset(tl, tr, fraction)
        val botP = lerpOffset(bl, br, fraction)
        drawLine(gridColor, topP, botP, strokeWidth = stroke.width)

        val leftP = lerpOffset(tl, bl, fraction)
        val rightP = lerpOffset(tr, br, fraction)
        drawLine(gridColor, leftP, rightP, strokeWidth = stroke.width)
    }
}

private fun lerpOffset(start: Offset, end: Offset, fraction: Float): Offset =
    Offset(
        start.x + (end.x - start.x) * fraction,
        start.y + (end.y - start.y) * fraction
    )

internal fun DrawScope.drawFreeformOverlay(
    points: List<PointF>,
    rect: DisplayRect
) {
    if (points.size < 2) return
    val pixelPts = points.map { Offset(rect.left + it.x * rect.width, rect.top + it.y * rect.height) }
    val path = Path().apply {
        moveTo(pixelPts.first().x, pixelPts.first().y)
        for (i in 1 until pixelPts.size) {
            lineTo(pixelPts[i].x, pixelPts[i].y)
        }
        close()
    }

    if (points.size >= 3) {
        runCatching {
            clipPath(path, clipOp = ClipOp.Difference) {
                drawRect(
                    Color(0x66000000),
                    topLeft = Offset(rect.left, rect.top),
                    size = Size(rect.width, rect.height)
                )
            }
        }
        drawPath(path, color = Color(0x3300E5FF))
    }

    drawPath(path, color = Color(0xFF00E5FF), style = Stroke(width = 3.5f))

    val startPt = pixelPts.first()
    drawCircle(Color.White, radius = 7f, center = startPt)
    drawCircle(Color(0xFF00E676), radius = 5f, center = startPt)
}
