package com.moda.tv.legacy.ui

import android.content.Context
import android.view.View
import android.widget.LinearLayout
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

/** target 是否在 ancestor 之内（含自身）。 */
internal fun View.isWithin(ancestor: View): Boolean {
    var p: View? = this
    while (p != null) {
        if (p === ancestor) return true
        p = p.parent as? View
    }
    return false
}

/**
 * 焦点受控的 RecyclerView（电视用）。
 *
 * 为什么必须自己管：默认几何焦点搜索会把「最后一列按右键」甩到顶部的 tab、把「首行按上键」
 * 甩到几何最近的**另一个** tab（再叠加首页 tab「扫过即切」就变成了乱切页）。这里把它约束死：
 * - 左/右/下：结果若逃出本网格 → 返回 null（焦点停在原地，不乱跳）；
 * - 上：首行 → 交给 [upFromTopProvider]（通常返回「当前选中的 tab」），其余行交给默认；
 * - 其余方向交回父类。
 */
class TrapRecyclerView(context: Context) : RecyclerView(context) {

    var upFromTopProvider: (() -> View?)? = null

    init {
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        isVerticalFadingEdgeEnabled = false
        isHorizontalFadingEdgeEnabled = false
    }

    override fun focusSearch(focused: View?, direction: Int): View? {
        val res = super.focusSearch(focused, direction)
        val inside = res != null && (res === this || res.isWithin(this))
        return when (direction) {
            FOCUS_LEFT, FOCUS_RIGHT, FOCUS_DOWN -> if (inside) res else null
            FOCUS_UP -> if (inside) res else {
                val span = (layoutManager as? GridLayoutManager)?.spanCount ?: 1
                val pos = if (focused != null) getChildAdapterPosition(focused) else -1
                if (pos in 0 until span) upFromTopProvider?.invoke() else null
            }
            else -> res
        }
    }
}

/**
 * 焦点受控的横向行（tab 栏 / 选集轨道）。
 * - 左/右：结果逃出本行 → null（停在边缘）；
 * - 上/下：逃出本行 → 交给 [upProvider] / [downProvider] 指定的目标。
 */
class TrapRow(context: Context) : LinearLayout(context) {

    init { orientation = HORIZONTAL }

    var upProvider: (() -> View?)? = null
    var downProvider: (() -> View?)? = null

    override fun focusSearch(focused: View?, direction: Int): View? {
        val res = super.focusSearch(focused, direction)
        val inside = res != null && res.isWithin(this)
        return when (direction) {
            FOCUS_LEFT, FOCUS_RIGHT -> if (inside) res else null
            FOCUS_UP -> if (inside) res else upProvider?.invoke()
            FOCUS_DOWN -> if (inside) res else downProvider?.invoke()
            else -> res
        }
    }
}
