package com.moda.tv.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.LocalContentColor
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import com.moda.tv.R
import com.moda.tv.model.LibraryEntry
import com.moda.tv.model.Tier
import com.moda.tv.model.VideoItem
import com.moda.tv.ui.player.tierNameText
import com.moda.tv.ui.theme.ModaColors
import com.moda.tv.ui.theme.TvBody
import com.moda.tv.ui.theme.TvCaption
import com.moda.tv.ui.theme.TvHeading
import com.moda.tv.ui.theme.TvTitle

/**
 * 焦点描边：TV 上离得远，只靠放大不够，必须同时有明显白边。
 *
 * 描边形状必须比卡片**向内缩 width/2**，让整条描边落在卡片内部。
 *
 * 原因（读 tv-material Surface.kt 的 tvSurfaceBorder 确认）：
 *   drawOutline(style = Stroke(width)) 是沿 shape 轮廓**居中**描的，
 *   外侧一半会画到卡片边界之外。而 Card 自己加了 graphicsLayer{clip = true}，
 *   那一半会被裁掉 —— 表现就是「白边只剩内侧一半，或者干脆看不见」。
 *   向内缩之后描边完全在内，clip 裁不到，也不依赖列表给它留多少空白。
 *
 * 这是根治：之前试过在列表项外面加 padding（listItemInset），
 * 但那是让「项」变大，卡片边界与描边的关系没变，一换容器尺寸就复发。
 */
private fun focusBorder(width: Dp, corner: Dp, color: Color = ModaColors.Focus) =
    Border(border = BorderStroke(width, color), shape = RoundedCornerShape(corner))


/**
 * 填蓝色卡底专用两个深色。
 *
 * ModaColors.Accent(#3D7BFF) 配白字只有 3.84:1、AccentSoft(#6E9BFF) 只有 2.69:1，
 * 都低于 WCAG AA 的 4.5:1。颜色常量在 theme/Theme.kt（不在本次修复边界内），
 * 所以在这里派生两个更深的工作色，凡是「蓝底 + 白字」的填充态都用它们：
 *   AccentDeep   #2A5FD6 → 白字 5.67:1 合格
 *   AccentDeepHi #3568DE → 白字 5.02:1 合格（聚焦/按下时略亮，仍有反馈感）
 */
private val AccentDeep = Color(0xFF2A5FD6)
private val AccentDeepHi = Color(0xFF3568DE)

/**
 * 首页轮播的高度预算。实机屏幕是 960x540dp（1920x1080 @320dpi），
 * 一屏必须同时放下「工具栏 + 轮播整体 + 一行内容卡片」，所以尺寸定死而不是随内容长：
 *   主视觉 168dp + 间距 10dp + 缩略图行约 90dp + 内边距 ≈ 270dp，落在 260~300 的预算内。
 * 定死高度的另一个原因：换图时布局不能抖，否则下方内容行的位置会跟着跳。
 */
private val HERO_STAGE_HEIGHT = 360.dp

/** 缩略图宽：16:9 的 160dp 宽 ≈ 90dp 高，一排能露出 5~6 条，提示「后面还有」 */
/** 竖版缩略图：宽 72dp、高 100dp（约 3:4），叠在大图右下角时不遮挡主体 */
private val HERO_THUMB_WIDTH = 72.dp
private val HERO_THUMB_HEIGHT = 100.dp

/**
 * 缩略图行的可视槽位数：4.5 张。
 * 整张卡收在"4 张 + 第 5 张露一半"，那半张就是「后面还有」的提示——
 * 显示整整 5 张反而看不出还有没有更多。
 */
private const val HERO_THUMB_VISIBLE = 4.5f

/** 缩略图之间的间距，宽度预算与 LazyRow 的 horizontalArrangement 都引用它 */
private val HERO_THUMB_GAP = 8.dp

/**
 * 焦点白描边要的溢出余量。
 *
 * 放大 1.06 → 每边多出 (72 × 0.06) / 2 ≈ 2.2dp，外加 3dp 描边画在形状之外，
 * 合计约 5.2dp。这个余量必须由 LazyRow 自己的 contentPadding 提供：
 * 画在 LazyRow 之外（外层 Box 的 padding/modifier）是没用的——
 * LazyRow 会按自己的视口裁掉子项溢出，贴在视口边缘的那张白边就只剩一半。
 * 取 8dp 给亚像素与描边抗锯齿留一点富余。
 */
private val HERO_THUMB_FOCUS_ROOM = 8.dp

/** 缩略图行左右内边距：既是视觉留白，也承载焦点描边的溢出余量 */
private val HERO_THUMB_STRIP_PAD = HERO_THUMB_FOCUS_ROOM

/**
 * ============ 可聚焦元素内的文字配色规则（务必遵守） ============
 *
 * 1) 可聚焦元素内部**禁止硬编码文字颜色**（禁止 color = ModaColors.TextDim 之类）。
 * 2) 原因有两层，第二层是隐形坑：
 *    - 容器在聚焦/按下时会把底换成别的颜色（聚焦=纯白，见下面各 Card 的 focusedContainerColor），
 *      文字必须跟着容器走，否则白底上的浅色字直接看不见。
 *    - TvTitle/TvBody/TvCaption 这些 TextStyle 里**把颜色烤死在 style.color 上**，
 *      而 Text 的取色顺序是 color.takeOrElse { style.color.takeOrElse { LocalContentColor } }。
 *      也就是说「不传 color」并不会跟随内容色，style 里那个死颜色会赢。
 *      所以可聚焦容器里必须显式写 color = LocalContentColor.current。
 * 3) 次级文字用 LocalContentColor.current.copy(alpha = 0.75f) 表达层级：
 *      白底(Bg@75%→#48484B) 9.11:1；深底卡(Text@75%) 8.66:1，都远超 4.5:1。
 * 4) 用的是 androidx.tv.material3.LocalContentColor —— tv-material 的 Card/Surface 提供的是
 *    这一个，material3 包里同名的是另一个 CompositionLocal，读错了永远是默认黑，不会跟随反色。
 */
