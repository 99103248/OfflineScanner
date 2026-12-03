package com.scanner.offline.engine.export

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.scanner.offline.domain.model.ExportFormat
import com.scanner.offline.domain.model.InputDocumentType
import com.scanner.offline.domain.model.PdfImageLayout
import com.scanner.offline.util.BitmapUtils
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * 将 PDF / Word(.docx) / TXT / 图片 转为位图列表，供导出为 JPG/PNG。
 *
 * 全部在本地完成，不依赖网络。
 */
class FileToImageConverter {

    /**
     * 流式转换：PDF 多页拆分模式下逐页渲染、写出并立即回收，峰值内存仅占单页，
     * 避免大页数 PDF 转多图时一次性解码全部 Bitmap 造成 OOM。
     */
    fun convertStreaming(
        file: File,
        type: InputDocumentType,
        pdfLayout: PdfImageLayout = PdfImageLayout.SEPARATE_PAGES,
        onPage: (index: Int, total: Int, bitmap: Bitmap) -> Unit
    ) {
        if (type == InputDocumentType.PDF && pdfLayout == PdfImageLayout.SEPARATE_PAGES) {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val total = renderer.pageCount
                    if (total == 0) error("PDF 无页面")
                    for (index in 0 until total) {
                        renderer.openPage(index).use { page ->
                            val bmp = renderSinglePdfPage(page)
                            try {
                                onPage(index, total, bmp)
                            } finally {
                                if (!bmp.isRecycled) bmp.recycle()
                            }
                        }
                    }
                }
            }
            return
        }
        val bitmaps = convertToBitmaps(file, type, pdfLayout)
        try {
            bitmaps.forEachIndexed { idx, bmp ->
                onPage(idx, bitmaps.size, bmp)
            }
        } finally {
            bitmaps.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    fun convertToBitmaps(
        file: File,
        type: InputDocumentType,
        pdfLayout: PdfImageLayout = PdfImageLayout.SEPARATE_PAGES
    ): List<Bitmap> =
        when (type) {
            InputDocumentType.PDF -> pdfToBitmaps(file, pdfLayout)
            InputDocumentType.WORD -> TextPageRenderer.renderPages(OoxmlReader.readDocxTexts(file))
            InputDocumentType.TXT -> TextPageRenderer.renderPages(listOf(readTxt(file)))
            InputDocumentType.IMAGE -> {
                val bmp = BitmapUtils.decode(file, maxSize = MAX_EDGE)
                    ?: BitmapFactory.decodeFile(file.absolutePath)
                    ?: error("无法解码图片: ${file.absolutePath}")
                listOf(downscaleIfNeeded(bmp))
            }
        }

    fun writeBitmap(bitmap: Bitmap, format: ExportFormat, output: java.io.OutputStream, quality: Int = 92) {
        val compressFormat = when (format) {
            ExportFormat.JPG -> Bitmap.CompressFormat.JPEG
            ExportFormat.PNG -> Bitmap.CompressFormat.PNG
            ExportFormat.WEBP -> webpCompressFormat()
            else -> error("文档转图片仅支持 JPG / PNG / WebP")
        }
        bitmap.compress(compressFormat, quality, output)
    }

    private fun pdfToBitmaps(file: File, layout: PdfImageLayout): List<Bitmap> {
        val pages = renderPdfPages(file)
        return when (layout) {
            PdfImageLayout.SEPARATE_PAGES -> pages
            PdfImageLayout.LONG_IMAGE -> {
                val stitched = BitmapStitcher.stitchVertical(pages)
                pages.forEach { if (it !== stitched) it.recycle() }
                listOf(stitched)
            }
        }
    }

    private fun renderPdfPages(file: File): List<Bitmap> {
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return try {
            PdfRenderer(pfd).use { renderer ->
                if (renderer.pageCount == 0) error("PDF 无页面")
                (0 until renderer.pageCount).map { index ->
                    renderer.openPage(index).use { page -> renderSinglePdfPage(page) }
                }
            }
        } finally {
            pfd.close()
        }
    }

    private fun renderSinglePdfPage(page: PdfRenderer.Page): Bitmap {
        val scale = min(1f, MAX_EDGE.toFloat() / max(page.width, page.height))
        val w = max(1, (page.width * scale).toInt())
        val h = max(1, (page.height * scale).toInt())
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.WHITE)
        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        return bmp
    }

    private fun readTxt(file: File): String {
        val bytes = file.readBytes()
        val text = TextCharsetDetector.decode(bytes)
        return text.replace('\u000C', '\n')
    }

    private fun downscaleIfNeeded(bmp: Bitmap): Bitmap {
        val edge = max(bmp.width, bmp.height)
        if (edge <= MAX_EDGE) return bmp
        val scale = MAX_EDGE.toFloat() / edge
        val w = max(1, (bmp.width * scale).toInt())
        val h = max(1, (bmp.height * scale).toInt())
        val scaled = Bitmap.createScaledBitmap(bmp, w, h, true)
        if (scaled !== bmp) bmp.recycle()
        return scaled
    }

    @Suppress("DEPRECATION")
    private fun webpCompressFormat(): Bitmap.CompressFormat =
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            Bitmap.CompressFormat.WEBP
        }

    companion object {
        private const val MAX_EDGE = 2400

        fun detectType(file: File, mimeType: String?): InputDocumentType {
            mimeType?.lowercase()?.let { mime ->
                when {
                    mime.contains("pdf") -> return InputDocumentType.PDF
                    mime.contains("word") || mime.contains("docx") -> return InputDocumentType.WORD
                    mime.startsWith("text/") -> return InputDocumentType.TXT
                    mime.startsWith("image/") -> return InputDocumentType.IMAGE
                }
            }
            return when (file.extension.lowercase()) {
                "pdf" -> InputDocumentType.PDF
                "docx" -> InputDocumentType.WORD
                "doc" -> error("暂不支持旧版 .doc，请使用 .docx")
                "txt", "text", "md", "log" -> InputDocumentType.TXT
                "jpg", "jpeg", "png", "webp", "gif", "bmp" -> InputDocumentType.IMAGE
                else -> error("不支持的文件类型：.${file.extension}")
            }
        }
    }
}
