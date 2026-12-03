package com.scanner.offline.engine.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BitmapStitcherTest {

    @Test
    fun `常规尺寸不应被缩放`() {
        val scale = BitmapStitcher.scaleFor(2000, 3000) // 6MP < 24MP
        assertEquals(1f, scale, 1e-5f)
    }

    @Test
    fun `超高多页拼接应受总像素上限约束防止 OOM`() {
        // 模拟 10 张 2400x3200 竖向拼接（2400 x 32000 = 76.8MP ≈ 307MB）
        val scale = BitmapStitcher.scaleFor(2400, 32_000)
        val outW = (2400 * scale).toLong()
        val outH = (32_000 * scale).toLong()
        assertTrue("缩放后应低于原尺寸", scale < 1f)
        assertTrue("缩放后总像素应 <= 24MP，实际 ${outW * outH}", outW * outH <= 24_000_000L)
    }

    @Test
    fun `极端长边应受 MAX_LONG_EDGE 约束`() {
        val scale = BitmapStitcher.scaleFor(400, 64_000)
        assertTrue("长边应压到 <= 32000", 64_000 * scale <= 32_000f + 1f)
    }
}