@Composable
private fun contentColor() = LocalContentColor.current

/** 次级文字色：跟随容器内容色压一档透明度，而不是写死某个灰色 */
@Composable
private fun secondaryContentColor() = LocalContentColor.current.copy(alpha = 0.75f)

/**
 * 中文墨迹相对基线的位置（em）：字形顶部约在上方 0.87em，最低笔画约在下方 0.06em，
 * 于是墨迹的几何中心在基线上方 0.405em。用它替代 ascent/descent 比例来判「居中」，
 * 结果不随字体变。
 */
private const val CJK_INK_CENTER_EM = 0.405f

@Composable
fun ActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    /*
     * 默认按"弹窗/空态里的裸按钮"处理，允许聚焦放大。
     * 一旦这个按钮被放进滚动容器（如详情页的纵向页体），必须传 1f：
     * 放大只改绘制不改布局，白框上下沿会被视口切掉（焦点样式只许改绘制，不许改尺寸）。
     */
    focusedScale: Float = 1.08f,
    /*
     * 标签字号。默认 20sp 是列表页/空态里合适的尺寸；
     * 开机授权门这种「一屏只有两个按钮、隔两三米看」的场景允许调大。
     */
    labelSize: TextUnit = 20.sp,
    /*
     * 标签是否在这个按钮内部水平居中。
     *
     * 默认 false：tv-material 的 Button 内容行是靠左排的，而绝大多数调用点都是
     * 「宽度跟着文字走」的窄按钮，居不居中根本看不出来。
     * 只有「被 weight/fillMaxWidth 撑得很宽」的按钮才需要显式打开——
     * 注意别反过来在默认路径上加 fillMaxWidth：那会让弹窗里的窄按钮在无界约束下撑满整行。
     */
    centerLabel: Boolean = false,
    /** 圆角。默认 10dp 是列表/弹窗里的方角按钮；授权门那种「一屏两个胶囊」可以调到 32dp */
    cornerRadius: Dp = 10.dp,
) {
    val corner = cornerRadius
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = ButtonDefaults.shape(shape = RoundedCornerShape(corner)),
        colors = ButtonDefaults.colors(
            containerColor = if (primary) AccentDeep else ModaColors.SurfaceHigh,
            contentColor = if (primary) Color.White else ModaColors.Text,
            focusedContainerColor = if (primary) AccentDeepHi else ModaColors.Focus,
            // 白底必须配近黑字：White on Focus 是 1.00:1，是全盲
            focusedContentColor = if (primary) Color.White else ModaColors.Bg,
            pressedContainerColor = AccentDeepHi,
            pressedContentColor = Color.White,
            disabledContainerColor = ModaColors.Surface,
            disabledContentColor = ModaColors.TextDim,
        ),
        scale = ButtonDefaults.scale(scale = 1f, focusedScale = focusedScale),
        border = ButtonDefaults.border(
            border = Border.None,
            focusedBorder = focusBorder(3.dp, corner),
        ),
        contentPadding = ButtonDefaults.ContentPadding,
    ) {
        val labelStyle = TvBody.copy(
            fontSize = labelSize,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        )
        val label: @Composable () -> Unit = {
            Text(
                text = text,
                style = labelStyle,
                // 显式跟随内容色：TvBody 里烤死的 #F2F3F7 在聚焦白底上只有 1.11:1
                color = contentColor(),
            )
        }
        // 宽按钮才需要这一层：Box 吃掉按钮内部的整行宽度，把文字摆到正中
        if (centerLabel) {
            // 宽高都要吃满：只填宽度时，行内竖直方向仍是靠上排的，
            // 按钮被撑高之后文字看着就「顶在上面」——实测在 68dp 高的胶囊上很明显
            //
            // 再往下是「行盒居中 ≠ 墨迹居中」：行盒高度是 ascent + descent，而中文字形基本
            // 不越过基线，descent 那条空白全挂在字形下面。ascent/descent 比例随字体变，
            // 所以同一个胶囊在不同设备上标签高低不同（实测 68dp 胶囊：模拟器字体几乎正中，
            // 某电视字体里 27sp 的「授权」高 3dp、23sp 的「退出」高 6dp）。
            // 所以不猜比例，按「中文墨迹在基线上方 0.87em、下方 0.06em」这条与字体无关的
            // 事实把基线摆到几何中心。
            val inkCenter = with(LocalDensity.current) { (labelSize * CJK_INK_CENTER_EM).toPx() }
            val measurer = rememberTextMeasurer()
            val layout = remember(measurer, text, labelStyle) {
                measurer.measure(AnnotatedString(text), labelStyle)
            }
            // 行盒被 Box 居中 → 行顶 = -高度/2，当前基线 = 行顶 + firstBaseline
            val shift = inkCenter - layout.firstBaseline + layout.size.height / 2f
            Box(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .offset { IntOffset(0, shift.roundToInt()) },
                contentAlignment = Alignment.Center,
            ) { label() }
        } else {
            label()
        }
    }
}

/**
 * 首页工具栏用的纯图标按钮。
 * TV 上图标按钮的点击/焦点面积必须够大（56dp 起），否则遥控器很难停住；
 * contentDescription 不是可选项——屏幕阅读器和自动化测试都靠它识别按钮语义。
 */
