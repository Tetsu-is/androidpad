package io.github.androidpad

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.ViewConfiguration
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.edit

class MainActivity : ComponentActivity() {
    private var state by mutableStateOf(PadConnectionState(ConnectionStatus.Starting))
    private var gestureAssignments by mutableStateOf<Map<SwipeDirection, KeyChord>>(emptyMap())
    private var started = false
    private lateinit var connection: HidConnection
    private lateinit var cursorMotion: CursorMotion
    private lateinit var gestures: GestureInterpreter

    private val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
    } else {
        emptyArray()
    }

    private val permissionRequest =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (started) connection.refresh()
        }

    private val enableRequest =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (started) connection.refresh()
        }

    private val discoverableRequest =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            connection.discoveryResult(result.resultCode.coerceAtLeast(0))
        }

    private val bluetoothChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> connection.refresh()
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> connection.bondsChanged()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadGestureAssignments()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        connection = HidConnection(this, ::hasPermissions) { if (started) showState(it) }
        val pointerHandler = Handler.createAsync(Looper.getMainLooper())
        cursorMotion = CursorMotion(
            density = resources.displayMetrics.density,
            uptimeMillis = SystemClock::uptimeMillis,
            postAtTime = { callback, at -> pointerHandler.postAtTime(callback, at) },
            removeCallback = pointerHandler::removeCallbacks,
            emit = connection::send,
        )
        gestures = GestureInterpreter(
            touchSlop = ViewConfiguration.get(this).scaledTouchSlop.toFloat(),
            tapTimeoutMillis = 230L,
            emit = cursorMotion::submit,
            onMotionEnd = cursorMotion::endMotion,
            threeFingerSwipeSlop = THREE_FINGER_SWIPE_DP * resources.displayMetrics.density,
            shortcutFor = { gestureAssignments[it] },
            onTap = ::tapHaptic,
        )
        setContent {
            var editingGestures by rememberSaveable { mutableStateOf(false) }
            if (editingGestures) {
                GestureSettings(
                    assignments = gestureAssignments,
                    onChange = ::saveGestureAssignment,
                    onClose = { editingGestures = false },
                )
            } else {
                PadScreen(
                    state = state,
                    onPrimaryAction = ::primaryAction,
                    onConnect = connection::connect,
                    onPadUpdate = gestures::update,
                    onButton = gestures::button,
                    onCancel = ::cancelGestures,
                    onOpenGestureSettings = { editingGestures = true },
                )
            }
        }
    }

    private fun tapHaptic(button: MouseButton) {
        window.decorView.performHapticFeedback(
            when (button) {
                MouseButton.Left -> HapticFeedbackConstants.KEYBOARD_TAP
                MouseButton.Right -> HapticFeedbackConstants.CONTEXT_CLICK
            },
        )
    }

    override fun onStart() {
        super.onStart()
        started = true
        ContextCompat.registerReceiver(
            this,
            bluetoothChanges,
            IntentFilter().apply {
                addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
                addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            },
            ContextCompat.RECEIVER_EXPORTED,
        )
        connection.refresh()
    }

    override fun onResume() {
        super.onResume()
        if (state.status == ConnectionStatus.PermissionRequired ||
            state.status == ConnectionStatus.BluetoothOff
        ) {
            connection.refresh()
        }
    }

    override fun onPause() {
        cancelGestures()
        super.onPause()
    }

    override fun onStop() {
        started = false
        unregisterReceiver(bluetoothChanges)
        connection.close()
        showState(PadConnectionState(ConnectionStatus.Starting))
        super.onStop()
    }

    override fun onDestroy() {
        connection.shutdown()
        super.onDestroy()
    }

    private fun hasPermissions() = permissions.all {
        checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

    private fun loadGestureAssignments() {
        val preferences = getPreferences(MODE_PRIVATE)
        gestureAssignments = SwipeDirection.entries.mapNotNull { direction ->
            val stored = preferences.getString(gesturePreferenceKey(direction), null) ?: return@mapNotNull null
            val key = GestureKey.entries.find { it.name == stored.substringBefore(':') } ?: return@mapNotNull null
            val modifierMask = stored.substringAfter(':', "0").toIntOrNull() ?: return@mapNotNull null
            if (modifierMask !in 0..15) return@mapNotNull null
            direction to KeyChord(key, modifierMask)
        }.toMap()
    }

    private fun saveGestureAssignment(direction: SwipeDirection, chord: KeyChord?) {
        val preference = gesturePreferenceKey(direction)
        getPreferences(MODE_PRIVATE).edit {
            if (chord == null) remove(preference)
            else putString(preference, "${chord.key.name}:${chord.modifierMask}")
        }
        gestureAssignments = if (chord == null) gestureAssignments - direction
        else gestureAssignments + (direction to chord)
    }

    private fun gesturePreferenceKey(direction: SwipeDirection) = "three_finger_swipe_${direction.name}"

    private fun cancelGestures() {
        cursorMotion.cancel()
        connection.discardMotion()
        gestures.cancel()
    }

    private fun showState(next: PadConnectionState) {
        if (state.status == ConnectionStatus.Connected && next.status != ConnectionStatus.Connected) {
            cursorMotion.cancel()
        }
        state = next
        if (next.status == ConnectionStatus.Connected) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    @SuppressLint("MissingPermission")
    private fun primaryAction() {
        when (state.status) {
            ConnectionStatus.PermissionRequired -> requestBluetoothPermissions()
            ConnectionStatus.BluetoothOff ->
                enableRequest.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            ConnectionStatus.Ready -> {
                connection.discoveryResult(DISCOVERABLE_SECONDS)
                discoverableRequest.launch(
                    Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                        .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, DISCOVERABLE_SECONDS),
                )
            }
            ConnectionStatus.Failed -> connection.refresh()
            ConnectionStatus.Connected -> connection.disconnect()
            else -> Unit
        }
    }

    private fun requestBluetoothPermissions() {
        val preferences = getPreferences(MODE_PRIVATE)
        val missing = permissions.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) {
            connection.refresh()
        } else if (preferences.getBoolean("requested_bluetooth", false) &&
            missing.none(::shouldShowRequestPermissionRationale)
        ) {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
            )
        } else {
            preferences.edit { putBoolean("requested_bluetooth", true) }
            permissionRequest.launch(missing.toTypedArray())
        }
    }

    private companion object {
        const val DISCOVERABLE_SECONDS = 120
    }
}
