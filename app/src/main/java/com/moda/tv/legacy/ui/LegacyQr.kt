package com.moda.tv.legacy.ui

import android.graphics.Bitmap
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder

/**
 * 文本 → 二维码位图（View 版，纯函数）。
 *
 * 逻辑照搬 master 的 ui/components/QrCode.kt：绕开 QRCodeWriter（它固定带 4 模块静区压不下来），
 * 直接拿 Encoder 的纯模块矩阵自己铺，静区只留 2 模块。为什么这些参数这么定见那边的长注释，别改。
 */
private const val QUIET_MODULES = 2

fun qrBitmap(text: String, sizePx: Int): Bitmap {
    val hints = mapOf(EncodeHintType.CHARACTER_SET to "UTF-8")
    val matrix = Encoder.encode(text, ErrorCorrectionLevel.M, hints).matrix
    val n = matrix.width
    // 每格必须是整数像素：向下取整，宁可整张码小几像素也不要半像素模块（半像素变灰边读不出）
    val module = (sizePx / (n + 2 * QUIET_MODULES)).coerceAtLeast(1)
    val side = (n + 2 * QUIET_MODULES) * module
    val pixels = IntArray(side * side)
    for (y in 0 until side) {
        val my = y / module - QUIET_MODULES
        for (x in 0 until side) {
            val mx = x / module - QUIET_MODULES
            val dark = mx in 0 until n && my in 0 until n && matrix.get(mx, my).toInt() == 1
            pixels[y * side + x] = if (dark) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
    }
    return Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888)
}
