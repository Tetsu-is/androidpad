package io.github.androidpad

import android.view.MotionEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.random.Random

private val Background = Color(0xFFF3F5F8)
private val Ink = Color(0xFF18212F)
private val Muted = Color(0xFF536175)
private val Accent = Color(0xFF2457BD)
private val Line = Color(0xFFD8DFE8)
private val SparkleYellow = Color(0xFFFFD83D)
private val SparkleGold = Color(0xFFE4A315)
private const val SparkleLifetimeMillis = 340
private const val SparkleIntervalMillis = 30L
private const val MaxSparkleBursts = 24

private data class TrailPoint(val position: Offset, val timeMillis: Long)
private data class Sparkle(val offset: Offset, val radius: Float, val fallDistance: Float)
private data class SparkleBurst(
    val origin: Offset,
    val sparkles: List<Sparkle>,
    val progress: Animatable<Float, AnimationVector1D>,
)

@Composable
fun PadScreen(
    state: PadConnectionState,
    onPrimaryAction: () -> Unit,
    onConnect: (DeviceOption) -> Unit,
    onPadUpdate: (List<PadPoint>, Long) -> Unit,
    onButton: (MouseButton, Boolean) -> Unit,
    onCancel: () -> Unit,
    onOpenGestureSettings: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().background(Background)
            .safeDrawingPadding().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label("AndroidPad", size = 23, bold = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Action("3本指の設定", onOpenGestureSettings)
                if (state.status == ConnectionStatus.Connected) Action("切断", onPrimaryAction)
            }
        }

        if (state.status == ConnectionStatus.Connected) {
            Label(state.connectedName ?: "Macに接続済み", color = Muted)
            TouchPad(
                modifier = Modifier.fillMaxWidth().weight(1f),
                onPadUpdate = onPadUpdate,
                onButton = onButton,
                onCancel = onCancel,
            )
        } else {
            ConnectionControls(state, onPrimaryAction, onConnect)
        }
    }
}

@Composable
private fun ConnectionControls(
    state: PadConnectionState,
    onPrimaryAction: () -> Unit,
    onConnect: (DeviceOption) -> Unit,
) {
    var showOtherDevices by remember(state.status) { mutableStateOf(false) }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            val message = when (state.status) {
                ConnectionStatus.PermissionRequired -> "付近のデバイスへのアクセスを許可してください。"
                ConnectionStatus.BluetoothOff -> "Bluetoothをオンにしてください。"
                ConnectionStatus.Unsupported -> "この端末ではBluetoothを利用できません。"
                ConnectionStatus.Starting -> "Bluetooth HIDを準備しています…"
                ConnectionStatus.Ready -> "初めて使うMacにはペアリングが必要です。"
                ConnectionStatus.Pairing ->
                    "Macの「システム設定 → Bluetooth」で、このAndroid端末の名前を選んでください。"
                ConnectionStatus.Connecting -> "${state.connectedName ?: "Mac"}に接続しています…"
                ConnectionStatus.Connected -> "Macに接続済み"
                ConnectionStatus.Failed -> state.error ?: "接続できませんでした。"
            }
            Label(message)
        }
        val action = when (state.status) {
            ConnectionStatus.PermissionRequired -> "Bluetoothの権限を許可"
            ConnectionStatus.BluetoothOff -> "Bluetoothをオンにする"
            ConnectionStatus.Ready -> "Macとペアリング"
            ConnectionStatus.Failed -> "もう一度試す"
            else -> null
        }
        action?.let { label -> item { Action(label, onPrimaryAction) } }
        if (state.computers.isNotEmpty()) {
            item { Label("ペアリング済みのPC", bold = true) }
            items(state.computers, key = DeviceOption::address) { device ->
                Action("${device.name}に接続") { onConnect(device) }
            }
        }
        if (state.otherDevices.isNotEmpty()) {
            item {
                Action(if (showOtherDevices) "その他の機器を隠す" else "その他の機器を表示") {
                    showOtherDevices = !showOtherDevices
                }
            }
            if (showOtherDevices) {
                items(state.otherDevices, key = DeviceOption::address) { device ->
                    Action("${device.name}に接続") { onConnect(device) }
                }
            }
        }
    }
}

