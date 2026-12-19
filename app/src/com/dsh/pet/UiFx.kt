package com.dsh.pet

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Stable
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

/**
 * B 档动效的小工具：按压缩放、列表入场错峰、玻璃弹窗与玻璃轻提示。
 * 全部用 Compose 自带动画 API，不加依赖。
 */

/** 自然的加减速曲线：入慢出快到停，Material 的 emphasized 手感，不用机械的线性。 */
internal val EaseDecel = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
internal val EaseAccel = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
internal val EaseStandard = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** 按压缩放：按下缩到 [pressedScale]，松手弹回。配套 clickable 要传同一个 interaction。 */
@Composable
internal fun rememberPressScale(
    interaction: MutableInteractionSource,
    pressedScale: Float = 0.96f
): Float {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
        label = "pressScale"
    )
    return scale
}

/** 记录哪些索引已经播过入场动画，滚动回收复用时不再反复淡入闪一下。 */
@Stable
internal class StaggerState {
    internal val played = HashSet<Int>()
}

@Composable
internal fun rememberStaggerState(): StaggerState = remember { StaggerState() }

/**
 * 列表条目入场：前 [STAGGER_MAX] 个条目按索引错峰（每项 28ms）淡入并轻微上移 6dp。
 * 每个索引在本页生命周期里只播一次；滚动回来直接显示，不闪。
 */
@Composable
internal fun StaggerIn(
    index: Int,
    state: StaggerState,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val shouldPlay = index in 0 until STAGGER_MAX && state.played.add(index)
    val progress = remember(index) { Animatable(if (shouldPlay) 0f else 1f) }
    LaunchedEffect(index) {
        if (shouldPlay) {
            val d = index.coerceAtLeast(0) * STAGGER_STEP
            if (d > 0L) delay(d)
            progress.animateTo(1f, tween(durationMillis = 260, easing = EaseDecel))
        } else if (progress.value < 1f) {
            progress.snapTo(1f)
        }
    }
    Box(
        modifier.graphicsLayer {
            alpha = progress.value
            translationY = (1f - progress.value) * 6.dp.toPx()
        }
    ) {
        content()
    }
}

private const val STAGGER_MAX = 8
private const val STAGGER_STEP = 28L

/** 全局轻提示：UI 线程里替换掉系统 Toast，走玻璃浮条（加在页面根 Box 里显示）。 */
internal object GlassToast {
    private val messageState = mutableStateOf<String?>(null)
    private val seqState = mutableStateOf(0)
    private val longState = mutableStateOf(false)

    val message: String? get() = messageState.value
    val seq: Int get() = seqState.value
    val long: Boolean get() = longState.value

    fun show(ctx: Context, text: String, long: Boolean = false) {
        val run = {
            messageState.value = text
            longState.value = long
            seqState.value = seqState.value + 1
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            run()
        } else {
            Handler(Looper.getMainLooper()).post(run)
        }
    }
}

/** 玻璃轻提示宿主：放在页面根 Box 的最后，用 Modifier.align 对齐到底部。 */
@Composable
internal fun GlassToastHost(modifier: Modifier = Modifier) {
    val msg = GlassToast.message
    val seq = GlassToast.seq
    val long = GlassToast.long
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(seq) {
        if (seq == 0 || msg == null) return@LaunchedEffect
        visible = true
        delay(if (long) 3000L else 1800L)
        visible = false
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(180, easing = EaseDecel)) +
                slideInVertically(tween(240, easing = EaseDecel)) { it / 3 } +
                scaleIn(initialScale = 0.96f, animationSpec = tween(220, easing = EaseDecel)),
            exit = fadeOut(tween(140, easing = EaseAccel)) +
                slideOutVertically(tween(160, easing = EaseAccel)) { it / 4 }
        ) {
            val shape = RoundedCornerShape(FieldCorner)
            Box(
                Modifier
                    .padding(horizontal = 24.dp)
                    .clip(shape)
                    .background(if (GlassMode) GlassTintBase.copy(alpha = 0.86f) else CardTint)
                    .border(1.dp, CardBorder, shape)
                    .padding(horizontal = 18.dp, vertical = 12.dp)
            ) {
                Text(msg ?: "", color = TextColor, fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
    }
}

/**
 * 玻璃弹窗：替代系统 AlertDialog，和卡片共用圆角、底色、描边、字色。
 * Dialog 是独立窗口，不接 Haze 采样，按钮走实心主题色，保证看得清。
 */
@Composable
internal fun GlassDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmText: String? = null,
    onConfirm: (() -> Unit)? = null,
    dismissText: String? = "取消",
    content: @Composable ColumnScope.() -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { visible = true }
    fun close(after: () -> Unit) {
        if (!visible) return
        visible = false
        scope.launch {
            delay(130)
            after()
        }
    }
    Dialog(
        onDismissRequest = { close(onDismiss) },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            val shape = RoundedCornerShape(CardCorner)
            val scale by animateFloatAsState(
                targetValue = if (visible) 1f else 0.94f,
                animationSpec = tween(200, easing = if (visible) EaseDecel else EaseAccel),
                label = "dialogScale"
            )
            val alpha by animateFloatAsState(
                targetValue = if (visible) 1f else 0f,
                animationSpec = tween(if (visible) 200 else 130, easing = if (visible) EaseDecel else EaseAccel),
                label = "dialogAlpha"
            )
            CompositionLocalProvider(LocalHaze provides null) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .widthIn(max = 480.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            this.alpha = alpha
                        }
                        .clip(shape)
                        .background(if (GlassMode) GlassTintBase.copy(alpha = 0.9f) else CardTint)
                        .border(1.dp, CardBorder, shape)
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(title, color = TextColor, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    content()
                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (dismissText != null) {
                            GhostButton(dismissText, Modifier.weight(1f)) { close(onDismiss) }
                        }
                        if (onConfirm != null && confirmText != null) {
                            ActionButton(confirmText, Modifier.weight(1f)) { close(onConfirm) }
                        }
                    }
                }
            }
        }
    }
}
