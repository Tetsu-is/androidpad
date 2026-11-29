package io.github.androidpad

import android.content.res.Configuration
import android.os.Build
import android.view.MotionEvent
import android.view.RoundedCorner
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val connected = state.status == ConnectionStatus.Connected
    val host = state.connectedName ?: "Connected to Mac"
    val spacing = if (landscape) 8.dp else 12.dp
    val headerButtonHeight = if (landscape) 42.dp else 48.dp
    val background = Modifier.fillMaxSize().background(AndroidPadPalette.Panel)
    if (connected) {
        val safeDrawing = WindowInsets.safeDrawing
        val insets = safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
            .union(WindowInsets.tappableElement.only(WindowInsetsSides.Bottom))
            .union(WindowInsets(left = 12.dp, right = 12.dp, bottom = 12.dp))
            .union(
                if (landscape) landscapeStatusBarInsets()
                else portraitBottomCornerInsets(LocalContext.current.getSystemService(WindowManager::class.java))
            )
        BoxWithConstraints(background.windowInsetsPadding(insets).padding(top = spacing)) {
            var expanded by remember(host, landscape) { mutableStateOf(false) }
            val collapsedWidth = minOf(if (landscape) 45.dp else 32.dp, maxWidth)
            val notchWidth by animateDpAsState(
                if (expanded) minOf(collapsedWidth + 164.dp, maxWidth) else collapsedWidth,
                animationSpec = tween(durationMillis = 180),
                label = "Connection notch width",
            )
            BackHandler(enabled = expanded) { expanded = false }
            TouchPad(
                modifier = Modifier.fillMaxSize(),
                landscape = landscape,
                shape = TouchPadShape(notchWidth),
                onPadTouch = { expanded = false },
                onPadUpdate = onPadUpdate,
                onButton = onButton,
                onCancel = onCancel,
            )
            ConnectionNotch(
                host = host,
                width = notchWidth,
                toggleWidth = collapsedWidth,
                expanded = expanded,
                onToggle = { expanded = !expanded },
                onDisconnect = onPrimaryAction,
            )
        }
        return
    }

    Column(
        modifier = background.safeDrawingPadding().padding(top = spacing),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label("AndroidPad", size = 23, bold = true)
            Action("Gestures", headerButtonHeight, onClick = onOpenGestureSettings)
        }
        ConnectionControls(state, onPrimaryAction, onConnect)
    }
}

@Composable
private fun landscapeStatusBarInsets(): WindowInsets {
    val cutout = WindowInsets.displayCutout
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    return with(density) {
        WindowInsets(
            left = maxOf(31.dp, cutout.getLeft(density, direction).toDp() + 9.dp),
            right = maxOf(31.dp, cutout.getRight(density, direction).toDp() + 9.dp),
        )
    }
}

private fun portraitBottomCornerInsets(windowManager: WindowManager?): WindowInsets {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || windowManager == null) return WindowInsets()
    val metrics = windowManager.currentWindowMetrics
    val left = metrics.windowInsets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)
    val right = metrics.windowInsets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT)
    val height = metrics.bounds.height()
    val curveStart = minOf(left?.center?.y ?: height, right?.center?.y ?: height)
    return WindowInsets(bottom = (height - curveStart).coerceAtLeast(0))
}

@Composable
private fun ConnectionControls(
    state: PadConnectionState,
    onPrimaryAction: () -> Unit,
    onConnect: (DeviceOption) -> Unit,
) {
    var showOtherDevices by remember(state.status) { mutableStateOf(false) }
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            val message = when (state.status) {
                ConnectionStatus.PermissionRequired -> "Allow nearby device access."
                ConnectionStatus.BluetoothOff -> "Turn on Bluetooth."
                ConnectionStatus.Unsupported -> "Bluetooth is unavailable on this device."
                ConnectionStatus.Starting -> "Starting Bluetooth…"
                ConnectionStatus.Ready -> "Connect to your Mac."
                ConnectionStatus.Pairing ->
                    "On your Mac, open System Settings → Bluetooth and select this device."
                ConnectionStatus.Connecting -> "Connecting to ${state.connectedName ?: "Mac"}…"
                ConnectionStatus.Connected -> "Connected to Mac"
                ConnectionStatus.Failed -> state.error ?: "Could not connect."
            }
            Label(message, color = AndroidPadPalette.Muted)
        }
        val action = when (state.status) {
            ConnectionStatus.PermissionRequired -> "Allow Bluetooth"
            ConnectionStatus.BluetoothOff -> "Turn on Bluetooth"
            ConnectionStatus.Failed -> "Try again"
            else -> null
        }
        action?.let { label -> item { Action(label, onClick = onPrimaryAction) } }
        if (state.computers.isNotEmpty()) {
            if (state.computers.size > 1) {
                item { Label("Paired computers", color = AndroidPadPalette.Muted, bold = true) }
            }
            items(state.computers, key = DeviceOption::address) { device ->
                Action("Connect to ${device.name}") { onConnect(device) }
            }
        }
        if (state.status == ConnectionStatus.Ready) {
            item { Action("Pair with Mac", secondary = state.computers.isNotEmpty(), onClick = onPrimaryAction) }
        }
        if (state.otherDevices.isNotEmpty()) {
            item {
                Action(if (showOtherDevices) "Hide other devices" else "Show other devices", secondary = true) {
                    showOtherDevices = !showOtherDevices
                }
            }
            if (showOtherDevices) {
                items(state.otherDevices, key = DeviceOption::address) { device ->
                    Action("Connect to ${device.name}") { onConnect(device) }
                }
            }
        }
    }
}

