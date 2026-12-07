package com.moda.tv.legacy.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import com.moda.tv.model.Danmaku

/**
 * 弹幕层（View 版，对应 master 的 DanmakuOverlay）。
 *
 * 数据来自复用的 TvViewModel.danmakuWindow（按播放位置自动加载的窗口）。
 * 用「基准位置 + 墙钟插值」得到平滑时钟：engine 位置每 500ms 才更新一次，直接用它画会一顿一顿，
 * 所以记 basePos/baseWall，播放中用 SystemClock 补差。
 *
 * 规则（与 master 一致）：滚动弹幕 8s 在屏；mode 1/2 为顶部/底部固定弹幕，4.2s 后淡出。
 */
class DanmakuView(context: Context) : View(context) {

    private var data: List<Danmaku> = emptyList()
    private var danmakuEnabled: Boolean = true
    private var textSizeSp: Float = 22f

    private var basePos = 0L
    private var baseWall = 0L
    private var playing = false

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
    private val density = resources.displayMetrics.density

    private val scrollDur = 8000f
    private val fixedDur = 4200f
    private val fadeMs = 500f

    fun updateData(list: List<Danmaku>, en: Boolean, sizeSp: Float) {
        data = list; danmakuEnabled = en; textSizeSp = sizeSp; invalidate()
    }

    fun updateClock(positionMs: Long, isPlaying: Boolean) {
        basePos = positionMs; baseWall = SystemClock.elapsedRealtime(); playing = isPlaying
        invalidate()
    }

    private fun clock(): Long = basePos + if (playing) SystemClock.elapsedRealtime() - baseWall else 0L

    private fun fixedAlpha(elapsed: Long): Float = when {
        elapsed < 0 -> 0f
        elapsed > fixedDur - fadeMs -> ((fixedDur - elapsed).toFloat() / fadeMs).coerceIn(0f, 1f)
        else -> 1f
    }

    override fun onDraw(canvas: Canvas) {
        if (!danmakuEnabled || data.isEmpty()) return
        val now = clock()
        val w = width.toFloat()
        val h = height.toFloat()
        paint.textSize = textSizeSp * density
        val laneHeight = paint.textSize + 14f * density
        val maxLanes = ((h * 0.7f) / laneHeight).toInt().coerceAtLeast(1)

        for ((i, dm) in data.withIndex()) {
            val elapsed = now - dm.timeMs
            val lane = i % maxLanes
            val y = laneHeight * (lane + 1)
            val rgb = dm.color and 0xFFFFFF
            if (dm.mode == 1 || dm.mode == 2) {
                if (elapsed >= 0L && elapsed <= fixedDur.toLong()) {
                    val a = (fixedAlpha(elapsed) * 255).toInt().coerceIn(0, 255)
                    paint.color = (a shl 24) or rgb or 0xFF000000.toInt()
                    val tw = paint.measureText(dm.text)
                    val yy = if (dm.mode == 1) y else h - laneHeight * (lane + 1)
                    canvas.drawText(dm.text, (w - tw) / 2f, yy, paint)
                }
            } else {
                if (elapsed >= 0L && elapsed <= scrollDur.toLong()) {
                    paint.color = rgb or 0xFF000000.toInt()
                    val tw = paint.measureText(dm.text)
                    val x = w - elapsed.toFloat() / scrollDur * (w + tw)
                    canvas.drawText(dm.text, x, y, paint)
                }
            }
        }
        if (playing) postInvalidateOnAnimation()
    }
}