@Composable
fun IconActionButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** 只作用于图标本身（例如刷新时的自转），不影响按钮的点击/焦点区域 */
    iconModifier: Modifier = Modifier,
) {
    val corner = 12.dp
    IconButton(
        onClick = onClick,
        modifier = modifier.size(56.dp),
        enabled = enabled,
        shape = IconButtonDefaults.shape(shape = RoundedCornerShape(corner)),
        colors = IconButtonDefaults.colors(
            containerColor = ModaColors.SurfaceHigh,
            contentColor = ModaColors.Text,
            // 聚焦仍是白底 + 近黑图标，与其余可聚焦元素保持同一套反色语言
            focusedContainerColor = ModaColors.Focus,
            focusedContentColor = ModaColors.Bg,
            pressedContainerColor = AccentDeepHi,
            pressedContentColor = Color.White,
            // 禁用态（如尚未接线的历史/收藏）压暗但仍可辨识，避免看起来像坏掉的按钮
            disabledContainerColor = ModaColors.Surface,
            disabledContentColor = ModaColors.TextDim,
        ),
        scale = IconButtonDefaults.scale(scale = 1f, focusedScale = 1.08f),
        border = IconButtonDefaults.border(
            border = Border.None,
            focusedBorder = focusBorder(3.dp, corner),
        ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(28.dp).then(iconModifier),
            // tv-material 的 Icon 默认 tint = LocalContentColor，这里显式写一遍强调「跟内容色走」
            tint = contentColor(),
        )
    }
}