@Composable
private fun Action(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier.heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Accent)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Label(label, color = Color.White, bold = true)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TouchPad(
    modifier: Modifier,
    onPadUpdate: (List<PadPoint>, Long) -> Unit,
    onButton: (MouseButton, Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    val update by rememberUpdatedState(onPadUpdate)
    val buttonAction by rememberUpdatedState(onButton)
    val cancel by rememberUpdatedState(onCancel)
    val view = LocalView.current
    val density = LocalDensity.current
    val buttonPointers = remember { mutableStateMapOf<Int, MouseButton>() }
    val sparkleBursts = remember { mutableStateListOf<SparkleBurst>() }
    val trailPoints = remember { mutableMapOf<Int, TrailPoint>() }
    val animationScope = rememberCoroutineScope()
    val sparkleTop = remember { sparkleHalf(-1.35f) }
    val sparkleBottom = remember { sparkleHalf(1.35f) }
    val trailStep = with(density) { 5.dp.toPx() }
    var padSize by remember { mutableStateOf(IntSize.Zero) }

    fun cancelTouch() {
        buttonPointers.clear()
        trailPoints.clear()
        cancel()
    }

    fun leaveSparkles(pointerId: Int, position: Offset, timeMillis: Long) {
        val previous = trailPoints[pointerId]
        if (previous != null && (timeMillis - previous.timeMillis < SparkleIntervalMillis ||
                (position - previous.position).getDistance() < trailStep)
        ) return
        if (sparkleBursts.size >= MaxSparkleBursts) return

        trailPoints[pointerId] = TrailPoint(position, timeMillis)
        val burst = SparkleBurst(
            origin = position,
            sparkles = with(density) {
                List(4) { index ->
                    val jitter = if (index == 0) Offset.Zero else Offset(
                        (Random.nextFloat() - 0.5f) * 19.dp.toPx(),
                        (Random.nextFloat() - 0.5f) * 15.dp.toPx(),
                    )
                    Sparkle(
                        offset = jitter,
                        radius = (2f + Random.nextFloat() * 2f).dp.toPx(),
                        fallDistance = if (index < 2) 0f else (12f + Random.nextFloat() * 9f).dp.toPx(),
                    )
                }
            },
            progress = Animatable(0f),
        )
        sparkleBursts.add(burst)
        animationScope.launch {
            burst.progress.animateTo(1f, tween(SparkleLifetimeMillis, easing = LinearEasing))
            sparkleBursts.remove(burst)
        }
    }

    fun buttonAt(x: Float, y: Float): MouseButton? {
        val horizontalPadding = with(density) { 12.dp.toPx() }
        val bottomPadding = with(density) { 12.dp.toPx() }
        val gap = with(density) { 8.dp.toPx() }
        val buttonHeight = with(density) { 56.dp.toPx() }
        val leftEdge = horizontalPadding
        val buttonWidth = (padSize.width - horizontalPadding * 2 - gap) / 2f
        val rightStart = leftEdge + buttonWidth + gap
        val top = padSize.height - bottomPadding - buttonHeight
        if (buttonWidth <= 0f || x < leftEdge || x >= padSize.width - horizontalPadding ||
            y < top || y >= padSize.height - bottomPadding
        ) {
            return null
        }
        return when {
            x < leftEdge + buttonWidth -> MouseButton.Left
            x >= rightStart -> MouseButton.Right
            else -> null
        }
    }

    DisposableEffect(Unit) {
        onDispose { cancelTouch() }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFFE7ECF3))
            .border(1.dp, Line, RoundedCornerShape(20.dp))
            .onSizeChanged { padSize = it }
            .pointerInteropFilter { event ->
                val action = event.actionMasked
                val index = event.actionIndex
                if (action == MotionEvent.ACTION_DOWN) {
                    view.requestUnbufferedDispatch(event)
                    if (buttonPointers.isNotEmpty()) cancelTouch()
                    trailPoints.clear()
                    update(emptyList(), event.eventTime)
                }
                if (action == MotionEvent.ACTION_CANCEL) {
                    cancelTouch()
                    return@pointerInteropFilter true
                }

                if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
                    val pointerId = event.getPointerId(index)
                    val position = Offset(event.getX(index), event.getY(index))
                    val button = buttonAt(position.x, position.y)
                    if (button != null) {
                        val alreadyHeld = buttonPointers.containsValue(button)
                        buttonPointers[pointerId] = button
                        if (!alreadyHeld) buttonAction(button, true)
                    }
                }

                val allPoints = (0 until event.pointerCount).map { pointer ->
                    PadPoint(
                        event.getPointerId(pointer).toLong(),
                        event.getX(pointer),
                        event.getY(pointer),
                    )
                }.filterNot { it.id.toInt() in buttonPointers }
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
                    update(allPoints, event.eventTime)
                    val liftedId = event.getPointerId(index).toLong()
                    val liftedButton = buttonPointers.remove(liftedId.toInt())
                    if (liftedButton == null) {
                        update(allPoints.filterNot { it.id == liftedId }, event.eventTime)
                    } else if (buttonPointers.values.none { it == liftedButton }) {
                        buttonAction(liftedButton, false)
                    }
                } else {
                    update(allPoints, event.eventTime)
                }
                when (action) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN ->
                        leaveSparkles(event.getPointerId(index), Offset(event.getX(index), event.getY(index)), event.eventTime)
                    MotionEvent.ACTION_MOVE -> for (pointer in 0 until event.pointerCount) {
                        leaveSparkles(
                            event.getPointerId(pointer),
                            Offset(event.getX(pointer), event.getY(pointer)),
                            event.eventTime,
                        )
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP ->
                        trailPoints.remove(event.getPointerId(index))
                }
                true
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Label("1本指で移動 · 2本指でスクロール", color = Muted)
                Label("1本指タップで左クリック · 2本指タップで右クリック", color = Muted)
            }
            Row(
                modifier = Modifier.align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ClickZone(
                    label = "左クリック",
                    description = "左クリックボタン",
                    modifier = Modifier.weight(1f),
                    pressed = buttonPointers.containsValue(MouseButton.Left),
                    onClick = { clickZone(MouseButton.Left, buttonPointers, buttonAction) },
                )
                ClickZone(
                    label = "右クリック",
                    description = "右クリックボタン",
                    modifier = Modifier.weight(1f),
                    pressed = buttonPointers.containsValue(MouseButton.Right),
                    onClick = { clickZone(MouseButton.Right, buttonPointers, buttonAction) },
                )
            }
            Canvas(Modifier.matchParentSize()) {
                sparkleBursts.forEach { burst ->
                    val progress = burst.progress.value
                    val alpha = 1f - progress
                    burst.sparkles.forEach { sparkle ->
                        val position = burst.origin + sparkle.offset +
                            Offset(0f, sparkle.fallDistance * progress * progress)
                        val radius = sparkle.radius * (1f - 0.28f * progress)
                        translate(position.x, position.y) {
                            scale(radius, radius, pivot = Offset.Zero) {
                                drawPath(sparkleTop, SparkleYellow, alpha = alpha)
                                drawPath(sparkleBottom, SparkleGold, alpha = alpha)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun sparkleHalf(height: Float): Path = Path().apply {
    moveTo(-1f, 0f)
    lineTo(0f, height)
    lineTo(1f, 0f)
    close()
}

@Composable
private fun ClickZone(
    label: String,
    description: String,
    modifier: Modifier = Modifier,
    pressed: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier.heightIn(min = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (pressed) Color(0xFFDCE7FE) else Color.White)
            .border(1.dp, Line, RoundedCornerShape(12.dp))
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = description
                onClick(label = "押す") {
                    onClick()
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Label(label, color = Ink, bold = true)
    }
}

private fun clickZone(
    button: MouseButton,
    buttonPointers: Map<Int, MouseButton>,
    onButton: (MouseButton, Boolean) -> Unit,
) {
    if (buttonPointers.containsValue(button)) return
    onButton(button, true)
    onButton(button, false)
}

@Composable
private fun Label(text: String, size: Int = 15, color: Color = Ink, bold: Boolean = false) {
    BasicText(
        text = text,
        style = TextStyle(
            color = color,
            fontSize = size.sp,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        ),
    )
}
