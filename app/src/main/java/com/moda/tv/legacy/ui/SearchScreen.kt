package com.moda.tv.legacy.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.moda.tv.R
import com.moda.tv.legacy.ui.components.LegacyImage
import com.moda.tv.data.ApiException
import com.moda.tv.data.Repo
import com.moda.tv.model.VideoItem
import com.moda.tv.ui.Dest
import com.moda.tv.ui.TvViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 搜索页（View 版）：输入框 + 热词 + 结果网格。
 * 取数走 Repo 既有方法（屏幕层只调 Repo 门面，不碰 Api/OkHttp）；失败翻译走 appErrorText。
 */
class SearchScreen(context: Context, vm: TvViewModel) : LegacyScreen(context, vm) {

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val input = EditText(context).apply {
        hint = context.getString(R.string.search_hint_input)
        setSingleLine()
    }
    private val hotRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
    private val status = TextView(context).apply {
        setTextColor(LegacyColors.textDim); textSize = 16f; gravity = Gravity.CENTER
        setPadding(dp(24), dp(16), dp(24), dp(16))
    }
    private val adapter = ResultAdapter { item -> vm.push(Dest.Detail(item.cid, item.title)) }
    private val recycler = RecyclerView(context).apply {
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        layoutManager = GridLayoutManager(context, 4)
        adapter = this@SearchScreen.adapter
        setPadding(0, dp(8), 0, dp(24)); clipToPadding = false
    }

    init {
        setBackgroundColor(LegacyColors.bg)
        val bar = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(12), 0, dp(8)) }
        bar.addView(action(context.getString(R.string.search_back)) { vm.pop() })
        bar.addView(input, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(12); marginEnd = dp(12) })
        bar.addView(action(context.getString(R.string.search_submit)) { submit() })
        addView(bar, LinearLayout.LayoutParams(MATCH, WRAP))

        val hotTitle = TextView(context).apply {
            text = context.getString(R.string.search_hotword_title); setTextColor(LegacyColors.textDim); textSize = 14f
            setPadding(0, dp(4), 0, dp(4))
        }
        addView(hotTitle, LinearLayout.LayoutParams(MATCH, WRAP))
        val hotScroll = android.widget.HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false; isHorizontalFadingEdgeEnabled = false; overScrollMode = OVER_SCROLL_NEVER
            addView(hotRow)
        }
        addView(hotScroll, LinearLayout.LayoutParams(MATCH, WRAP))
        addView(status, LinearLayout.LayoutParams(MATCH, WRAP))
        addView(recycler, LinearLayout.LayoutParams(MATCH, 0, 1f))

        status.text = context.getString(R.string.search_idle_hint)
        loadHotWords()
    }

    override fun refresh() = Unit

    private fun loadHotWords() {
        scope.launch {
            val words = runCatching { Repo.hotWords() }.getOrDefault(emptyList())
            hotRow.removeAllViews()
            for (w in words.take(12)) {
                hotRow.addView(chip(w) {
                    input.setText(w)
                    submit()
                })
            }
        }
    }

    private fun submit() {
        val q = input.text.toString().trim()
        if (q.isEmpty()) return
        status.text = context.getString(R.string.search_loading, q)
        scope.launch {
            try {
                val list = Repo.search(q)
                adapter.submit(list)
                status.text = if (list.isEmpty()) context.getString(R.string.search_no_result, q)
                else context.getString(R.string.search_result_count, list.size)
            } catch (e: ApiException) {
                status.text = appErrorText(context, e.error)
            } catch (e: Exception) {
                status.text = context.getString(R.string.err_network)
            }
        }
    }

    override fun onDetachedFromWindow() {
        scope.cancel()
        super.onDetachedFromWindow()
    }

    private fun action(label: String, onClick: () -> Unit): TextView = TextView(context).apply {
        text = label
        setTextColor(LegacyColors.text); textSize = 15f
        setPadding(dp(16), dp(10), dp(16), dp(10))
        isFocusable = true; isFocusableInTouchMode = true
        setBackgroundColor(LegacyColors.surface)
        setOnFocusChangeListener { v, has -> v.setBackgroundColor(if (has) LegacyColors.surfaceFocused else LegacyColors.surface) }
        setOnClickListener { onClick() }
    }

    private fun chip(label: String, onClick: () -> Unit): TextView = action(label, onClick).apply {
        setPadding(dp(12), dp(8), dp(12), dp(8)); textSize = 14f
        layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(8) }
    }

    private inner class ResultAdapter(private val onClick: (VideoItem) -> Unit) : RecyclerView.Adapter<ResultAdapter.VH>() {
        private var items: List<VideoItem> = emptyList()

        fun submit(data: List<VideoItem>) {
            items = data
            notifyDataSetChanged()
        }

        inner class VH(val card: LinearLayout, val image: ImageView, val title: TextView) : RecyclerView.ViewHolder(card)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                isFocusable = true; isFocusableInTouchMode = true
                setPadding(dp(6), dp(6), dp(6), dp(6))
                setBackgroundColor(LegacyColors.surface)
            }
            val image = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
            card.addView(image, LinearLayout.LayoutParams(MATCH, dp(104)))
            val title = TextView(context).apply {
                setTextColor(LegacyColors.text); textSize = 13f; maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(dp(6), dp(6), dp(6), dp(4))
            }
            card.addView(title, LinearLayout.LayoutParams(MATCH, WRAP))
            card.setOnFocusChangeListener { v, has -> v.setBackgroundColor(if (has) LegacyColors.surfaceFocused else LegacyColors.surface) }
            val vh = VH(card, image, title)
            card.setOnClickListener {
                val pos = vh.adapterPosition
                if (pos != RecyclerView.NO_POSITION) onClick(items[pos])
            }
            return vh
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.title.text = item.title
            LegacyImage.load(item.thumbCover, holder.image)
        }

        override fun getItemCount(): Int = items.size
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
