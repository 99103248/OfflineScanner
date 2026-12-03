package com.scanner.offline.engine.ocr

import android.graphics.Bitmap
import com.scanner.offline.domain.model.Language
import com.scanner.offline.domain.model.OcrResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * OCR 引擎路由器。
 *
 * 路由策略：
 *  - 中文：优先 PaddleOCR（RapidOCR PP-OCRv4，支持中英混排），失败或不可用时降级 MLKit 中文模型
 *  - 英文 / 拉丁文 / 日文 / 韩文：MLKit（离线且速度快）
 *  - AUTO：优先使用中英混排的 PaddleOCR；若识别结果不含 CJK 字符（纯英文/数字文档），
 *    再用 MLKit Latin 复核以获得更佳的英文词间断词与排版；
 *    避免旧版“先跑 Latin 再按长度阈值回退”导致含数字/英文表头的中文发票/合同漏识别中文。
 */
@Singleton
class OcrEngineFactory internal constructor(
    private val mlKit: OcrEngine,
    private val paddle: OcrEngine,
    private val isPaddleEnabled: () -> Boolean
) {

    @Inject
    constructor(
        mlKit: MlKitOcrEngine,
        paddle: PaddleOcrEngine
    ) : this(mlKit, paddle, { paddle.isEnabled })

    fun engineFor(language: Language): OcrEngine = when (language) {
        Language.CHINESE -> if (isPaddleEnabled()) paddle else mlKit
        Language.ENGLISH, Language.LATIN -> mlKit
        Language.JAPANESE, Language.KOREAN -> mlKit
        Language.AUTO -> if (isPaddleEnabled()) paddle else mlKit
    }

    /**
     * 单次识别 + 自动语言切换。
     * 所有路由与模型懒加载均在 [Dispatchers.Default] 上执行，避免阻塞调用方主线程。
     */
    suspend fun recognize(bitmap: Bitmap, language: Language): OcrResult = withContext(Dispatchers.Default) {
        when (language) {
            Language.CHINESE -> recognizeChineseWithFallback(bitmap)
            Language.ENGLISH, Language.LATIN, Language.JAPANESE, Language.KOREAN ->
                mlKit.recognize(bitmap, language)
            Language.AUTO -> recognizeAuto(bitmap)
        }
    }

    private suspend fun recognizeChineseWithFallback(bitmap: Bitmap): OcrResult {
        if (isPaddleEnabled()) {
            val paddleResult = runCatching { paddle.recognize(bitmap, Language.CHINESE) }.getOrNull()
            if (paddleResult != null) return paddleResult
        }
        return mlKit.recognize(bitmap, Language.CHINESE)
    }

    private suspend fun recognizeAuto(bitmap: Bitmap): OcrResult {
        if (isPaddleEnabled()) {
            val mixed = runCatching { paddle.recognize(bitmap, Language.CHINESE) }.getOrNull()
            if (mixed != null && containsCjk(mixed.text)) {
                return mixed
            }
            // 未检测到中文字符（纯英文/拉丁文档或空结果），改用 MLKit Latin 复核以获得更好的英文断词
            val latin = runCatching { mlKit.recognize(bitmap, Language.ENGLISH) }.getOrNull()
            if (mixed == null) {
                return latin ?: mlKit.recognize(bitmap, Language.CHINESE)
            }
            if (latin == null) return mixed
            val mixedLen = mixed.text.count { !it.isWhitespace() }
            val latinLen = latin.text.count { !it.isWhitespace() }
            return if (latinLen > 0 && latinLen >= (mixedLen * 0.8f).toInt()) latin else mixed
        }
        val mlChinese = runCatching { mlKit.recognize(bitmap, Language.CHINESE) }.getOrNull()
        if (mlChinese != null && mlChinese.text.isNotBlank()) return mlChinese
        return mlKit.recognize(bitmap, Language.ENGLISH)
    }

    internal companion object {
        fun containsCjk(text: String): Boolean = text.any { ch ->
            val code = ch.code
            code in 0x4E00..0x9FFF ||
                code in 0x3400..0x4DBF ||
                code in 0xF900..0xFAFF ||
                code in 0x3040..0x30FF ||
                code in 0xAC00..0xD7AF
        }
    }
}
