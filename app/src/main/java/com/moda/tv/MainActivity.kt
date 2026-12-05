package com.moda.tv

import android.os.Bundle
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.moda.tv.legacy.state.LegacyStateBus
import com.moda.tv.model.VideoItem
import com.moda.tv.ui.TvViewModel
import kotlinx.coroutines.launch

/**
 * 4.4 分支的入口（View/XML，非 Compose）。
 *
 * 这是迁移的**第一块纵向切片**，目的只有一个：把「minSdk 19 + 复用 data/ViewModel」这条地基
 * 打通并保证能编译、能起屏。真正的首页/详情/播放/授权门等界面在后续提交里逐屏移植，
 * 届时本页会被拆成 Router + 各 Screen。
 *
 * 现在它做三件事：
 * 1. 建 TvViewModel（View 体系下直接 new，逻辑与 Compose 版共用同一份）；
 * 2. 订阅 LegacyStateBus，任何状态变化就整屏 render（View 体系没有重组，这样最省心）；
 * 3. 把当前 tab 的首页条目用 RecyclerView 列出来，验证「数据层 → View」这条链路是通的。
 */
class MainActivity : AppCompatActivity() {

    private lateinit var vm: TvViewModel
    private lateinit var status: TextView
    private lateinit var list: RecyclerView
    private val adapter = VideoAdapter()

    private val renderListener: () -> Unit = { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vm = TvViewModel(applicationContext)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF0B0B0F.toInt())
            setPadding(48, 32, 48, 32)
        }
        status = TextView(this).apply {
            setTextColor(0xFFEAEAF0.toInt())
            textSize = 20f
            setPadding(0, 0, 0, 24)
        }
        list = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = this@MainActivity.adapter
            isFocusable = true
        }
        root.addView(status, LinearLayout.LayoutParams(MATCH, WRAP))
        root.addView(list, LinearLayout.LayoutParams(MATCH, 0, 1f))
        setContentView(root)

        // 授权态是 StateFlow，用 lifecycle 收集；其它标量/列表状态靠 LegacyStateBus 通知
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                vm.authSession.collect { render() }
            }
        }
        render()
    }

    override fun onResume() {
        super.onResume()
        LegacyStateBus.addListener(renderListener)
        render()
    }

    override fun onPause() {
        LegacyStateBus.removeListener(renderListener)
        super.onPause()
    }

    private fun render() {
        // 授权态还没从盘上读出来：只显示「读取中」，不画「未授权」（否则已授权机器会闪一下）
        if (!vm.authReady) {
            status.text = "读取授权…"
            adapter.submit(emptyList())
            return
        }
        // 授权门尚未移植：4.4 切片阶段先把「未授权」如实显示出来
        if (vm.authSession.value == null) {
            status.text = "未授权（4.4 分支：授权门待移植）"
            adapter.submit(emptyList())
            return
        }
        val feed = vm.homeFeeds[vm.homeTab]
        val items = feed?.items.orEmpty()
        status.text = if (vm.homeLoading) {
            "加载中… ${vm.homeTab.name}"
        } else {
            "首页 · ${vm.homeTab.name}（${items.size} 条）"
        }
        adapter.submit(items)
    }

    private class VideoAdapter : RecyclerView.Adapter<VideoAdapter.VH>() {
        private var items: List<VideoItem> = emptyList()

        fun submit(data: List<VideoItem>) {
            items = data
            notifyDataSetChanged()
        }

        class VH(val text: TextView) : RecyclerView.ViewHolder(text)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val tv = TextView(parent.context).apply {
                setTextColor(0xFFEAEAF0.toInt())
                textSize = 18f
                setPadding(28, 22, 28, 22)
                isFocusable = true
                isFocusableInTouchMode = true
                setBackgroundColor(0xFF15151C.toInt())
            }
            return VH(tv)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            holder.text.text = items[position].title
        }

        override fun getItemCount(): Int = items.size
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