@Composable
private fun Action(label: String, minHeight: Dp = 48.dp, secondary: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = Modifier.heightIn(min = minHeight).padButtonSurface(shape, pressed)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Label(label, color = if (secondary) AndroidPadPalette.Text else AndroidPadPalette.Accent, bold = true)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TouchPad(
    modifier: Modifier,
    landscape: Boolean,
    shape: Shape,
    onPadTouch: () -> Unit,
    onPadUpdate: (List<PadPoint>, Long) -> Unit,
    onButton: (MouseButton, Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    val update by rememberUpdatedState(onPadUpdate)
    val buttonAction by rememberUpdatedState(onButton)
    val cancel by rememberUpdatedState(onCancel)
    val padTouch by rememberUpdatedState(onPadTouch)
    val view = LocalView.current
    val buttonPointers = remember { mutableStateMapOf<Int, MouseButton>() }
    val buttonBounds = remember { mutableMapOf<MouseButton, Rect>() }
    val rainbowTrail = rememberRainbowTrail()
    val touchLensGrid = rememberTouchLensGrid()
    var padOrigin by remember { mutableStateOf(Offset.Zero) }

    fun cancelTouch() {
        buttonPointers.clear()
        rainbowTrail.hideAllPointers()
        touchLensGrid.clear()
        cancel()
    }

    DisposableEffect(landscape) {
        onDispose { cancelTouch() }
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(AndroidPadPalette.Pad)
            .recessedSurface(RoundedCornerShape(20.dp))
            .border(1.dp, AndroidPadPalette.Line, shape)
            .onGloballyPositioned { padOrigin = it.positionInRoot() }
            .pointerInteropFilter { event ->
                val action = event.actionMasked
                val index = event.actionIndex
                if (action == MotionEvent.ACTION_DOWN) {
                    padTouch()
                    view.requestUnbufferedDispatch(event)
                    if (buttonPointers.isNotEmpty()) cancelTouch()
                    rainbowTrail.hideAllPointers()
                    update(emptyList(), event.eventTime)
                }
                if (action == MotionEvent.ACTION_CANCEL) {
                    cancelTouch()
                    return@pointerInteropFilter true
                }

                if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
                    val pointerId = event.getPointerId(index)
                    val position = Offset(event.getX(index), event.getY(index))
                    val rootPosition = position + padOrigin
                    val button = buttonBounds.entries.firstOrNull { rootPosition in it.value }?.key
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
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                        val id = event.getPointerId(index)
                        val position = Offset(event.getX(index), event.getY(index))
                        touchLensGrid.start(id, position, event.eventTime)
                        rainbowTrail.emit(id, position)
                    }
                    MotionEvent.ACTION_MOVE -> for (pointer in 0 until event.pointerCount) {
                        val id = event.getPointerId(pointer)
                        val position = Offset(event.getX(pointer), event.getY(pointer))
                        touchLensGrid.move(id, position, event.eventTime)
                        rainbowTrail.emit(id, position)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                        val id = event.getPointerId(index)
                        touchLensGrid.end(id, Offset(event.getX(index), event.getY(index)), event.eventTime)
                        rainbowTrail.hidePointer(id)
                    }
                }
                true
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.fillMaxSize()) {
            TouchLensGridOverlay(touchLensGrid, Modifier.matchParentSize())
            Column(
                modifier = Modifier.align(Alignment.Center),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Label("One finger: move or tap for Left", color = AndroidPadPalette.Muted)
                Label("Two fingers: scroll or tap for Right", color = AndroidPadPalette.Muted)
            }
            Row(
                modifier = Modifier.align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                horizontalArrangement = if (landscape) Arrangement.SpaceBetween else Arrangement.spacedBy(8.dp),
            ) {
                val zoneSizing = if (landscape) {
                    Modifier.weight(1f, fill = false).widthIn(max = 156.dp).fillMaxWidth()
                } else {
                    Modifier.weight(1f)
                }
                ClickZone(
                    label = "Left",
                    description = "Left mouse button",
                    modifier = zoneSizing.onGloballyPositioned {
                        buttonBounds[MouseButton.Left] = it.boundsInRoot()
                    },
                    pressed = buttonPointers.containsValue(MouseButton.Left),
                    onClick = { clickZone(MouseButton.Left, buttonPointers, buttonAction) },
                )
                ClickZone(
                    label = "Right",
                    description = "Right mouse button",
                    modifier = zoneSizing.onGloballyPositioned {
                        buttonBounds[MouseButton.Right] = it.boundsInRoot()
                    },
                    pressed = buttonPointers.containsValue(MouseButton.Right),
                    onClick = { clickZone(MouseButton.Right, buttonPointers, buttonAction) },
                )
            }
            RainbowTrailOverlay(rainbowTrail, Modifier.matchParentSize())
        }
    }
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
        modifier = modifier.heightIn(min = 56.dp).padButtonSurface(RoundedCornerShape(12.dp), pressed)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = description
                onClick(label = "Click") {
                    onClick()
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Label(label, color = AndroidPadPalette.Text, bold = true)
    }
}

private fun Modifier.padButtonSurface(shape: Shape, pressed: Boolean): Modifier {
    val shadow = if (pressed) Modifier.recessedSurface(shape) else Modifier.raisedSurface(shape)
    val surface = Modifier.clip(shape)
        .background(if (pressed) AndroidPadPalette.Pressed else AndroidPadPalette.Surface)
        .border(1.dp, if (pressed) AndroidPadPalette.Accent else AndroidPadPalette.Line, shape)
    return then(if (pressed) surface.then(shadow) else shadow.then(surface))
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
internal fun Label(
    text: String,
    size: Int = 15,
    color: Color = AndroidPadPalette.Text,
    bold: Boolean = false,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
) {
    BasicText(
        text = text,
        modifier = modifier,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            color = color,
            fontSize = size.sp,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        ),
    )
}