/** 首页/搜索里的竖版海报卡 */
@Composable
fun VideoCard(
    item: VideoItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp? = 210.dp,
    /**
     * 卡片标题行数。首页行把它压到 1：两行标题会让整行高度不可预测，
     * 「一屏内看到一整行」就没法保证（见 HomeScreen 里轮播高度的取舍说明）。
     */
    titleMaxLines: Int = 2,
    /**
     * 是否画副标题那一行。首页 5 列网格里必须关掉：
     * 副标题又是一整行 14sp 文字，加上标题就是两行 + 海报，
     * 一屏连两行海报都放不下，而且「有无副标题」还会让行高在数据之间来回跳。
     */
    showSubtitle: Boolean = true,
) {
    val corner = 12.dp
    val sized = if (width == null) modifier else modifier.width(width)
    Card(
        onClick = onClick,
        modifier = sized,
        shape = CardDefaults.shape(shape = RoundedCornerShape(corner)),
        colors = CardDefaults.colors(
            containerColor = ModaColors.Surface,
            contentColor = ModaColors.Text,
            focusedContainerColor = ModaColors.SurfaceHigh,
            focusedContentColor = ModaColors.Text,
            pressedContainerColor = AccentDeepHi,
            pressedContentColor = Color.White,
        ),
        // 不放大：scale 只改绘制、不改布局，超出视口的那一截会被 Lazy 网格视口切掉，
        // 表现就是「光标移到第一行/最后一行时，选中框少一条边」。
        // 焦点态由白描边 + 底色变化表达（与设置页的 SettingRow 同一套）。
        scale = CardDefaults.scale(scale = 1f, focusedScale = 1f, pressedScale = 1f),
        border = CardDefaults.border(
            border = Border.None,
            focusedBorder = focusBorder(3.dp, corner),
        ),
    ) {
        Box(Modifier.fillMaxWidth()) {
            RemoteImage(
                url = item.cover,
                title = item.title,
                cid = item.cid,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 4f),
                corner = 0.dp,
            )
            // 角标竖排：分类在上，榜位/评分在下。两个都压在右上角同一个角上，
            // 分开 align 会互相盖住，所以它们必须共处一个 Column。
            // 它们都是 Box+Text、没有 clickable：卡片本身是唯一的焦点目标。
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
                horizontalAlignment = Alignment.End,
            ) {
                // 分类：由上游的类型码取资源（1 电影 / 2 电视剧 / 3 动漫 …），
                // 复用 tab_* 那组文案——它们是同一个词，重复定义只会多一份要同步的翻译
                val categoryRes = categoryRes(item.categoryType)
                val category = if (categoryRes == 0) "" else stringResource(categoryRes)
                if (category.isNotBlank()) {
                    Badge(text = category)
                }
                // 榜位 / 评分用中性深色：它是补充信息，不与分类抢视觉权重；
                // 而且这段是上游原文（"动作电影榜第1名" / "9.8分"），属于数据不是界面文案
                if (item.badge.isNotBlank()) {
                    if (category.isNotBlank()) Spacer(Modifier.height(4.dp))
                    Badge(text = item.badge, color = Color(0xA6000000))
                }
            }
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = item.title,
                // 与历史/收藏/搜索卡同样的 18sp：同一部剧在两个页面里字号不同最容易被看出来
                style = TvBody.copy(fontSize = 18.sp),
                color = contentColor(),
                maxLines = titleMaxLines,
                overflow = TextOverflow.Ellipsis,
            )
            if (showSubtitle && item.subtitle.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = item.subtitle,
                    style = TvCaption.copy(fontSize = 14.sp),
                    color = secondaryContentColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * 上游内容类型码 → 分类文案资源。0 = 未知（老缓存 / 后端条目），UI 侧不画角标。
 *
 * 码值是 v.qq.com 卡片里的 categoryType 实测取值（HtmlCards 解析）。
 * 文案复用 tab_*：分类角标说的就是这几个词，另开一组只会多一份要同步的翻译。
 */
private fun categoryRes(categoryType: Int): Int = when (categoryType) {
    1 -> R.string.tab_movie
    2 -> R.string.tab_tv
    3 -> R.string.tab_cartoon
    4 -> R.string.tab_sports
    9 -> R.string.tab_doco
    10 -> R.string.tab_variety
    29 -> R.string.tab_auto
    106 -> R.string.tab_child
    111 -> R.string.tab_art
    else -> 0
}

/**
 * 首页「继续观看」行的卡片：海报（底部叠进度条）+ 剧名 + 第 N 集 + 进度。
 *
 * 为什么和 HistoryScreen 的 HistoryCard 不复用：
 * 那个卡片带「删除」按钮，删除按钮必须靠几何位置从海报按「下」才够得着（见它的注释），
 * 首页这一行是要横着扫的，多一个可聚焦按钮会让左右键在「卡片 → 删除 → 下一张」之间打转。
 * 首页只读、只续播，所以这里刻意做得更薄：整张卡一个焦点目标，左右就是左右。
 *
 * 用 RemoteImage 而不是 VideoCard 的内部结构：VideoCard 带 badge/副标题两行文字，
 * 一行十张横向铺开时高度会随副标题有无而浮动，行高就不稳了。
 */
@Composable
fun ContinueWatchingCard(
    entry: LibraryEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp? = 110.dp,
) {
    val corner = 12.dp
    val sized = if (width == null) modifier else modifier.width(width)
    Card(
        onClick = onClick,
        modifier = sized,
        shape = CardDefaults.shape(shape = RoundedCornerShape(corner)),
        colors = CardDefaults.colors(
            containerColor = ModaColors.Surface,
            contentColor = ModaColors.Text,
            focusedContainerColor = ModaColors.SurfaceHigh,
            focusedContentColor = ModaColors.Text,
            pressedContainerColor = AccentDeepHi,
            pressedContentColor = Color.White,
        ),
        // 同 VideoCard：网格里不放大，避免聚焦框被视口切边
        scale = CardDefaults.scale(scale = 1f, focusedScale = 1f, pressedScale = 1f),
        border = CardDefaults.border(
            border = Border.None,
            focusedBorder = focusBorder(3.dp, corner),
        ),
    ) {
        Column {
            Box(Modifier.fillMaxWidth()) {
                RemoteImage(
                    url = entry.cover,
                    title = entry.title,
                    modifier = Modifier.fillMaxWidth().aspectRatio(3f / 4f),
                    corner = 0.dp,
                )
                // 进度条压在图片下沿：它必须和海报是一体的，
                // 挪到文字区就成了第三行小字，3 米外根本读不出来看到哪了
                if (entry.durationMs > 0L) {
                    WatchProgressBar(
                        positionMs = entry.positionMs,
                        durationMs = entry.durationMs,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
            Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                Text(
                    text = entry.title,
                    style = TvBody.copy(fontSize = 16.sp),
                    color = contentColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    // 集号与进度压在同一行：两行文字会把卡高撑过海报，
                    // 十张并排时下面那半行就永远露不全
                    text = entryEpisodeLabel(entry.episodeIndex) + watchProgressSuffix(entry),
                    // 12sp 在 3 米外只剩噪点：副行统一 14sp，与历史/收藏页同档
                    style = TvCaption.copy(fontSize = 14.sp),
                    color = secondaryContentColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 进度条：positionMs / durationMs 夹到 0..1，脏数据不会把条画到卡片外面 */
@Composable
private fun WatchProgressBar(positionMs: Long, durationMs: Long, modifier: Modifier = Modifier) {
    val fraction = if (durationMs > 0L) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    // 8dp：电视上 3 米观看距离，再细就只剩一条噪点了；深色槽保证任何海报上都看得出这是进度条
    Box(modifier.fillMaxWidth().height(8.dp).background(Color.Black.copy(alpha = 0.72f))) {
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(ModaColors.Accent))
    }
}

/**
 * 集号按人话显示：库里存的是 0 起下标，用户看到的是「第几集」。
 *
 * 是 @Composable 而不是纯函数：文案要跟系统语言走，只能在这里取资源（见 ErrorText.kt 的同类理由）。
 */
@Composable
private fun entryEpisodeLabel(episodeIndex: Int): String =
    if (episodeIndex < 0) {
        stringResource(R.string.core_episode_unknown)
    } else {
        stringResource(R.string.core_episode_index, episodeIndex + 1)
    }

/** 进度后缀：「· 32:15 / 47:38」；没有时长信息时返回空串，不显示半截文案 */
private fun watchProgressSuffix(entry: LibraryEntry): String {
    if (entry.durationMs <= 0L) return ""
    return " · " + watchClock(entry.positionMs) + " / " + watchClock(entry.durationMs)
}

private fun watchClock(ms: Long): String {
    val total = ms.coerceAtLeast(0L) / 1000L
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}

/**
 * 大图区的可视化内容（海报 + 左侧暗色渐变 + 文案）。
 *
 * 单独抽出来是为了让 Crossfade 只重绘这一块：下面缩略图行的焦点矩形、
 * 滚动位置在切条时都不能被重建，否则遥控器手感会跳。
 */
@Composable
private fun HeroStage(
    item: VideoItem,
    fallbackCover: String = "",
    onCoverReady: (String) -> Unit = {},
) {
    Box(Modifier.fillMaxSize()) {
        // 垫底层：上一张已经加载出来的封面。新图在下面覆盖上去，
        // 加载期间用户看到的是「旧图」而不是空白卡，切换感才连续。
        if (fallbackCover.isNotBlank()) {
            RemoteImage(
                url = fallbackCover,
                title = item.title,
                modifier = Modifier.fillMaxSize(),
                corner = 0.dp,
            )
        }
        RemoteImage(
            // 主视觉用横版裁切：竖版海报塞进 16:9 会把人脸裁掉，
            // 和下方竖版缩略图必须是两种构图，否则看起来就是「同一张放大缩小」
            url = item.wideCover,
            title = item.title,
            modifier = Modifier.fillMaxSize(),
            corner = 0.dp,
            onLoaded = { loaded -> if (loaded) onCoverReady(item.wideCover) },
        )
        // 左侧暗色渐变：海报可能是浅色（云雾/雪景），纯白字压上去会看不清。
        // 从左向右渐隐，只压文字那一侧，海报右侧仍然完整可见。
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .fillMaxWidth(0.60f)
                .background(
                    // 剧照本身明暗不定（有蓝天雪景、也有暗夜），文字必须靠自己那层遮罩保证可读。
                    // 遮罩只覆盖左侧 60%，右侧仍露出完整剧照；峰值 0.92 足够压住任何亮背景。
                    Brush.horizontalGradient(
                        0f to ModaColors.Bg.copy(alpha = 0.92f),
                        0.45f to ModaColors.Bg.copy(alpha = 0.80f),
                        0.75f to ModaColors.Bg.copy(alpha = 0.38f),
                        1f to Color.Transparent,
                    ),
                ),
        )
        Column(
            Modifier
                .align(Alignment.CenterStart)
                // 整块文案上移：轮播缩略图压在右下角，文案居中时下半部分
                // 正好和缩略图行挤在同一条水平线上。上移 34dp 让两者彻底错开。
                .offset(y = (-34).dp)
                .padding(start = 40.dp, end = 40.dp)
                // 文案区收到 52%：给右下角缩略图留出不重叠的空间
                .fillMaxWidth(0.52f),
        ) {
            if (item.badge.isNotBlank()) {
                Badge(item.badge, color = ModaColors.Accent)
                Spacer(Modifier.height(10.dp))
            }
            Text(
                text = item.title,
                // 文字直接压在剧照上，纯色填充遇到亮画面仍然会「糊」。
                // 加一层同色阴影把字从背景里拔出来，这是电视大字号最有效的一招。
                style = TvTitle.copy(
                    fontSize = 38.sp,
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.85f),
                        offset = Offset(0f, 3f),
                        blurRadius = 12f,
                    ),
                ),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val desc = item.desc.ifBlank { item.subtitle }
            if (desc.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = desc,
                    style = TvBody.copy(
                        fontSize = 18.sp,
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.85f),
                            offset = Offset(0f, 2f),
                            blurRadius = 8f,
                        ),
                    ),
                    color = Color.White.copy(alpha = 0.92f),
                    // 大图区只放「钩子」：两行足够交代看点，完整简介留在详情页
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * 单个缩略图：16:9 小图 + 选中高亮。
 * 未选中压一层半透明黑，让「当前是哪一条」在电视上隔着两米也能一眼看出来。
 */
@Composable
private fun HeroThumb(
    item: VideoItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val corner = 8.dp
    Card(
        onClick = onClick,
        modifier = modifier
            .width(HERO_THUMB_WIDTH)
            .height(HERO_THUMB_HEIGHT),
        shape = CardDefaults.shape(shape = RoundedCornerShape(corner)),
        colors = CardDefaults.colors(
            containerColor = ModaColors.Surface,
            contentColor = ModaColors.Text,
            focusedContainerColor = ModaColors.Surface,
            focusedContentColor = ModaColors.Text,
            pressedContainerColor = ModaColors.Surface,
            pressedContentColor = ModaColors.Text,
        ),
        // 聚焦时放大一点：焦点移动时「焦点在哪」比「选中项在哪」更实时
        scale = CardDefaults.scale(scale = 1f, focusedScale = 1.06f, pressedScale = 1f),
        border = CardDefaults.border(
            border = Border.None,
            focusedBorder = focusBorder(3.dp, corner),
        ),
    ) {
        // 竖版缩略图：填满卡片，不做 aspectRatio（尺寸已由外层 width/height 定死）
        Box(Modifier.fillMaxSize()) {
            RemoteImage(
                url = item.cover,
                title = item.title,
                modifier = Modifier.fillMaxSize(),
                corner = 0.dp,
            )
            if (!selected) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
            }
            if (selected) {
                // 选中描边画在内容之上，否则会被图盖住看不见
                Box(Modifier.fillMaxSize().border(3.dp, Color.White, RoundedCornerShape(corner)))
            }
        }
    }
}

/** 顶部横幅（单条）：整块可聚焦，按 OK 进详情 */
@Composable
fun HeroBanner(
    item: VideoItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val corner = 16.dp
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = CardDefaults.shape(shape = RoundedCornerShape(corner)),
        colors = CardDefaults.colors(
            containerColor = ModaColors.Surface,
            contentColor = ModaColors.Text,
            // 横幅反色成白底会盖住海报、也让白字失效，所以聚焦只靠白描边 + 放大
            focusedContainerColor = ModaColors.Surface,
            focusedContentColor = ModaColors.Text,
            pressedContainerColor = ModaColors.Surface,
            pressedContentColor = ModaColors.Text,
        ),
        scale = CardDefaults.scale(scale = 1f, focusedScale = 1.02f, pressedScale = 1f),
        border = CardDefaults.border(
            border = Border.None,
            focusedBorder = focusBorder(4.dp, corner),
        ),
    ) {
        HeroStage(item)
    }
}

/**
 * 首页轮播（v.qq.com 首页同构）：上方大图 + 左侧文案，下方一排缩略图。
 *
 * 三种切换方式共用同一个 index：
 *   1. 确认缩略图  → onClick 切到大图
 *   2. 左右键       → 焦点在缩略图行上移动，onFocusChanged 实时把 index 改成聚焦的那条
 *   3. 自动轮播     → 缩略图行无人聚焦满 8 秒后自己往下走
 * 因为都在改同一个 index，大图与文案永远跟着走，不存在「图变了字没变」的错位。
 */
@Composable
fun HeroCarousel(
    items: List<VideoItem>,
    onClick: (VideoItem) -> Unit,
    modifier: Modifier = Modifier,
    /** 自动切换间隔；8 秒够看清标题与简介，又不会长到像卡住 */
    intervalMs: Long = 8_000L,
    /**
     * 首焦点落点。让它落在缩略图行而不是大图区：
     * 大图区只是一个「确认进详情」的整块，焦点停在那里时左右键无事可做；
     * 缩略图行既能左右扫、又会实时驱动上方大图，作为入口更顺手。
     */
    thumbFocusRequester: FocusRequester? = null,
    /** 轮播真正获得焦点时回调。调用方不能靠 requestFocus() 的返回值判断——节点未上树时它照样返回成功 */
    onFocused: () -> Unit = {},
    /**
     * 最后一张缩略图按右键的去处（首页传第一行的首卡）。
     *
     * 不指定的话，Compose 按几何位置找右邻：缩略图行在屏幕右侧，
     * 右上角工具栏的「设置」离得更近，于是焦点飞到了右上角——用户只想继续往下看电视行。
     */
    rightEdgeFocus: FocusRequester? = null,
    /**
     * 大图区高度。默认沿用 [HERO_STAGE_HEIGHT]；首页 tab 化之后顶部多了常驻的 tab 栏，
     * 只把「主视觉」压矮，缩略图尺寸与整排行为一概不变——那才是用户在操作的东西。
     * 做成参数而不是改常量：详情/其它调用方不该被首页的预算挤到。
     */
    stageHeight: Dp = HERO_STAGE_HEIGHT,
) {
    // 列表变了要回到首条，否则越界下标会让大图空白
    var index by remember(items) { mutableStateOf(0) }
    // 焦点是否真的在缩略图行里（由各张缩略图的 onFocusChanged 上报）。
    // 这是自动轮播的唯一开关：只在用户把焦点停在轮播上时才轮播，
    // 焦点移到下面内容行时完全停住，不碰 index、不滚动、更不抢焦点。
    var thumbsFocused by remember { mutableStateOf(false) }
    // 每次手动操作 +1，用来重置自动轮播的计时
    var userTick by remember { mutableStateOf(0) }
    // 当前已经显示出图的那一条封面：切条时先拿它垫底，避免出现空白帧
    var lastShownCover by remember { mutableStateOf("") }
    // 每张缩略图一个 FocusRequester：自动轮播把 index 往前推时，
    // 焦点要跟着挪到新的那一张，否则会出现「大图换到第 4 条、焦点框还在第 1 条」的错位。
    val thumbRequesters = remember(items) { List(items.size) { FocusRequester() } }
    val thumbListState = rememberLazyListState()
    if (items.isEmpty()) return
    val current = items[index.coerceIn(0, items.lastIndex)]
    val multiple = items.size > 1

    // 自动轮播。
    //
    // key 里**不能**放 index：本效果自己就会改 index，把它列进 key 等于每次翻页都
    // 把自己取消重建。而真正的翻页动作（animateScrollToItem / withFrameNanos）全挂在
    // delay 之后，重组一发生，协程就在下一个挂起点被取消——滚动与 requestFocus 永远执行不到，
    // 表现就是「大图换了，下方缩略图的白框还停在原地」。这就是之前的问题。
    // 现在 index 不进 key，计时循环自己往下走；只有手动操作（userTick）才重启、重置 8 秒。
    LaunchedEffect(multiple, userTick, items.size) {
        if (!multiple) return@LaunchedEffect
        while (true) {
            delay(intervalMs)
            // 只有焦点停在缩略图行里才轮播。
            //
            // 这条规则以前写成「遍历 key 里带 thumbsFocused，聚焦时直接 return」，
            // 结果是：焦点在轮播上 → 协程被取消，状态还停在「有焦点」；
            // 用户把焦点移到下面内容行后，key 虽然变了，但此刻恰好有焦点元素
            // （内容卡片）接手，轮播的 FocusRequester 已经失效，
            // 焦点在切换瞬间掉回工具栏的搜索图标 —— 这就是「移动到别的地方就丢失光标」。
            //
            // 现在：协程只在多项或手动操作时重建，是否轮播由循环体内的实时判断决定；
            // 并且全程不碰焦点，焦点只由用户的方向键决定。轮播只负责换大图与滚动缩略图行。
            // 焦点不在轮播上就什么都不做：不换大图、不滚动、不抢焦点。
            if (!thumbsFocused) continue
            val next = (index + 1) % items.size
            // 先把焦点挪到下一张，再滚动。
            // 顺序反了的话，滚动会先回收掉当前这张（连同挂在上面的焦点），
            // 焦点就被丢到几何最近的可聚焦元素上——也就是工具栏的搜索图标。
            // 相邻两张几乎总在同一屏内，所以这一步通常不用滚动就能成功。
            val req = thumbRequesters.getOrNull(next)
            var moved = false
            if (req != null) {
                for (attempt in 0 until 3) {
                    withFrameNanos { }
                    if (runCatching { req.requestFocus() }.isSuccess) { moved = true; break }
                }
            }
            if (!moved) {
                // 抢不到焦点就这一轮作废：宁可晚 8 秒再翻，
                // 也不能出现「大图换了、白框留在旧的一张」的错位。
                continue
            }
            index = next
            // 焦点已经在新的一张上，此时滚动不会再丢焦点；
            // 只在目标项还没露出来时才动列表。
            val inView = thumbListState.layoutInfo.visibleItemsInfo.any { it.index == next }
            if (!inView) {
                // 以前这一步永远执行不到（协程先被取消），
                // 大图往前走、下面那排始终停在前几张上，
                // 超过可见范围后就整排没有白框——「没显示到对应位置」就是这么来的。
                runCatching { thumbListState.animateScrollToItem(next) }
            }
        }
    }

    // 缩略图叠在大图右下角：横向排在图片内部，所以外层用 Box 而不是 Column。
    // 高度必须显式给定：Box 默认按最大子项撑高，而缩略图行会被 align 到 Box 底部，
    // 高度不定时 align 的参考系就是错的，缩略图会飘到大图中间去。
    // 不要用 height() 卡死外层：缩略图聚焦时会放大并画 3dp 描边，
    // 超出部分会被父布局裁掉——用户看到的就是「光标框只剩一半」。
    // 这里预留一圈 padding 给溢出绘制，内部大图仍按 HERO_STAGE_HEIGHT 定高。
    Box(modifier.fillMaxWidth()) {
        // 大图区：**不可聚焦**。
        // 官网也是这个逻辑：焦点只在下方缩略图之间移动，大图只是显示区。
        // 让它可聚焦会导致左右键在「大图」和「缩略图」两套焦点之间跳，手感很乱。
        Box(
            Modifier
                .fillMaxWidth()
                .height(stageHeight)
                .clip(RoundedCornerShape(14.dp))
                .background(ModaColors.Surface),
        ) {
            // 切换时既不能出现空白帧，也不能让新旧两块同时挂着一个还没图的 HeroStage。
            // 做法：用上一张成功显示的图做「垫底」，新图加载完再覆盖上去。
            // 这样在缩略图之间来回扫时，大图永远是「上一张→新一张」，不会闪成空卡。
            HeroStage(
                item = current,
                fallbackCover = lastShownCover,
                onCoverReady = { cover -> lastShownCover = cover },
            )
        }

        // 单条时不显示缩略图行：一条没什么可选的
        if (multiple) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    // 右下角再让出一点：整排往右下压，贴着大图边缘放
                    .padding(end = 10.dp, bottom = 4.dp)
                    // 宽度 = 4.5 张卡 + 4 段间距 + 两侧余量，全部同源。
                    // 这里的余量是给 LazyRow 的 contentPadding 预留空间用的（见下），
                    // 容器本身不再加 padding——留白必须落在视口**内侧**，否则等于没留。
                    .width(
                        HERO_THUMB_WIDTH * HERO_THUMB_VISIBLE +
                            HERO_THUMB_GAP * (HERO_THUMB_VISIBLE.toInt() - 1) +
                            HERO_THUMB_FOCUS_ROOM * 2,
                    )
                // 不再压任何底色/渐变：那层灰黑蒙版在海报上显出一条脏边，
                // 缩略图本身有圆角与描边，边界已经够清楚。
            ) {
            LazyRow(
                state = thumbListState,
                horizontalArrangement = Arrangement.spacedBy(HERO_THUMB_GAP),
                // 上下余量留在 contentPadding：横向轨道在纵向不滚动，这段不会被吃掉。
                // 横向余量必须写在视口之外（下面 modifier 里的 railScrollRoom），
                // 否则按「左」回到第 0 张时那 8dp 已经被滚掉了，焦点框会贴到容器边上。
                contentPadding = PaddingValues(vertical = HERO_THUMB_FOCUS_ROOM),
                // LazyRow 在 Box 里默认会被撑满，这里必须显式 wrapContent，否则缩略图不可见
                modifier = Modifier
                    .wrapContentSize(Alignment.BottomEnd)
                    // 高度同样要给描边留余量：聚焦放大 + 3dp 描边会超出卡片高度
                    .height(HERO_THUMB_HEIGHT + HERO_THUMB_FOCUS_ROOM * 2)
                    .railScrollRoom(HERO_THUMB_FOCUS_ROOM),
            ) {
                // 全部条目都交给 LazyRow 管理，容器宽度决定露出几张：
                // 4.5 张（4 整张 + 第 5 张只露一半），右端那半张就是「还有更多」的提示。
                items(count = items.size, key = { i -> "hero-thumb-" + items[i].cid }) { i ->
                    val item = items[i]
                    HeroThumb(
                        item = item,
                        // 只有焦点真的停在轮播上时才显示「选中」（白框 + 取消压暗）。
                        // 焦点移走后整排恢复常态：没有选中项，也一眼看得出「这里当前不是活动区」。
                        selected = thumbsFocused && i == index,
                        onClick = {
                            // 直接进详情。
                            //
                            // 之前设计成「第一次切换、第二次才进」，思路来自官网，
                            // 但在遥控器上体验很差：焦点落到某条时那张已经是大图了，
                            // 用户按确认的本意就是「看这个」，再按一次才进等于白按一下。
                            // 而且焦点移动会先改 index，导致这个两级判断经常算错。
                            // 现在：确认 = 直接进详情，切换交给左右键。
                            onClick(item)
                        },
                        // 焦点一落上去就切大图：遥控器左右扫过去时上方实时跟随，
                        // 不用再按一次确认键——这是 v.qq.com 官网的手感
                        modifier = Modifier
                            .then(
                                // 每张都挂自己的 requester：自动轮播要靠它把焦点挪过去。
                                // 第 0 条额外接收外部传入的 thumbFocusRequester，用于首焦点定位。
                                buildList {
                                    thumbRequesters.getOrNull(i)?.let { add(Modifier.focusRequester(it)) }
                                    if (i == 0 && thumbFocusRequester != null) {
                                        add(Modifier.focusRequester(thumbFocusRequester))
                                    }
                                }.reduceOrNull { a, b -> a.then(b) } ?: Modifier,
                            )
                            // 最后一张再按右键：交回调用方指定的表项（首页即第一行首卡）。
                            // 不接管的话 Compose 会按比例找右邻矩形的中心，
                            // 缩略图贴着屏幕右侧，右上角工具栏的「设置」反而更近，焦点就飞上去了。
                            .then(
                                if (i == items.lastIndex && rightEdgeFocus != null) {
                                    Modifier.focusProperties { right = rightEdgeFocus }
                                } else {
                                    Modifier
                                },
                            )
                            // 不要再叠 clickable：HeroThumb 内部已经是 Card(onClick)，
                            // 外层再套一层可点击修饰符会让两者争抢确认键，实测表现为"只切图不进详情"。
                            // 只保留焦点监听（用于驱动大图跟随），点击语义完全交给 Card。
                            .onFocusChanged { state ->
                                // 记录焦点是否停在这一行：自动轮播与选中高亮都以此为准。
                                // hasFocus 覆盖「自己或子孙获得焦点」，这里卡片自己就是叶子，
                                // 失焦时会如实回到 false，所以离开轮播就能立刻停住。
                                thumbsFocused = state.hasFocus
                                if (state.hasFocus) {
                                    onFocused()
                                }
                                if (state.isFocused && index != i) {
                                    index = i
                                    userTick++
                                }
                            },
                    )
                }
            }
            }  // end Box
        }
    }
}

/** 集数 chip：第 N 集 + label，VIP/预告用角标区分 */
@Composable
fun EpisodeChip(
    index: Int,
    label: String,
    isVip: Boolean,
    isTrailer: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** 单集缩略图地址；为空时退回纯文字卡（老片或图床缺图都会走这条路） */
    cover: String = "",
    /** 分集描述（综艺的当期看点）；空串表示这一集没有描述，第二行整行不画 */
    summary: String = "",
) {
    val corner = 10.dp
    // 详情页的选集只要「第 N 集」这行字：
    // 缩略图会把集数条撑到 100+dp 高，一屏只能露出一行，找集反而更慢。
    // 缩略图在播放页的选集浮层里已经有了，详情页重复一遍没有额外信息。
    Card(
        onClick = onClick,
        // 没有描述时卡片里只有「第 N 集」，给足 190dp 会空出一大块，这里让它贴合文字；
        // 有描述时文字需要 190dp 才放得下两行不截断，与改动前一致。
        modifier = modifier.then(
            if (summary.isNotBlank()) Modifier.width(190.dp) else Modifier,
        ),
        shape = CardDefaults.shape(shape = RoundedCornerShape(corner)),
        colors = CardDefaults.colors(
            containerColor = if (selected) AccentDeep else ModaColors.SurfaceHigh,
            contentColor = Color.White,
            focusedContainerColor = if (selected) AccentDeepHi else ModaColors.Focus,
            focusedContentColor = if (selected) Color.White else ModaColors.Bg,
            pressedContainerColor = AccentDeep,
            pressedContentColor = Color.White,
        ),
        // 选集轨道是横向 LazyRow，同样会把子项的放大溢出裁掉（首格/末格的左/右边被切平）
        scale = CardDefaults.scale(scale = 1f, focusedScale = 1f, pressedScale = 1f),
        border = CardDefaults.border(
            border = if (selected) focusBorder(2.dp, corner, ModaColors.AccentSoft) else Border.None,
            focusedBorder = focusBorder(3.dp, corner),
        ),
    ) {
        if (summary.isBlank()) {
            // 只有集号：卡片收到刚好容下文字，集号在框内居中，不再是一条空荡荡的长条
            Box(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                EpisodeIndexRow(index = index, isVip = isVip, isTrailer = isTrailer)
            }
        } else {
            // 有分集描述：第一行集号，第二行描述（最多两行），宽度固定 190dp
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
                ) {
                    EpisodeIndexRow(index = index, isVip = isVip, isTrailer = isTrailer)
                }
                Text(
                    text = summary,
                    style = TvCaption.copy(fontSize = 15.sp),
                    color = contentColor().copy(alpha = 0.72f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                )
            }
        }
    }
}

/** 集号 + VIP/预告角标；两种卡片形态共用，避免同一段排版写两遍 */
@Composable
private fun EpisodeIndexRow(index: Int, isVip: Boolean, isTrailer: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(R.string.core_episode_index, index + 1),
            style = TvBody.copy(fontSize = 17.sp),
            // 未选中聚焦是白底：必须跟内容色，否则烤死的 #F2F3F7 变隐形（1.11:1）
            color = contentColor(),
            maxLines = 1,
        )
        if (isVip) {
            Spacer(Modifier.width(6.dp))
            Badge("VIP", color = Color(0xFFE0A32E))
        }
        if (isTrailer) {
            Spacer(Modifier.width(6.dp))
            Badge(stringResource(R.string.core_badge_trailer), color = Color(0xFF5C6BC0))
        }
    }
}

