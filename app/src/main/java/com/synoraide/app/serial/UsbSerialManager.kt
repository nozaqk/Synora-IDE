package com.synoraide.app.serial

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.IOException

class UsbSerialManager(val context: Context) {

    private val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val connectionState: StateFlow<ConnectionState> = _connectionState

    private val _receivedDataFlow = MutableSharedFlow<String>(extraBufferCapacity = 100)
    val receivedDataFlow: SharedFlow<String> = _receivedDataFlow

    /** Fired when a USB device is physically plugged in, unplugged, or when
     *  the user grants/denies serial permission for one — lets the app react
     *  (auto-select the matching board, auto-connect) without the user having
     *  to open the Serial tab and pick the device manually. */
    private val _deviceEventFlow = MutableSharedFlow<UsbDeviceEvent>(extraBufferCapacity = 10)
    val deviceEventFlow: SharedFlow<UsbDeviceEvent> = _deviceEventFlow

    sealed interface UsbDeviceEvent {
        data class Attached(val device: UsbDevice) : UsbDeviceEvent
        data class Detached(val device: UsbDevice) : UsbDeviceEvent
        data class PermissionGranted(val device: UsbDevice) : UsbDeviceEvent
        data class PermissionDenied(val device: UsbDevice) : UsbDeviceEvent
    }

