package com.moda.tv.legacy.ui

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.moda.tv.ui.Dest
import com.moda.tv.ui.TvViewModel

/** 4.4 分支统一配色，严格对齐 master 的 ModaColors。 */
object LegacyColors {
    val bg = 0xFF0B0B0F.toInt()
    val surface = 0xFF15161C.toInt()
    val surfaceHigh = 0xFF1F2129.toInt()
    /** 兼容旧引用名：等价 surfaceHigh */
    val surfaceFocused = 0xFF1F2129.toInt()
    val accent = 0xFF2A5FD6.toInt()
    val accentSoft = 0xFF3568DE.toInt()
    val text = 0xFFF2F3F7.toInt()
    val textDim = 0xFF9AA0AE.toInt()
    val focus = 0xFFFFFFFF.toInt()
    val danger = 0xFFFF6B6B.toInt()
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

/** 让「在某个 View 的 apply 里直接写 dp(...)」可用（apply 的 receiver 是 View，不是 Context）。 */
fun View.dp(v: Int): Int = context.dp(v)

/** 一个可刷新的屏幕。root 就是它自己（垂直 LinearLayout），Router 直接 addView。 */
abstract class LegacyScreen(context: Context, val vm: TvViewModel) : LinearLayout(context) {
    init {
        orientation = VERTICAL
    }

    abstract fun refresh()
}

/**
 * 路由：按授权态 + TvViewModel 的 Dest 栈决定当前显示哪一屏。
 *
 * 只在「路由 key 变了」时重建屏幕；同一屏内的数据刷新走 screen.refresh()，
 * 这样遥控器焦点不会因为后台一次状态写入就被清掉（View 体系没有 Compose 的重组保留焦点）。
 *
 * 返回键由 MainActivity 统一处理（先 flush 播放进度、再出栈、栈底弹退出确认）。
 */
class LegacyRouter(
    context: Context,
    private val vm: TvViewModel,
    private val onExit: () -> Unit,
) : FrameLayout(context) {

    private var routeKey: String? = null
    private var screen: LegacyScreen? = null

    init {
        setBackgroundColor(LegacyColors.bg)
    }

    fun render() {
        val (key, factory) = route()
        if (key != routeKey || screen == null) {
            removeAllViews()
            val s = factory()
            screen = s
            routeKey = key
            addView(s, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            s.refresh()
        } else {
            screen?.refresh()
        }
    }

    private fun route(): Pair<String, () -> LegacyScreen> {
        // a) 授权态未知：空白（不画门也不画内容，避免已授权机器闪一下）
        if (!vm.authReady) {
            return "boot" to { PlaceholderScreen(context, vm, "") }
        }
        // b) 未授权：授权门（P2 移植中，先占位）
        if (vm.authSession.value == null) {
            return "auth" to { AuthGateScreen(context, vm, onExit) }
        }
        // c) 已授权：按栈顶渲染
        val dest = vm.current
        return when (dest) {
            is Dest.Home -> "home" to { HomeScreen(context, vm) }
            is Dest.Detail -> "detail:${dest.cid}" to { DetailScreen(context, vm, dest) }
            is Dest.Search -> "search" to { SearchScreen(context, vm) }
            is Dest.History -> "history" to { LibraryScreen(context, vm, LibraryKind.History) }
            is Dest.Completed -> "completed" to { LibraryScreen(context, vm, LibraryKind.Completed) }
            is Dest.Favorites -> "favorites" to { LibraryScreen(context, vm, LibraryKind.Favorites) }
            is Dest.Settings -> "settings" to { SettingsScreen(context, vm) }
            is Dest.SettingsGroup -> "settings:${dest.group}" to { SettingsScreen(context, vm, dest.group) }
            is Dest.Player -> "player:${dest.vid}" to { PlayerScreen(context, vm) }
        }
    }
}

/** 占位屏：迁移未完成的页面先用它顶上，保证路由链完整、能编译能跑。 */
class PlaceholderScreen(context: Context, vm: TvViewModel, private val message: String) : LegacyScreen(context, vm) {
    private val label = TextView(context).apply {
        setTextColor(LegacyColors.textDim)
        textSize = 22f
        gravity = Gravity.CENTER
    }

    init {
        setBackgroundColor(LegacyColors.bg)
        addView(label, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    override fun refresh() {
        label.text = message
    }
}