/**
 * 清晰度 chip。
 * 不可用档位在 Parser.tiers 与 Repo.episodeInfo 就已经被剔除，走不到这里，
 * 因此不再需要灰色禁用态，只有选中/未选中两种外观。
 */
@Composable
fun TierChip(
    tier: Tier,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val corner = 10.dp
    Card(
        onClick = onClick,
        modifier = modifier.width(120.dp),
        shape = CardDefaults.shape(shape = RoundedCornerShape(corner)),
        colors = CardDefaults.colors(
            containerColor = if (selected) AccentDeep else ModaColors.SurfaceHigh,
            contentColor = Color.White,
            focusedContainerColor = ModaColors.Focus,
            focusedContentColor = ModaColors.Bg,
            pressedContainerColor = AccentDeepHi,
            pressedContentColor = Color.White,
        ),
        scale = CardDefaults.scale(scale = 1f, focusedScale = 1.06f, pressedScale = 1f),
        border = CardDefaults.border(
            border = if (selected) focusBorder(2.dp, corner, ModaColors.AccentSoft) else Border.None,
            focusedBorder = focusBorder(3.dp, corner),
        ),
    ) {
        Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
            Text(
                text = tierNameText(tier.display),
                style = TvBody.copy(fontSize = 17.sp),
                color = contentColor(),
                maxLines = 1,
            )
        }
    }
}

