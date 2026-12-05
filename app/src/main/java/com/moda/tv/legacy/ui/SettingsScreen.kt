package com.moda.tv.legacy.ui

import android.app.AlertDialog
import android.content.Context
import android.os.Build
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.moda.tv.BuildConfig
import com.moda.tv.R
import com.moda.tv.ui.TvViewModel

/**
 * 设置页（View 版精简版）：播放内核/解码只读展示 + 本地数据清理 + 关于。
 * 分组菜单/子页在 master 是三页，这里合成一屏可滚动列表——4.4 盒子屏小，少一层导航更省按键。
 * 清理全部先弹确认（不可撤销），与 master 的 ClearConfirmDialog 同义。
 */
class SettingsScreen(context: Context, vm: TvViewModel) : LegacyScreen(context, vm) {

    private val column = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(32), dp(16), dp(32), dp(32))
    }

    init {
        setBackgroundColor(LegacyColors.bg)
        val bar = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(12), 0, dp(12)) }
        bar.addView(button(context.getString(R.string.search_back)) { vm.pop() })
        bar.addView(TextView(context).apply {
            text = context.getString(R.string.settings_title); setTextColor(LegacyColors.text); textSize = 24f
            setPadding(dp(16), 0, 0, 0)
        })
        addView(bar, LinearLayout.LayoutParams(MATCH, WRAP))

        val scroll = ScrollView(context)
        scroll.addView(column)
        addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))

        build()
    }

    private fun build() {
        val st = vm.playerSettings.value
        column.addView(header(context.getString(R.string.settings_group_playback_title)))
        column.addView(info(context.getString(R.string.settings_playback_core) + "：" + context.getString(com.moda.tv.data.local.PlayerCore.Ijk.labelRes)))
        column.addView(info(context.getString(R.string.settings_playback_decoder) + "：" + context.getString(st.decoderMode.labelRes)))
        column.addView(info(context.getString(R.string.settings_playback_default_speed) + "：" + st.speed + "x"))

        column.addView(header(context.getString(R.string.settings_group_network_title)))
        column.addView(button(context.getString(R.string.settings_network_clear_history)) { confirm(R.string.clear_history_message) { vm.clearHistory() } })
        column.addView(button(context.getString(R.string.settings_network_clear_favorites)) { confirm(R.string.clear_favorites_message) { vm.clearFavorites() } })
        column.addView(button(context.getString(R.string.settings_network_clear_search)) { confirm(R.string.clear_search_message) { vm.clearSearchHistory() } })
        column.addView(button(context.getString(R.string.settings_network_clear_completed)) { confirm(R.string.clear_completed_message) { vm.clearCompleted() } })
        column.addView(button(context.getString(R.string.settings_network_clear_auth)) { confirm(R.string.clear_auth_message) { vm.signOut() } })

        column.addView(header(context.getString(R.string.settings_group_about_title)))
        column.addView(info(context.getString(R.string.app_name)))
        column.addView(info(context.getString(R.string.settings_about_version) + " " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")"))
        column.addView(info("Android " + Build.VERSION.RELEASE + " / API " + Build.VERSION.SDK_INT))
    }

    override fun refresh() = Unit

    private fun confirm(messageRes: Int, action: () -> Unit) {
        AlertDialog.Builder(context)
            .setMessage(messageRes)
            .setNegativeButton(R.string.common_cancel, null)
            .setPositiveButton(R.string.common_confirm) { _, _ -> action() }
            .show()
    }

    private fun header(text: String): TextView = TextView(context).apply {
        this.text = text
        setTextColor(LegacyColors.accent); textSize = 18f
        setPadding(0, dp(20), 0, dp(8))
    }

    private fun info(text: String): TextView = TextView(context).apply {
        this.text = text
        setTextColor(LegacyColors.textDim); textSize = 15f
        setPadding(0, dp(6), 0, dp(6))
    }

    private fun button(label: String, onClick: () -> Unit): TextView = TextView(context).apply {
        text = label
        setTextColor(LegacyColors.text); textSize = 16f
        setPadding(dp(18), dp(14), dp(18), dp(14))
        isFocusable = true; isFocusableInTouchMode = true
        setBackgroundColor(LegacyColors.surface)
        setOnFocusChangeListener { v, has -> v.setBackgroundColor(if (has) LegacyColors.surfaceFocused else LegacyColors.surface) }
        setOnClickListener { onClick() }
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
