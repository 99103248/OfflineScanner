package com.scanner.offline.engine.ocr

import android.graphics.Bitmap
import com.scanner.offline.domain.model.Language
import com.scanner.offline.domain.model.OcrResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 直接测试生产类 [OcrEngineFactory] 的路由与降级逻辑（纯 JVM，不依赖真实模型）。
 */
class OcrEngineFactoryTest {

    private class FakeOcr(
        private val name: String,
        private val text: String,
        private val shouldThrow: Boolean = false
    ) : OcrEngine {
        override val displayName: String = name
        override val supportedLanguages: Set<Language> = setOf(Language.AUTO, Language.CHINESE, Language.ENGLISH)
        var callCount = 0
            private set
        var lastLanguage: Language? = null
            private set

        override suspend fun recognize(bitmap: Bitmap, language: Language): OcrResult {
            callCount++
            lastLanguage = language
            if (shouldThrow) throw RuntimeException("mock failure in $name")
            return OcrResult(text = text, language = language)
        }
    }

    private val dummyBitmap: Bitmap = org.mockito.Mockito.mock(Bitmap::class.java)

    @Test
    fun `指定中文且 paddle 启用_应路由到 paddle`() = runBlocking {
        val mlKit = FakeOcr("mlkit", "mlkit")
        val paddle = FakeOcr("paddle", "中文结果")
        val factory = OcrEngineFactory(mlKit = mlKit, paddle = paddle, isPaddleEnabled = { true })

        val r = factory.recognize(dummyBitmap, Language.CHINESE)
        assertEquals("应使用 paddle 引擎结果", "中文结果", r.text)
        assertEquals(1, paddle.callCount)
        assertEquals(0, mlKit.callCount)
    }

    @Test
    fun `指定中文但 paddle 异常_应自动降级到 MLKit 中文`() = runBlocking {
        val mlKit = FakeOcr("mlkit", "兜底中文")
        val paddle = FakeOcr("paddle", "", shouldThrow = true)
        val factory = OcrEngineFactory(mlKit = mlKit, paddle = paddle, isPaddleEnabled = { true })

        val r = factory.recognize(dummyBitmap, Language.CHINESE)
        assertEquals("兜底中文", r.text)
        assertEquals(Language.CHINESE, mlKit.lastLanguage)
    }

    @Test
    fun `指定英文_应路由到 MLKit`() = runBlocking {
        val mlKit = FakeOcr("mlkit", "english result")
        val paddle = FakeOcr("paddle", "wrong")
        val factory = OcrEngineFactory(mlKit = mlKit, paddle = paddle, isPaddleEnabled = { true })

        val r = factory.recognize(dummyBitmap, Language.ENGLISH)
        assertEquals("english result", r.text)
        assertEquals("英文应直接调用一次", 1, mlKit.callCount)
        assertEquals(0, paddle.callCount)
    }

    @Test
    fun `AUTO 模式_中英数字混排发票应一次识别且不丢失中文`() = runBlocking {
        val mlKit = FakeOcr("mlkit", "2026-11-23 RMB 1280.00 No.123456")
        val paddle = FakeOcr("paddle", "2026-11-23 电子发票 金额 RMB 1280.00")
        val factory = OcrEngineFactory(mlKit = mlKit, paddle = paddle, isPaddleEnabled = { true })

        val r = factory.recognize(dummyBitmap, Language.AUTO)
        assertEquals("2026-11-23 电子发票 金额 RMB 1280.00", r.text)
        assertEquals("中英混排走 RapidOCR 一次即可", 1, paddle.callCount)
        assertEquals("含中文时无需再调用 MLKit", 0, mlKit.callCount)
    }

    @Test
    fun `AUTO 模式_纯英文文档应由 MLKit Latin 复核输出`() = runBlocking {
        val mlKit = FakeOcr("mlkit", "Hello World, this is plain English text only.")
        val paddle = FakeOcr("paddle", "HelloWorld,thisisplainEnglishtextonly.")
        val factory = OcrEngineFactory(mlKit = mlKit, paddle = paddle, isPaddleEnabled = { true })

        val r = factory.recognize(dummyBitmap, Language.AUTO)
        assertEquals("Hello World, this is plain English text only.", r.text)
        assertEquals(1, paddle.callCount)
        assertEquals(1, mlKit.callCount)
        assertEquals(Language.ENGLISH, mlKit.lastLanguage)
    }

    @Test
    fun `AUTO 模式_paddle 不可用时应降级到 MLKit`() = runBlocking {
        val mlKit = FakeOcr("mlkit", "MLKit 中文兜底")
        val paddle = FakeOcr("paddle", "should not run")
        val factory = OcrEngineFactory(mlKit = mlKit, paddle = paddle, isPaddleEnabled = { false })

        val r = factory.recognize(dummyBitmap, Language.AUTO)
        assertEquals("MLKit 中文兜底", r.text)
        assertEquals(0, paddle.callCount)
        assertEquals(1, mlKit.callCount)
    }
}
