package io.github.androidpad

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger

enum class ConnectionStatus {
    PermissionRequired, BluetoothOff, Unsupported, Starting, Ready, Pairing, Connecting, Connected, Failed,
}

data class DeviceOption(val address: String, val name: String)

data class PadConnectionState(
    val status: ConnectionStatus,
    val computers: List<DeviceOption> = emptyList(),
    val otherDevices: List<DeviceOption> = emptyList(),
    val connectedName: String? = null,
    val error: String? = null,
)

@SuppressLint("MissingPermission")
internal class HidConnection(
    context: Context,
    private val hasPermissions: () -> Boolean,
    private val onState: (PadConnectionState) -> Unit,
) {
    private val context = context.applicationContext
    private val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val main = Handler(Looper.getMainLooper())
    private val worker = HandlerThread("AndroidPad HID").apply { start() }
    private val handler = Handler(worker.looper)
    private val executor = Executor { handler.post(it) }
    private val reports = MouseReports()
    private val keyboardReports = KeyboardReports()
    private val output = HidOutput(
        uptimeMillis = SystemClock::uptimeMillis,
        postAtTime = { callback, at -> handler.postAtTime(callback, at) },
        removeCallback = handler::removeCallbacks,
        send = ::sendInput,
    )
    private val lifecycle = AtomicInteger()
    private var publicationEpoch = 0
    private var generation = 0
    private var profile: BluetoothHidDevice? = null
    private var requestingProfile = false
    private var registered = false
    private var host: BluetoothDevice? = null
    private var selectedAddress: String? = null
    private var disconnecting = false
    private var bootMode = false
    private var pairingUntil = 0L
    private var timeout: Runnable? = null
    private val finishPairing = Runnable { updateDiscovery(0) }

    fun refresh() {
        val epoch = lifecycle.get()
        handler.post {
            if (epoch == lifecycle.get()) {
                publicationEpoch = epoch
                withPermissions(::refreshConnection)
            }
        }
    }

    private fun refreshConnection() {
        val bluetooth = adapter
        when {
            bluetooth == null -> {
                closeConnection()
                show(ConnectionStatus.Unsupported)
            }
            !bluetooth.isEnabled -> {
                closeConnection()
                show(ConnectionStatus.BluetoothOff)
            }
            registered -> {
                if (host == null && selectedAddress == null && !disconnecting) showAvailableDevices()
            }
            !requestingProfile -> open(bluetooth)
        }
    }

    private fun open(bluetooth: BluetoothAdapter) {
        val session = ++generation
        requestingProfile = true
        show(ConnectionStatus.Starting)
        armTimeout("Bluetooth startup timed out.")
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profileId: Int, proxy: BluetoothProfile) {
                val accepted = handler.post {
                    if (session != generation) {
                        bluetooth.closeProfileProxy(profileId, proxy)
                        return@post
                    }
                    val hid = proxy as BluetoothHidDevice
                    profile = hid
                    withPermissions {
                        val sdp = BluetoothHidDeviceAppSdpSettings(
                            "AndroidPad",
                            "Bluetooth Keyboard and Mouse",
                            "AndroidPad",
                            BluetoothHidDevice.SUBCLASS1_COMBO,
                            MouseReports.descriptor + KeyboardReports.descriptor,
                        )
                        if (!hid.registerApp(sdp, null, null, executor, callback(session))) {
                            fail("Could not register Bluetooth on this device.")
                        }
                    }
                }
                if (!accepted) bluetooth.closeProfileProxy(profileId, proxy)
            }

            override fun onServiceDisconnected(profileId: Int) {
                handler.post {
                    if (session == generation) fail("Bluetooth disconnected.")
                }
            }
        }
        if (!bluetooth.getProfileProxy(context, listener, BluetoothProfile.HID_DEVICE)) {
            fail("Could not start Bluetooth on this device.")
        }
    }

    fun discoveryResult(durationSeconds: Int) {
        handler.post { updateDiscovery(durationSeconds) }
    }

    private fun updateDiscovery(durationSeconds: Int): Unit = withPermissions {
        handler.removeCallbacks(finishPairing)
        pairingUntil = if (durationSeconds > 0) {
            val duration = durationSeconds * 1_000L
            handler.postDelayed(finishPairing, duration)
            SystemClock.elapsedRealtime() + duration
        } else {
            0L
        }
        if (registered && host == null && selectedAddress == null && !disconnecting) {
            showAvailableDevices()
        }
    }

    fun bondsChanged() = enqueue {
        if (registered && host == null && selectedAddress == null && !disconnecting) showAvailableDevices()
    }

    fun connect(option: DeviceOption) = enqueue {
        val hid = profile ?: return@enqueue
        if (!registered || host != null || selectedAddress != null || disconnecting) return@enqueue
        val device = adapter?.bondedDevices?.firstOrNull { it.address == option.address }
        if (device == null) {
            showAvailableDevices()
            return@enqueue
        }
        selectedAddress = device.address
        show(ConnectionStatus.Connecting, device.name ?: option.name)
        armTimeout("Connection to Mac timed out.")
        if (!hid.connect(device)) fail("Could not connect to Mac.")
    }

    fun disconnect() = enqueue {
        val device = host ?: return@enqueue
        val hid = profile ?: return@enqueue
        output.reset(active = false)
        sendTo(hid, device, reports.reset(bootMode))
        if (!bootMode) sendReport(hid, device, KeyboardReports.REPORT_ID, keyboardReports.neutral())
        host = null
        selectedAddress = device.address
        disconnecting = true
        show(ConnectionStatus.Starting)
        armTimeout("Disconnect timed out.")
        if (!hid.disconnect(device)) fail("Could not disconnect from Mac.")
    }

    fun send(input: MouseInput) = output.submit(input)

    fun discardMotion() = output.discardMotion()

    private fun sendInput(input: MouseInput) = withPermissions {
        val device = host ?: return@withPermissions
        val hid = profile ?: return@withPermissions
        if (input is MouseInput.Shortcut) {
            if (bootMode) return@withPermissions
            val pressed = sendReport(hid, device, KeyboardReports.REPORT_ID, keyboardReports.encode(input.chord))
            val released = sendReport(hid, device, KeyboardReports.REPORT_ID, keyboardReports.neutral())
            if (!pressed || !released) {
                fail("Could not send input. Reconnect to Mac.")
            }
            return@withPermissions
        }
        val packets = reports.encode(input, bootMode)
        if (packets.any { !sendTo(hid, device, it) }) {
            fail("Could not send input. Reconnect to Mac.")
        }
    }

    fun close() {
        lifecycle.incrementAndGet()
        output.discardMotion()
        handler.post(::closeConnection)
    }

    fun shutdown() {
        lifecycle.incrementAndGet()
        handler.post {
            closeConnection()
            worker.quitSafely()
        }
    }

    private fun closeConnection() {
        output.reset(active = false)
        generation++
        clearTimeout()
        handler.removeCallbacks(finishPairing)
        val hid = profile
        val device = host
        val neutral = reports.reset(bootMode)
        val keyboardNeutral = keyboardReports.neutral()
        profile = null
        host = null
        selectedAddress = null
        disconnecting = false
        registered = false
        requestingProfile = false
        if (hid != null) {
            if (hasPermissions()) {
                runCatching {
                    if (device != null) {
                        sendTo(hid, device, neutral)
                        if (!bootMode) {
                            sendReport(hid, device, KeyboardReports.REPORT_ID, keyboardNeutral)
                        }
                    }
                }
                runCatching { hid.unregisterApp() }
            }
            adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid)
        }
        bootMode = false
    }

    private fun callback(session: Int) = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(device: BluetoothDevice?, isRegistered: Boolean) =
            inSession(session) {
                if (isRegistered) {
                    registered = true
                    requestingProfile = false
                    clearTimeout()
                    showAvailableDevices()
                } else {
                    fail("Bluetooth registration ended.")
                }
            }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) = inSession(session) {
            val hid = profile ?: return@inSession
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> {
                    if (host == device) return@inSession
                    val expected = selectedAddress == device.address ||
                        (selectedAddress == null && pairingUntil > SystemClock.elapsedRealtime())
                    if (!registered || host != null || disconnecting || !expected) {
                        hid.disconnect(device)
                        return@inSession
                    }
                    clearTimeout()
                    host = device
                    selectedAddress = null
                    updateDiscovery(0)
                    val mouseNeutralSent = sendTo(hid, device, reports.reset(bootMode))
                    val keyboardNeutralSent = bootMode || sendReport(
                        hid,
                        device,
                        KeyboardReports.REPORT_ID,
                        keyboardReports.neutral(),
                    )
                    if (mouseNeutralSent && keyboardNeutralSent) {
                        output.reset(active = true)
                        show(ConnectionStatus.Connected, device.name ?: device.address)
                    } else {
                        fail("Could not send input. Reconnect to Mac.")
                    }
                }
                BluetoothProfile.STATE_DISCONNECTED -> when {
                    disconnecting && selectedAddress == device.address -> {
                        clearTimeout()
                        selectedAddress = null
                        disconnecting = false
                        bootMode = false
                        showAvailableDevices()
                    }
                    host == device || selectedAddress == device.address -> {
                        host = null
                        fail("Mac disconnected.")
                    }
                }
            }
        }

        override fun onSetProtocol(device: BluetoothDevice, protocol: Byte) = inSession(session) {
            if (host == null || host == device) {
                bootMode = protocol == BluetoothHidDevice.PROTOCOL_BOOT_MODE
            }
        }

        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) =
            inSession(session) {
                val hid = profile ?: return@inSession
                when {
                    type != BluetoothHidDevice.REPORT_TYPE_INPUT ->
                        hid.reportError(device, BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ)
                    bootMode && id.toInt() == MouseReports.BOOT_REPORT_ID ->
                        hid.replyReport(device, type, id, if (host == device) reports.current(true) else reports.neutral(true))
                    !bootMode && id.toInt() == KeyboardReports.REPORT_ID ->
                        hid.replyReport(device, type, id, keyboardReports.neutral())
                    !bootMode && id.toInt() == MouseReports.REPORT_ID ->
                        hid.replyReport(device, type, id, if (host == device) reports.current() else reports.neutral())
                    else -> hid.reportError(device, BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID)
                }
            }

        override fun onVirtualCableUnplug(device: BluetoothDevice) = inSession(session) {
            if (host == device || selectedAddress == device.address) {
                host = null
                fail("Mac was unpaired.")
            }
        }
    }

    private fun sendTo(hid: BluetoothHidDevice, device: BluetoothDevice, packet: ByteArray): Boolean {
        val id = if (bootMode) MouseReports.BOOT_REPORT_ID else MouseReports.REPORT_ID
        return sendReport(hid, device, id, packet)
    }

    private fun sendReport(
        hid: BluetoothHidDevice,
        device: BluetoothDevice,
        id: Int,
        packet: ByteArray,
    ): Boolean = hid.sendReport(device, id, packet)

    private fun inSession(session: Int, action: () -> Unit) {
        if (session == generation) withPermissions(action)
    }

    private fun enqueue(action: () -> Unit) {
        val epoch = lifecycle.get()
        handler.post {
            if (epoch == lifecycle.get()) withPermissions(action)
        }
    }

    private fun withPermissions(action: () -> Unit) {
        try {
            if (hasPermissions()) {
                action()
                return
            }
        } catch (_: SecurityException) {
        }
        closeConnection()
        show(ConnectionStatus.PermissionRequired)
    }

    private fun showAvailableDevices() {
        val (computers, otherDevices) = adapter?.bondedDevices.orEmpty()
            .partition { it.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.COMPUTER }
        val remaining = pairingUntil - SystemClock.elapsedRealtime()
        val status = if (remaining > 0) ConnectionStatus.Pairing else ConnectionStatus.Ready
        handler.removeCallbacks(finishPairing)
        if (remaining > 0) handler.postDelayed(finishPairing, remaining)
        publish(PadConnectionState(status, computers.toDeviceOptions(), otherDevices.toDeviceOptions()))
    }

    private fun List<BluetoothDevice>.toDeviceOptions(): List<DeviceOption> =
        this
            .map { DeviceOption(it.address, it.name ?: it.address) }
            .sortedBy { it.name }

    private fun armTimeout(message: String) {
        clearTimeout()
        timeout = Runnable { fail(message) }.also { handler.postDelayed(it, 15_000L) }
    }

    private fun clearTimeout() {
        timeout?.let(handler::removeCallbacks)
        timeout = null
    }

    private fun fail(message: String) {
        closeConnection()
        publish(PadConnectionState(ConnectionStatus.Failed, error = message))
    }

    private fun show(status: ConnectionStatus, name: String? = null) {
        publish(PadConnectionState(status, connectedName = name))
    }

    private fun publish(state: PadConnectionState) {
        val epoch = publicationEpoch
        main.post {
            if (epoch == lifecycle.get()) onState(state)
        }
    }
}
