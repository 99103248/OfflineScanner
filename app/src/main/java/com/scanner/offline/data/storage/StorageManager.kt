package com.scanner.offline.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 统一管理应用文件的存储位置：
 *
 * - documents/<docId>/<page>_orig.jpg     原图
 * - documents/<docId>/<page>_proc.jpg     处理后
 * - documents/<docId>/<page>_thumb.jpg    缩略图
 * - exports/                              默认导出目录（应用私有外部目录）
 *
 * 用户可通过 SAF 自定义导出目录，由 [ExportPreferences] 持久化，
 * 这里通过 [createExportSink] / [writeExportTo] 屏蔽两种导出目标的差异。
 */
@Singleton
class StorageManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val exportPrefs: ExportPreferences
) {
    private val documentsRoot: File =
        File(context.filesDir, "documents").apply { mkdirs() }

    /** 用户可访问到的默认导出目录：/Android/data/<package>/files/exports */
    val exportRoot: File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "exports").apply { mkdirs() }

    /** 临时目录，用于摄像头/裁剪等中间结果 */
    val cacheRoot: File =
        File(context.cacheDir, "tmp").apply { mkdirs() }

    private fun uniqueToken(): String =
        java.util.UUID.randomUUID().toString().replace("-", "").take(8)

    fun documentDir(docId: Long): File =
        File(documentsRoot, docId.toString()).apply { mkdirs() }

    fun newOriginalFile(docId: Long, pageIndex: Int): File =
        File(documentDir(docId), "${pageIndex}_${uniqueToken()}_orig.jpg")

    fun newProcessedFile(docId: Long, pageIndex: Int): File =
        File(documentDir(docId), "${pageIndex}_${uniqueToken()}_proc.jpg")

    fun newThumbnailFile(docId: Long, pageIndex: Int): File =
        File(documentDir(docId), "${pageIndex}_${uniqueToken()}_thumb.jpg")

    fun newCacheImage(prefix: String = "img"): File {
        val ts = CACHE_TS_FMT.format(LocalDateTime.now())
        return File(cacheRoot, "${prefix}_${ts}_${uniqueToken()}.jpg")
    }

    /** 若文件位于应用临时缓存目录内，安全删除它，避免缓存无限制膨胀。 */
    fun deleteCacheFileIfTemp(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            val file = File(path)
            if (!file.exists()) return
            val canonical = file.canonicalPath
            val cachePrefix = context.cacheDir.canonicalPath + File.separator
            if (canonical.startsWith(cachePrefix)) {
                file.delete()
            }
        }
    }

    /** 清理临时缓存目录中超过 [maxAgeMs] 的过期文件，返回清理数量。 */
    fun cleanExpiredCache(maxAgeMs: Long = 24L * 60 * 60 * 1000): Int {
        val cutoff = System.currentTimeMillis() - maxAgeMs
        var count = 0
        runCatching {
            cacheRoot.listFiles()?.forEach { f ->
                if (f.isFile && f.lastModified() < cutoff && f.delete()) {
                    count++
                }
            }
        }
        return count
    }

    /** 一键清理所有临时缓存文件（含 tmp、Coil 图片磁盘缓存及残留 restore_* 目录），返回清理的文件数量。 */
    fun clearAllCache(): Int {
        var count = 0
        val dirsToClear = mutableListOf(cacheRoot, File(context.cacheDir, "image_cache"))
        context.cacheDir.listFiles()?.forEach { f ->
            if (f.isDirectory && f.name.startsWith("restore_")) {
                dirsToClear += f
            }
        }
        dirsToClear.forEach { dir ->
            if (!dir.exists()) return@forEach
            val keepRoot = dir == cacheRoot
            runCatching {
                dir.walkBottomUp().forEach { f ->
                    if (keepRoot && f == dir) return@forEach
                    val wasFile = f.isFile
                    if (f.delete() && wasFile) {
                        count++
                    }
                }
            }
        }
        return count
    }

    fun calculateDocumentsBytes(): Long = directorySize(documentsRoot)

    fun calculateCacheBytes(): Long {
        var total = directorySize(cacheRoot) + directorySize(File(context.cacheDir, "image_cache"))
        context.cacheDir.listFiles()?.forEach { f ->
            if (f.isDirectory && f.name.startsWith("restore_")) {
                total += directorySize(f)
            }
        }
        return total
    }

    private fun directorySize(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        runCatching {
            dir.walkTopDown().forEach { f ->
                if (f.isFile) total += f.length()
            }
        }
        return total
    }

    /** 默认导出目录下创建文件（旧路径，给不支持 SAF 的代码兜底） */
    fun newExportFile(name: String, extension: String): File =
        File(exportRoot, "${sanitize(name)}.$extension")

    /** 把 Bitmap 写到目标 File（JPEG），quality 默认 92 */
    fun saveBitmap(bitmap: Bitmap, target: File, quality: Int = 92): File {
        FileOutputStream(target).use { os ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, os)
        }
        return target
    }

    // ---------------- 导出目录抽象 ----------------

    /**
     * 为本次导出创建一个"输出目标"。
     *
     * 优先使用用户在设置中选择的 SAF 目录；若未配置或目录已失效，回退到默认目录。
     *
     * @param name      期望的文件名（不含后缀，会自动 sanitize 掉路径分隔符等）
     * @param extension 文件后缀（"pdf" / "docx" / ...）
     * @param mimeType  MIME 类型（仅 SAF 模式下使用，决定 ContentResolver 给的实际后缀）
     */
    fun createExportSink(name: String, extension: String, mimeType: String): ExportSink {
        val safeName = sanitize(name)
        val customUri = exportPrefs.getCustomExportDirUri()
        if (customUri != null) {
            val tree = runCatching { DocumentFile.fromTreeUri(context, customUri) }.getOrNull()
            if (tree != null && tree.canWrite()) {
                // 一次性列举目录已有文件名到内存 HashSet，避免循环调用 tree.findFile() 触发 O(N*K) 次 SAF IPC
                val existingNames = runCatching {
                    tree.listFiles().mapNotNull { it.name?.lowercase(Locale.ROOT) }.toHashSet()
                }.getOrElse { emptySet() }
                var candidate = safeName
                var index = 2
                val extLower = extension.lowercase(Locale.ROOT)
                while ("${candidate.lowercase(Locale.ROOT)}.$extLower" in existingNames) {
                    candidate = "${safeName}_$index"
                    index++
                }
                // displayName 不带 ext，createFile 会自动加后缀
                val target = tree.createFile(mimeType, candidate)
                if (target != null) {
                    return ExportSink.Saf(
                        context = context,
                        documentFile = target,
                        displayName = "${candidate}.$extension",
                        humanLocation = describeSafLocation(tree, target)
                    )
                }
            }
        }
        // fallback：默认目录（同样避免覆盖）
        val file = uniqueLocalFile(safeName, extension)
        return ExportSink.LocalFile(
            context = context,
            file = file,
            humanLocation = file.absolutePath
        )
    }

    private fun uniqueLocalFile(baseName: String, extension: String): File {
        var candidate = File(exportRoot, "$baseName.$extension")
        var index = 2
        while (candidate.exists()) {
            candidate = File(exportRoot, "${baseName}_$index.$extension")
            index++
        }
        return candidate
    }

    private fun describeSafLocation(tree: DocumentFile, target: DocumentFile): String {
        val dirName = tree.name ?: "(自定义目录)"
        val fileName = target.name ?: "(未命名)"
        return "$dirName/$fileName"
    }

    private fun sanitize(name: String): String =
        name.ifBlank { "export" }.replace(Regex("[\\\\/:*?\"<>|]"), "_")

    private companion object {
        val CACHE_TS_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS", Locale.US)
    }
}

