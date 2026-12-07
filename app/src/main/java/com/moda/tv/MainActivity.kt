package com.moda.tv

import android.os.Bundle
import android.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.moda.tv.legacy.state.LegacyStateBus
import com.moda.tv.legacy.ui.LegacyRouter
import com.moda.tv.ui.Dest
import com.moda.tv.ui.TvViewModel
import kotlinx.coroutines.launch

/**
 * 4.4 分支入口（View/XML，非 Compose）。
 *
 * 只做三件事：建复用的 TvViewModel、挂 LegacyRouter、把「状态变化 → 整屏 render」接起来。
 * 具体每一屏在 legacy/ui/ 下，路由分发在 LegacyRouter。
 */
class MainActivity : AppCompatActivity() {

    private lateinit var vm: TvViewModel
    private lateinit var router: LegacyRouter
    private val renderListener: () -> Unit = { router.render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hideSystemBars()
        vm = TvViewModel(applicationContext)
        // 仅 debug：adb 带 --ez demo true 启动时注入演示数据，便于无后端时在模拟器走查 UI
        if (BuildConfig.DEBUG && intent?.getBooleanExtra("demo", false) == true) {
            vm.debugSeedDemo(intent?.getStringExtra("url"))
            // 可选：--es route settings|history|completed|favorites|search|detail|player 直接落到某屏走查
            when (intent?.getStringExtra("route")) {
                "settings" -> vm.push(Dest.Settings)
                "history" -> vm.push(Dest.History)
                "completed" -> vm.push(Dest.Completed)
                "favorites" -> vm.push(Dest.Favorites)
                "search" -> vm.push(Dest.Search)
                "detail" -> vm.push(Dest.Detail("demo1", "演示剧集 1"))
                "player" -> vm.push(Dest.Player("demo1", "dvid1", "演示剧集 1", 1))
            }
        }
        router = LegacyRouter(this, vm) { finish() }
        setContentView(router)

        // 授权态是 StateFlow，用 lifecycle 收集；其余标量状态靠 LegacyStateBus 通知
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                vm.authSession.collect { router.render() }
            }
        }
        router.render()
    }

    override fun onResume() {
        super.onResume()
        LegacyStateBus.addListener(renderListener)
        router.render()
    }

    override fun onPause() {
        LegacyStateBus.removeListener(renderListener)
        super.onPause()
    }

    /**
     * 返回键分层退出：播放页先 flush 进度 → 再出栈（Router 靠 stack 变化重绘）→ 栈底交给系统（退出）。
     * 与 master AppRoot 的 BackHandler 同一条链，只是这里没有「非首页也弹确认」，后续 P6 再补。
     */
    @Deprecated("AppCompat 兼容入口，View 版暂用；后续可换 OnBackPressedDispatcher")
    override fun onBackPressed() {
        if (vm.authReady && vm.authSession.value != null) {
            if (vm.stack.size > 1) {
                if (vm.current is Dest.Player) vm.flushHistory()
                vm.pop()
                router.render()
            } else {
                // 首页返回：先确认再退出（电视上误触返回直接闪退很恼人）
                AlertDialog.Builder(this)
                    .setTitle(R.string.dialog_exit_title)
                    .setMessage(R.string.dialog_exit_message)
                    .setNegativeButton(R.string.common_cancel, null)
                    .setPositiveButton(R.string.dialog_exit_confirm) { _, _ -> finish() }
                    .show()
            }
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    /** 沉浸全屏（对齐 master TV：无状态栏/导航栏）；API19 起 systemUiVisibility 即可。 */
    @Suppress("DEPRECATION")
    private fun hideSystemBars() {
        window.decorView.systemUiVisibility = (
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
                or android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            )
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }
}