/** 搜索结果的图卡（横版，比首页竖版卡更省纵向空间） */
@Composable
fun SearchResultCard(
    item: VideoItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val corner = 12.dp
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = CardDefaults.shape(shape = RoundedCornerShape(corner)),
        colors = CardDefaults.colors(
            containerColor = ModaColors.Surface,
            contentColor = ModaColors.Text,
            focusedContainerColor = ModaColors.SurfaceHigh,
            focusedContentColor = ModaColors.Text,
            pressedContainerColor = AccentDeepHi,
            pressedContentColor = Color.White,
        ),
        scale = CardDefaults.scale(scale = 1f, focusedScale = 1f, pressedScale = 1f),
        border = CardDefaults.border(
            border = Border.None,
            focusedBorder = focusBorder(3.dp, corner),
        ),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RemoteImage(
                url = item.cover,
                title = item.title,
                cid = item.cid,
                modifier = Modifier
                    .width(150.dp)
                    .aspectRatio(3f / 4f),
                corner = 0.dp,
            )
            Column(
                Modifier
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = item.title,
                    style = TvHeading.copy(fontSize = 22.sp),
                    color = contentColor(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = item.subtitle.ifBlank { item.desc }
                if (sub.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = sub,
                        style = TvCaption.copy(fontSize = 15.sp),
                        color = secondaryContentColor(),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}