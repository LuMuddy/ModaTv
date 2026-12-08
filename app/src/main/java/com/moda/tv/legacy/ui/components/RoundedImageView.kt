package com.moda.tv.legacy.ui.components

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import androidx.appcompat.widget.AppCompatImageView

/**
 * 按 View 自身尺寸在绘制时裁圆角的 ImageView（API19 可用，用 canvas.clipPath）。
 *
 * 为什么不用位图预裁圆角：位图裁完再被 ImageView 缩放，圆角半径会跟着缩放比例变，
 * 于是「聚焦外框的 12dp 圆角」和「图片实际圆角」对不上，框就会吐出来。这里在 View 坐标系
 * 按 dp 裁，radius 与边框 drawable 完全一致。
 *
 * [aspectRatio] > 0 时，高度按宽度×比例测量（海报卡 4:3 用）。
 */
class RoundedImageView(context: Context) : AppCompatImageView(context) {

    var cornerDp: Float = 12f
    var aspectRatio: Float = 0f

    private val path = Path()
    private val rect = RectF()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (aspectRatio > 0f) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            setMeasuredDimension(w, (w * aspectRatio).toInt())
        } else {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) { super.onDraw(canvas); return }
        val r = cornerDp * resources.displayMetrics.density
        rect.set(0f, 0f, w, h)
        path.reset()
        path.addRoundRect(rect, r, r, Path.Direction.CW)
        val save = canvas.save()
        canvas.clipPath(path)
        super.onDraw(canvas)
        canvas.restoreToCount(save)
    }
}
