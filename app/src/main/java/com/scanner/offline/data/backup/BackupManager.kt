package com.scanner.offline.data.backup

import android.content.Context
import com.scanner.offline.data.storage.StorageManager
import com.scanner.offline.domain.model.Document
import com.scanner.offline.domain.model.Language
import com.scanner.offline.domain.model.Page
import com.scanner.offline.domain.repository.DocumentRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 本地备份 / 恢复。
 *
 * 备份是一个 zip：
 *  - `manifest.json`：文档与页面元数据（名称、时间、收藏、OCR 文本）
 *  - `images/...`：原图 / 处理图 / 缩略图
 *
 * 恢复时重建文档与页面，图片复制到应用私有目录，不依赖任何云服务。
 */
@Singleton
class BackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: DocumentRepository,
    private val storage: StorageManager
) {

    suspend fun backupTo(
        output: OutputStream,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): BackupSummary = withContext(Dispatchers.IO) {
        val docs = repo.getAllForBackup()
        val totalPages = docs.sumOf { it.pages.size }
        var done = 0
        val manifest = JSONObject().apply {
            put("app", "OffScan")
            put("version", 1)
            put("createdAt", System.currentTimeMillis())
            put("documents", JSONArray())
        }
        val documentsJson = manifest.getJSONArray("documents")

        ZipOutputStream(output.buffered()).use { zos ->
            // 图片本身已是 JPEG 压缩，使用 NO_COMPRESSION 可提速 5~10 倍且体积几乎不变
            zos.setLevel(Deflater.NO_COMPRESSION)
            docs.forEachIndexed { docIndex, doc ->
                val pagesJson = JSONArray()
                doc.pages.forEach { page ->
                    val prefix = "images/d${docIndex}_p${page.index}"
                    val originalEntry = "$prefix" + "_orig.jpg"
                    val processedEntry = "$prefix" + "_proc.jpg"
                    val thumbEntry = "$prefix" + "_thumb.jpg"
                    val originalOk = addFile(zos, originalEntry, page.originalPath)
                    val processedOk = addFile(zos, processedEntry, page.processedPath)
                    val thumbOk = addFile(zos, thumbEntry, page.thumbnailPath)
                    if (!processedOk && !originalOk) return@forEach
                    pagesJson.put(
                        JSONObject().apply {
                            put("index", page.index)
                            put("original", if (originalOk) originalEntry else processedEntry)
                            put("processed", if (processedOk) processedEntry else originalEntry)
                            put("thumbnail", if (thumbOk) thumbEntry else if (processedOk) processedEntry else originalEntry)
                            put("ocrText", page.ocrText ?: "")
                            put("ocrLanguage", page.ocrLanguage?.code ?: "")
                            put("ocrBlocks", com.scanner.offline.engine.ocr.OcrBlockCodec.encode(page.ocrBlocks))
                        }
                    )
                    done++
                    onProgress(done, totalPages.coerceAtLeast(1))
                }
                documentsJson.put(
                    JSONObject().apply {
                        put("name", doc.name)
                        put("createdAt", doc.createdAt)
                        put("updatedAt", doc.updatedAt)
                        put("isFavorite", doc.isFavorite)
                        put("pages", pagesJson)
                    }
                )
            }
            // JSON 文本高压缩比，切回默认压缩级别
            zos.setLevel(Deflater.DEFAULT_COMPRESSION)
            val manifestBytes = manifest.toString().toByteArray(Charsets.UTF_8)
            zos.putNextEntry(ZipEntry("manifest.json"))
            zos.write(manifestBytes)
            zos.closeEntry()
        }
        BackupSummary(documentCount = docs.size, pageCount = done)
    }

    suspend fun restoreFrom(
        input: InputStream,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): RestoreSummary = withContext(Dispatchers.IO) {
        val tempDir = File(context.cacheDir, "restore_${System.currentTimeMillis()}").apply { mkdirs() }
        val tempCanonicalPrefix = tempDir.canonicalPath + File.separator
        var manifestText: String? = null
        var totalExtractedBytes = 0L
        try {
            ZipInputStream(input.buffered()).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val name = entry.name
                    if (entry.isDirectory) {
                        zis.closeEntry()
                        continue
                    }
                    if (name == "manifest.json") {
                        manifestText = readBoundedBytes(zis, MAX_MANIFEST_BYTES).toString(Charsets.UTF_8)
                    } else {
                        val target = File(tempDir, name)
                        // 防 zip slip
                        if (!target.canonicalPath.startsWith(tempCanonicalPrefix)) {
                            zis.closeEntry()
                            continue
                        }
                        target.parentFile?.mkdirs()
                        FileOutputStream(target).use { out ->
                            totalExtractedBytes += copyBounded(
                                zis,
                                out,
                                maxEntryBytes = MAX_ENTRY_BYTES,
                                remainingTotalBytes = MAX_TOTAL_RESTORE_BYTES - totalExtractedBytes
                            )
                        }
                    }
                    zis.closeEntry()
                }
            }

            val manifest = manifestText?.let { JSONObject(it) }
                ?: error("备份文件缺少 manifest.json")
            val documents = manifest.optJSONArray("documents") ?: JSONArray()
            val totalPages = (0 until documents.length()).sumOf { i ->
                documents.getJSONObject(i).optJSONArray("pages")?.length() ?: 0
            }
            var done = 0
            var restoredDocs = 0
            var restoredPages = 0

            for (i in 0 until documents.length()) {
                val docJson = documents.getJSONObject(i)
                val name = docJson.optString("name").ifBlank { "恢复的文档" }
                val now = System.currentTimeMillis()
                val docId = repo.createImported(
                    name = name,
                    createdAt = docJson.optLong("createdAt", now),
                    updatedAt = docJson.optLong("updatedAt", now),
                    isFavorite = docJson.optBoolean("isFavorite", false)
                )
                try {
                    val pages = docJson.optJSONArray("pages") ?: JSONArray()
                    val importedPages = ArrayList<Page>(pages.length())
                    var pageIdx = 0
                    for (j in 0 until pages.length()) {
                        val pageJson = pages.getJSONObject(j)
                        val srcProcessed = safeResolve(tempDir, tempCanonicalPrefix, pageJson.optString("processed"))
                        val srcOriginal = safeResolve(tempDir, tempCanonicalPrefix, pageJson.optString("original"))
                            ?: srcProcessed
                        if (srcProcessed == null || srcOriginal == null) {
                            done++
                            onProgress(done, totalPages.coerceAtLeast(1))
                            continue
                        }
                        val destOriginal = storage.newOriginalFile(docId, pageIdx)
                        val destProcessed = storage.newProcessedFile(docId, pageIdx)
                        val destThumb = storage.newThumbnailFile(docId, pageIdx)
                        srcOriginal.copyTo(destOriginal, overwrite = true)
                        srcProcessed.copyTo(destProcessed, overwrite = true)
                        val srcThumb = safeResolve(tempDir, tempCanonicalPrefix, pageJson.optString("thumbnail"))
                        if (srcThumb != null) {
                            srcThumb.copyTo(destThumb, overwrite = true)
                        } else {
                            srcProcessed.copyTo(destThumb, overwrite = true)
                        }
                        val lang = pageJson.optString("ocrLanguage")
                            .takeIf { it.isNotBlank() }
                            ?.let { code -> Language.entries.firstOrNull { it.code == code } }
                        val blocks = com.scanner.offline.engine.ocr.OcrBlockCodec.decode(
                            pageJson.optString("ocrBlocks").takeIf { it.isNotBlank() }
                        )
                        importedPages += Page(
                            docId = docId,
                            index = pageIdx,
                            originalPath = destOriginal.absolutePath,
                            processedPath = destProcessed.absolutePath,
                            thumbnailPath = destThumb.absolutePath,
                            ocrText = pageJson.optString("ocrText").takeIf { it.isNotBlank() },
                            ocrLanguage = lang,
                            ocrBlocks = blocks
                        )
                        pageIdx++
                        done++
                        onProgress(done, totalPages.coerceAtLeast(1))
                    }
                    // 批量原子入库且不覆盖原始 updatedAt 时间戳
                    repo.insertImportedPages(importedPages)
                    restoredDocs++
                    restoredPages += importedPages.size
                } catch (t: Throwable) {
                    // 单篇文档恢复失败时回滚已建记录和已复制图片，不留脏数据
                    runCatching { repo.deleteForever(docId) }
                    runCatching { storage.documentDir(docId).deleteRecursively() }
                    throw t
                }
            }
            RestoreSummary(documentCount = restoredDocs, pageCount = restoredPages)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    /** 校验 manifest.json 中的相对路径必须位于解压临时目录内，防止路径穿越读取私有文件。 */
    private fun safeResolve(tempDir: File, canonicalPrefix: String, relativePath: String): File? {
        if (relativePath.isBlank()) return null
        val file = File(tempDir, relativePath)
        val canonical = runCatching { file.canonicalPath }.getOrNull() ?: return null
        if (!canonical.startsWith(canonicalPrefix)) return null
        return file.takeIf { it.exists() && it.isFile }
    }

    private fun readBoundedBytes(input: InputStream, maxBytes: Long): ByteArray {
        val out = ByteArrayOutputStream()
        copyBounded(input, out, maxEntryBytes = maxBytes, remainingTotalBytes = maxBytes)
        return out.toByteArray()
    }

    private fun copyBounded(
        input: InputStream,
        output: OutputStream,
        maxEntryBytes: Long,
        remainingTotalBytes: Long
    ): Long {
        val limit = minOf(maxEntryBytes, remainingTotalBytes)
        if (limit <= 0L) error("备份文件内容超出安全体积限制")
        val buffer = ByteArray(8192)
        var written = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            written += n
            if (written > limit) error("备份文件内容超出安全体积限制")
            output.write(buffer, 0, n)
        }
        return written
    }

    private fun addFile(zos: ZipOutputStream, entryName: String, path: String): Boolean {
        val file = File(path)
        if (!file.exists() || !file.canRead()) return false
        zos.putNextEntry(ZipEntry(entryName))
        file.inputStream().use { it.copyTo(zos) }
        zos.closeEntry()
        return true
    }

    private companion object {
        const val MAX_MANIFEST_BYTES = 16L * 1024 * 1024 // 16 MB
        const val MAX_ENTRY_BYTES = 100L * 1024 * 1024   // 单图上限 100 MB
        const val MAX_TOTAL_RESTORE_BYTES = 2L * 1024 * 1024 * 1024 // 总解压上限 2 GB
    }
}

data class BackupSummary(val documentCount: Int, val pageCount: Int)
data class RestoreSummary(val documentCount: Int, val pageCount: Int)
