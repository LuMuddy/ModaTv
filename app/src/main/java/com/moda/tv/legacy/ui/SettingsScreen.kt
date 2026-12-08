package com.moda.tv.legacy.ui

import android.app.AlertDialog
import android.content.Context
import android.graphics.Typeface
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.moda.tv.BuildConfig
import com.moda.tv.R
import com.moda.tv.data.local.DecoderMode
import com.moda.tv.data.local.PlayerSpeedOptions
import com.moda.tv.ui.Dest
import com.moda.tv.ui.SettingsSectionId
import com.moda.tv.ui.TvViewModel

/**
 * 设置（View 版，按 master：标题+副标题 + 三分组大卡 + 子页行）。
 * group==null → 菜单；否则 → 子页（播放/网络/关于），返回键由 MainActivity 出栈回菜单。
 */
class SettingsScreen(context: Context, vm: TvViewModel, private val group: SettingsSectionId? = null) : LegacyScreen(context, vm) {

    init {
        setBackgroundColor(LegacyColors.bg)
        build()
    }

    override fun refresh() = Unit

    private fun build() {
        removeAllViews()
        val header = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(48), dp(20), dp(48), dp(8)) }
        val titleRes = group?.titleRes ?: R.string.settings_title
        header.addView(TextView(context).apply {
            text = context.getString(titleRes); setTextColor(LegacyColors.text)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (group == null) 44f else 40f); typeface = Typeface.DEFAULT_BOLD
        })
        header.addView(TextView(context).apply {
            text = group?.let { context.getString(it.descRes) } ?: context.getString(R.string.settings_subtitle)
            setTextColor(LegacyColors.textDim); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); setPadding(0, dp(6), 0, 0)
        })
        addView(header, LinearLayout.LayoutParams(MATCH, WRAP))

        val scroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false; isVerticalFadingEdgeEnabled = false; overScrollMode = OVER_SCROLL_NEVER }
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(48), dp(8), dp(48), dp(32)) }
        scroll.addView(col, ViewGroup.LayoutParams(MATCH, WRAP))
        addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))

        when (group) {
            null -> buildMenu(col)
            SettingsSectionId.Playback -> buildPlayback(col)
            SettingsSectionId.Network -> buildNetwork(col)
            SettingsSectionId.About -> buildAbout(col)
        }
        // 首焦点：菜单→第一张分组卡；子页→第一行
        col.post { if (findFocus() == null) firstFocusable(col)?.requestFocus() }
    }

    private fun firstFocusable(v: View): View? {
        if (v.isFocusable && v.visibility == View.VISIBLE) return v
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) firstFocusable(v.getChildAt(i))?.let { return it }
        }
        return null
    }

    private fun buildMenu(col: LinearLayout) {
        val s = vm.playerSettings.value
        for (id in SettingsSectionId.entries) {
            val summary = when (id) {
                SettingsSectionId.Playback ->
                    context.getString(com.moda.tv.data.local.PlayerCore.Ijk.labelRes) + " · " +
                        context.getString(s.decoderMode.labelRes) + " · " + speedLabel(s.speed)
                SettingsSectionId.Network -> if (vm.authSession.value != null) context.getString(R.string.settings_auth_authorized) else context.getString(R.string.settings_auth_unauthorized)
                SettingsSectionId.About -> "ModaTv " + BuildConfig.VERSION_NAME
            }
            col.addView(groupCard(id, summary) { vm.push(Dest.SettingsGroup(id)) }, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(12) })
        }
    }

    private fun groupCard(id: SettingsSectionId, summary: String, onClick: () -> Unit): View {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(28), dp(20), dp(24), dp(20))
            setBackgroundResource(R.drawable.legacy_menu_normal)
            isFocusable = true; isFocusableInTouchMode = true
        }
        val textCol = LinearLayout(context).apply { orientation = VERTICAL }
        val titleTv = TextView(context).apply { text = context.getString(id.titleRes); setTextColor(LegacyColors.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f); typeface = Typeface.DEFAULT_BOLD }
        val descTv = TextView(context).apply { text = context.getString(id.descRes); setTextColor(LegacyColors.textDim); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); setPadding(0, dp(4), 0, 0) }
        textCol.addView(titleTv, LinearLayout.LayoutParams(WRAP, WRAP))
        textCol.addView(descTv, LinearLayout.LayoutParams(WRAP, WRAP))
        row.addView(textCol, LinearLayout.LayoutParams(0, WRAP, 1f))
        val summaryTv = TextView(context).apply { text = summary; setTextColor(LegacyColors.textDim); setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f) }
        val chevron = TextView(context).apply { text = "›"; setTextColor(LegacyColors.textDim); setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f); setPadding(dp(16), 0, 0, 0) }
        row.addView(summaryTv, LinearLayout.LayoutParams(WRAP, WRAP))
        row.addView(chevron, LinearLayout.LayoutParams(WRAP, WRAP))
        fun paint(focused: Boolean) {
            row.setBackgroundResource(if (focused) R.drawable.legacy_menu_focus else R.drawable.legacy_menu_normal)
            val main = if (focused) LegacyColors.bg else LegacyColors.text
            val dim = if (focused) LegacyColors.bg else LegacyColors.textDim
            titleTv.setTextColor(main); descTv.setTextColor(dim); summaryTv.setTextColor(dim); chevron.setTextColor(dim)
        }
        row.setOnFocusChangeListener { _, has -> paint(has) }
        row.setOnClickListener { onClick() }
        return row
    }

    // ---- 播放子页：内核(固定 IJK) / 解码(切) / 倍速(切) ----
    private fun buildPlayback(col: LinearLayout) {
        val s = vm.playerSettings.value
        col.addView(readRow(context.getString(R.string.settings_playback_core), context.getString(com.moda.tv.data.local.PlayerCore.Ijk.labelRes), context.getString(R.string.settings_playback_core_hint)))
        cyclingRow(
            col,
            context.getString(R.string.settings_playback_decoder),
            context.getString(s.decoderMode.labelRes),
            context.getString(R.string.settings_playback_decoder_hint),
        ) {
            val cur = vm.playerSettings.value
            val next = if (cur.decoderMode == DecoderMode.Hardware) DecoderMode.Software else DecoderMode.Hardware
            vm.updatePlayerSettings(cur.copy(decoderMode = next))
            context.getString(next.labelRes)
        }
        cyclingRow(
            col,
            context.getString(R.string.settings_playback_default_speed),
            speedLabel(s.speed),
            context.getString(R.string.settings_playback_default_speed_hint),
        ) {
            val cur = vm.playerSettings.value
            val idx = PlayerSpeedOptions.indexOfFirst { it.value == cur.speed }.let { if (it < 0) 0 else it }
            val next = PlayerSpeedOptions[(idx + 1) % PlayerSpeedOptions.size]
            vm.updatePlayerSettings(cur.copy(speed = next.value))
            next.label
        }
    }

    // ---- 网络子页：清理行 ----
    private fun buildNetwork(col: LinearLayout) {
        clearRow(col, R.string.settings_network_clear_history, R.string.clear_history_message) { vm.clearHistory() }
        clearRow(col, R.string.settings_network_clear_favorites, R.string.clear_favorites_message) { vm.clearFavorites() }
        clearRow(col, R.string.settings_network_clear_search, R.string.clear_search_message) { vm.clearSearchHistory() }
        clearRow(col, R.string.settings_network_clear_completed, R.string.clear_completed_message) { vm.clearCompleted() }
        clearRow(col, R.string.settings_network_clear_auth, R.string.clear_auth_message) { vm.signOut() }
    }

    // ---- 关于子页：只读信息 ----
    private fun buildAbout(col: LinearLayout) {
        col.addView(readRow(context.getString(R.string.settings_about_version), BuildConfig.VERSION_NAME, null))
        col.addView(readRow(context.getString(R.string.settings_about_build), BuildConfig.VERSION_CODE.toString(), null))
        col.addView(readRow(context.getString(R.string.settings_about_android), Build.VERSION.RELEASE + " / API " + Build.VERSION.SDK_INT, null))
    }

    private fun speedLabel(v: Float): String = PlayerSpeedOptions.firstOrNull { it.value == v }?.label ?: (v.toString() + "x")

    private fun clearRow(col: LinearLayout, labelRes: Int, msgRes: Int, action: () -> Unit) {
        val row = actionRow(context.getString(labelRes))
        row.setOnClickListener {
            AlertDialog.Builder(context)
                .setMessage(msgRes)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.common_confirm) { _, _ -> action() }
                .show()
        }
        col.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(10) })
    }

    private fun cyclingRow(col: LinearLayout, label: String, initial: String, hint: String, onNext: () -> String) {
        val row = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(16))
            setBackgroundResource(R.drawable.legacy_card_normal)
            isFocusable = true; isFocusableInTouchMode = true
        }
        val top = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val labelTv = TextView(context).apply { text = label; setTextColor(LegacyColors.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f) }
        top.addView(labelTv, LinearLayout.LayoutParams(0, WRAP, 1f))
        val valueTv = TextView(context).apply { text = initial; setTextColor(LegacyColors.accentSoft); setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f); typeface = Typeface.DEFAULT_BOLD }
        top.addView(valueTv)
        row.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))
        val hintTv = TextView(context).apply { text = hint; setTextColor(LegacyColors.textDim); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); setPadding(0, dp(4), 0, 0) }
        row.addView(hintTv)
        row.setOnFocusChangeListener { v, has ->
            v.setBackgroundResource(if (has) R.drawable.legacy_card_focus_white else R.drawable.legacy_card_normal)
            labelTv.setTextColor(if (has) LegacyColors.bg else LegacyColors.text)
            valueTv.setTextColor(if (has) LegacyColors.bg else LegacyColors.accentSoft)
            hintTv.setTextColor(if (has) LegacyColors.bg else LegacyColors.textDim)
        }
        row.setOnClickListener { valueTv.text = onNext() }
        col.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(10) })
    }

    private fun actionRow(label: String): TextView = TextView(context).apply {
        text = label
        setTextColor(LegacyColors.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        setPadding(dp(24), dp(16), dp(24), dp(16))
        setBackgroundResource(R.drawable.legacy_card_normal)
        isFocusable = true; isFocusableInTouchMode = true
        setOnFocusChangeListener { v, has ->
            v.setBackgroundResource(if (has) R.drawable.legacy_card_focus_white else R.drawable.legacy_card_normal)
            (v as TextView).setTextColor(if (has) LegacyColors.bg else LegacyColors.text)
        }
    }

    private fun readRow(label: String, value: String?, hint: String?): View {
        val row = LinearLayout(context).apply {
            orientation = VERTICAL; setPadding(dp(24), dp(16), dp(24), dp(16)); setBackgroundResource(R.drawable.legacy_card_normal)
        }
        val top = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(TextView(context).apply { text = label; setTextColor(LegacyColors.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f) }, LinearLayout.LayoutParams(0, WRAP, 1f))
        if (!value.isNullOrBlank()) top.addView(TextView(context).apply { text = value; setTextColor(LegacyColors.textDim); setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f) })
        row.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))
        if (!hint.isNullOrBlank()) row.addView(TextView(context).apply { text = hint; setTextColor(LegacyColors.textDim); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); setPadding(0, dp(4), 0, 0) })
        return row
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