    private var serialPort: UsbSerialPort? = null
    private var readJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.IO)

    // Virtual device simulation helper
    private var isVirtualMode = false
    private var virtualTimerJob: Job? = null

    private var currentVendorId: Int = 0
    private var currentProductId: Int = 0
    private var hotplugReceiverRegistered = false

    private val hotplugReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val device: UsbDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent?.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent?.getParcelableExtra(UsbManager.EXTRA_DEVICE)
            }
            if (device == null) return

            when (intent?.action) {
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    scope.launch { _deviceEventFlow.emit(UsbDeviceEvent.Attached(device)) }
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    scope.launch { _deviceEventFlow.emit(UsbDeviceEvent.Detached(device)) }
                    // If the device that was unplugged is the one we're using,
                    // clean up instead of leaving a dead connection "Connected".
                    if (device.vendorId == currentVendorId && device.productId == currentProductId) {
                        disconnect()
                    }
                }
                ACTION_USB_PERMISSION -> {
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    scope.launch {
                        _deviceEventFlow.emit(
                            if (granted) UsbDeviceEvent.PermissionGranted(device)
                            else UsbDeviceEvent.PermissionDenied(device)
                        )
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_USB_PERMISSION = "com.synoraide.app.USB_PERMISSION"
    }

    init {
        registerHotplugReceiver()
    }

    private fun registerHotplugReceiver() {
        if (hotplugReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(ACTION_USB_PERMISSION)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(hotplugReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(hotplugReceiver, filter)
            }
            hotplugReceiverRegistered = true
        } catch (e: Exception) {
            // If registration fails we simply lose live hotplug detection;
            // manual "Auto-Detect Board" scanning still works as a fallback.
        }
    }

    /** Call from the host Activity's onDestroy to avoid leaking the receiver. */
    fun unregisterHotplugReceiver() {
        if (!hotplugReceiverRegistered) return
        try {
            context.unregisterReceiver(hotplugReceiver)
        } catch (e: Exception) {
            // Already unregistered — safe to ignore.
        }
        hotplugReceiverRegistered = false
    }

    sealed interface ConnectionState {
        object Disconnected : ConnectionState
        object Connecting : ConnectionState
        data class Connected(
            val deviceName: String, 
            val baudRate: Int,
            val vendorId: Int = 0,
            val productId: Int = 0
        ) : ConnectionState
        data class Error(val message: String) : ConnectionState
    }

    fun listDevices(): List<UsbDevice> {
        return usbManager.deviceList.values.toList()
    }

    fun hasPermission(device: UsbDevice): Boolean = usbManager.hasPermission(device)

    fun connectDevice(device: UsbDevice, baudRate: Int) {
        _connectionState.value = ConnectionState.Connecting
        isVirtualMode = false

        val drivers = UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)
        val driver = drivers.firstOrNull { it.device == device }

        if (driver == null) {
            _connectionState.value = ConnectionState.Error("No serial driver found for this device.")
            return
        }

        if (!usbManager.hasPermission(device)) {
            requestPermission(device)
            _connectionState.value = ConnectionState.Error("Permission requested. Reconnect once approved.")
            return
        }

        val connection = usbManager.openDevice(device)
        if (connection == null) {
            _connectionState.value = ConnectionState.Error("Failed to open USB device connection.")
            return
        }

        try {
            val port = driver.ports[0]
            port.open(connection)
            port.setParameters(baudRate, UsbSerialPort.DATABITS_8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
            
            serialPort = port
            currentVendorId = device.vendorId
            currentProductId = device.productId
            _connectionState.value = ConnectionState.Connected(
                deviceName = device.productName ?: "USB Serial Device", 
                baudRate = baudRate,
                vendorId = device.vendorId,
                productId = device.productId
            )
            
            startReading()
        } catch (e: IOException) {
            _connectionState.value = ConnectionState.Error("Connection error: ${e.localizedMessage}")
            disconnect()
        }
    }

    fun connectVirtualDevice(baudRate: Int) {
        disconnect()
        isVirtualMode = true
        _connectionState.value = ConnectionState.Connected("Virtual Arduino (Simulator)", baudRate)
        
        // Start streaming simulated telemetry
        virtualTimerJob = scope.launch {
            var count = 0
            val mockSensors = listOf("Temp: 24.5C, Humidity: 62%", "Analog A0: 512", "LED State: HIGH", "Analog A0: 508", "LED State: LOW")
            while (isVirtualMode) {
                delay(1500)
                val timestamp = System.currentTimeMillis() % 100000
                val sensorData = mockSensors[count % mockSensors.size]
                _receivedDataFlow.emit("[$timestamp] $sensorData\n")
                count++
            }
        }
    }

    fun write(data: String) {
        if (isVirtualMode) {
            scope.launch {
                _receivedDataFlow.emit(">> $data\n")
                delay(100)
                // Simulated reply
                _receivedDataFlow.emit("Virtual Arduino: Received command \"${data.trim()}\" OK\n")
            }
            return
        }

        val port = serialPort ?: return
        scope.launch {
            try {
                val bytes = data.toByteArray(Charsets.UTF_8)
                port.write(bytes, 1000)
            } catch (e: IOException) {
                _receivedDataFlow.emit("[WRITE ERROR: ${e.localizedMessage}]\n")
            }
        }
    }

    suspend fun suspendReading() {
        // cancelAndJoin() waits for the read loop to actually exit, including
        // letting any in-flight blocking port.read() call return first.
        // A plain cancel() only flags the job and can leave the background
        // reader still touching the USB endpoint while an upload starts
        // writing to it, corrupting the sync handshake and causing timeouts.
        readJob?.cancelAndJoin()
        readJob = null
    }

    fun resumeReading() {
        startReading()
    }

    fun getPort(): UsbSerialPort? {
        return serialPort
    }

    fun disconnect() {
        readJob?.cancel()
        readJob = null
        
        virtualTimerJob?.cancel()
        virtualTimerJob = null
        isVirtualMode = false

        try {
            serialPort?.close()
        } catch (e: Exception) {
            // Safe close
        }
        serialPort = null
        currentVendorId = 0
        currentProductId = 0
        _connectionState.value = ConnectionState.Disconnected
    }

    private fun startReading() {
        readJob?.cancel()
        val port = serialPort ?: return
        
        readJob = scope.launch {
            val buffer = ByteArray(1024)
            while (true) {
                try {
                    val len = port.read(buffer, 200)
                    if (len > 0) {
                        val string = String(buffer, 0, len, Charsets.UTF_8)
                        _receivedDataFlow.emit(string)
                    }
                } catch (e: IOException) {
                    _receivedDataFlow.emit("\n[CONNECTION LOST: ${e.localizedMessage}]\n")
                    disconnect()
                    break
                }
                delay(10)
            }
        }
    }

    fun requestPermission(device: UsbDevice) {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val permissionIntent = PendingIntent.getBroadcast(context, 0, Intent(ACTION_USB_PERMISSION), flags)
        usbManager.requestPermission(device, permissionIntent)
    }
}
