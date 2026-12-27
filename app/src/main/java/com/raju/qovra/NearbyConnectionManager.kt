package com.raju.qovra

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.ArrayDeque
import java.util.LinkedHashMap
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

class NearbyConnectionManager(
    context: Context,
    private val listener: Listener
) {

    interface Listener {
        fun onStatusChanged(status: String)
        fun onDeviceConnected(device: BluetoothDevice)
        fun onDeviceDisconnected(device: BluetoothDevice)
        fun onMessageReceived(device: BluetoothDevice, message: ByteArray)
    }

    companion object {
        val SERVICE_UUID: UUID =
            UUID.fromString("0000a6f0-0000-1000-8000-00805f9b34fb")

        val MESSAGE_CHARACTERISTIC_UUID: UUID =
            UUID.fromString("0000a6f1-0000-1000-8000-00805f9b34fb")

        val CCCD_UUID: UUID =
            UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        @Volatile
        var activeInstance: NearbyConnectionManager? = null
            private set

        private const val FRAME_MAGIC_1 = 0x51
        private const val FRAME_MAGIC_2 = 0x56

        private const val HEADER_SIZE = 10
        private const val MAX_MESSAGE_SIZE = 65536
        private const val MAX_FRAGMENTS = 65535
        private const val MAX_QUEUED_FRAMES = 8192
        private const val MAX_ASSEMBLIES = 8
        private const val ASSEMBLY_TIMEOUT = 30000L
    }

    private val appContext = context.applicationContext

    private val bluetoothManager =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE)
            as BluetoothManager

    private val handler = Handler(Looper.getMainLooper())

    private val messageIdCounter = AtomicInteger(1)

    private var server: BluetoothGattServer? = null
    private var client: BluetoothGatt? = null

    private var clientCharacteristic: BluetoothGattCharacteristic? = null
    private var connectedServerDevice: BluetoothDevice? = null
	fun isConnectionReady(): Boolean {
    val clientConnected =
        clientReady &&
        client != null &&
        clientCharacteristic != null

    val serverConnected =
        server != null &&
        serverSubscribedDevice != null

    return clientConnected || serverConnected
}
    @Volatile
	private var serverSubscribedDevice: BluetoothDevice? = null

    @Volatile
    private var clientReady = false

    @Volatile
    private var clientMtu = 23

    @Volatile
    private var serverMtu = 23

    private val clientQueue = ArrayDeque<ByteArray>()
    private val serverQueue = ArrayDeque<ServerFrame>()

    private var clientSending = false
    private var serverSending = false

    private val queueLock = Any()

    private data class ServerFrame(
        val device: BluetoothDevice,
        val bytes: ByteArray
    )

    private class Assembly(val total: Int) {
        val parts = arrayOfNulls<ByteArray>(total)
        var received = 0
        var totalBytes = 0
        lateinit var timeout: Runnable
    }

    private val assemblies =
        LinkedHashMap<String, Assembly>()

    private val messageCharacteristic =
        BluetoothGattCharacteristic(
            MESSAGE_CHARACTERISTIC_UUID,
            BluetoothGattCharacteristic.PROPERTY_WRITE or
                BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE or
                BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_WRITE
        ).apply {
            addDescriptor(
                BluetoothGattDescriptor(
                    CCCD_UUID,
                    BluetoothGattDescriptor.PERMISSION_READ or
                        BluetoothGattDescriptor.PERMISSION_WRITE
                )
            )
        }

    init {
        activeInstance = this
    }

    private val serverCallback = object : BluetoothGattServerCallback() {

        override fun onConnectionStateChange(
            device: BluetoothDevice,
            status: Int,
            newState: Int
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS &&
                newState == BluetoothProfile.STATE_CONNECTED
            ) {
                connectedServerDevice = device
                serverMtu = 23

                listener.onDeviceConnected(device)
                listener.onStatusChanged("QOVRA device connected")

            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {

                if (connectedServerDevice?.address == device.address) {
                    connectedServerDevice = null
                    serverMtu = 23
                }

                if (serverSubscribedDevice?.address == device.address) {
                    serverSubscribedDevice = null
                }

                clearServerQueue()
                clearAssemblies(device)

                listener.onDeviceDisconnected(device)
                listener.onStatusChanged("Device disconnected")

            } else if (status != BluetoothGatt.GATT_SUCCESS) {
                listener.onStatusChanged(
                    "GATT connection failed: $status"
                )
            }
        }

        override fun onMtuChanged(
            device: BluetoothDevice,
            mtu: Int
        ) {
            if (connectedServerDevice?.address == device.address) {
                serverMtu = mtu.coerceAtLeast(23)
            }
        }

        override fun onDescriptorWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray
        ) {
            val enable = value.contentEquals(
                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            )

            val disable = value.contentEquals(
                BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
            )

            val valid = descriptor.uuid == CCCD_UUID &&
                offset == 0 &&
                !preparedWrite &&
                (enable || disable)

            if (valid) {
                descriptor.value = value.copyOf()

                if (enable) {
                    serverSubscribedDevice = device
                    listener.onStatusChanged(
                        "Two-way messaging is ready"
                    )
                } else if (
                    serverSubscribedDevice?.address == device.address
                ) {
                    serverSubscribedDevice = null
                    clearServerQueue()
                }
            }

            if (responseNeeded) {
                server?.sendResponse(
                    device,
                    requestId,
                    if (valid) BluetoothGatt.GATT_SUCCESS
                    else BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED,
                    offset,
                    if (valid) value else null
                )
            }
        }

        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray
        ) {
            val valid = characteristic.uuid ==
                MESSAGE_CHARACTERISTIC_UUID &&
                offset == 0 &&
                !preparedWrite

            if (valid) {
                acceptFragment(device, value)
            }

            if (responseNeeded) {
                server?.sendResponse(
                    device,
                    requestId,
                    if (valid) BluetoothGatt.GATT_SUCCESS
                    else BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED,
                    offset,
                    if (valid) value else null
                )
            }
        }

        override fun onNotificationSent(
            device: BluetoothDevice,
            status: Int
        ) {
            synchronized(queueLock) {
                serverSending = false

                if (status != BluetoothGatt.GATT_SUCCESS) {
                    serverQueue.clear()
                    listener.onStatusChanged(
                        "Bluetooth notification failed: $status"
                    )
                    return
                }
            }

            pumpServerQueue()
        }
    }

    private val clientCallback = object : BluetoothGattCallback() {

        override fun onConnectionStateChange(
            gatt: BluetoothGatt,
            status: Int,
            newState: Int
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS &&
                newState == BluetoothProfile.STATE_CONNECTED
            ) {
                listener.onStatusChanged(
                    "Connected. Checking QOVRA service..."
                )

                gatt.requestMtu(512)
                gatt.discoverServices()

            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {

                clientReady = false
                clientMtu = 23
                clientCharacteristic = null

                clearClientQueue()
                clearAssemblies(gatt.device)

                listener.onDeviceDisconnected(gatt.device)
                listener.onStatusChanged("Device disconnected")

                if (client == gatt) client = null
                gatt.close()

            } else if (status != BluetoothGatt.GATT_SUCCESS) {

                clientReady = false
                clientMtu = 23

                clearClientQueue()

                listener.onStatusChanged(
                    "GATT connection failed: $status"
                )

                if (client == gatt) client = null
                gatt.close()
            }
        }

        override fun onMtuChanged(
            gatt: BluetoothGatt,
            mtu: Int,
            status: Int
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                clientMtu = mtu.coerceAtLeast(23)
            }
        }

        override fun onServicesDiscovered(
            gatt: BluetoothGatt,
            status: Int
        ) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                listener.onStatusChanged(
                    "Could not inspect QOVRA services"
                )
                return
            }

            val characteristic = gatt.getService(SERVICE_UUID)
                ?.getCharacteristic(MESSAGE_CHARACTERISTIC_UUID)

            if (characteristic == null) {
                listener.onStatusChanged(
                    "This device does not expose QOVRA service"
                )
                disconnectClient()
                return
            }

            clientCharacteristic = characteristic

            val enabled = gatt.setCharacteristicNotification(
                characteristic,
                true
            )

            val descriptor =
                characteristic.getDescriptor(CCCD_UUID)

            if (!enabled || descriptor == null) {
                listener.onStatusChanged(
                    "Could not enable message notifications"
                )
                return
            }

            try {
                if (Build.VERSION.SDK_INT >= 33) {
                    val result = gatt.writeDescriptor(
                        descriptor,
                        BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    )

                    if (result != BluetoothGatt.GATT_SUCCESS) {
                        listener.onStatusChanged(
                            "Could not configure notifications: $result"
                        )
                    }

                } else {
                    @Suppress("DEPRECATION")
                    descriptor.value =
                        BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE

                    @Suppress("DEPRECATION")
                    val started = gatt.writeDescriptor(descriptor)

                    if (!started) {
                        listener.onStatusChanged(
                            "Could not configure notifications"
                        )
                    }
                }

            } catch (_: Exception) {
                listener.onStatusChanged(
                    "Could not configure notifications"
                )
            }
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            if (descriptor.uuid == CCCD_UUID) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    clientReady = true

                    listener.onDeviceConnected(gatt.device)
                    listener.onStatusChanged(
                        "QOVRA two-way messaging connection ready"
                    )

                } else {
                    clientReady = false
                    listener.onStatusChanged(
                        "Notification setup failed: $status"
                    )
                }
            }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            if (characteristic.uuid != MESSAGE_CHARACTERISTIC_UUID) {
                return
            }

            synchronized(queueLock) {
                clientSending = false

                if (status != BluetoothGatt.GATT_SUCCESS) {
                    clientQueue.clear()
                    listener.onStatusChanged(
                        "Bluetooth message fragment failed: $status"
                    )
                    return
                }
            }

            pumpClientQueue()
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (characteristic.uuid == MESSAGE_CHARACTERISTIC_UUID) {
                characteristic.value?.let {
                    acceptFragment(gatt.device, it.copyOf())
                }
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (characteristic.uuid == MESSAGE_CHARACTERISTIC_UUID) {
                acceptFragment(gatt.device, value.copyOf())
            }
        }
    }

    private fun makeFrames(
        message: ByteArray,
        mtu: Int
    ): List<ByteArray>? {

        if (message.isEmpty() ||
            message.size > MAX_MESSAGE_SIZE
        ) {
            listener.onStatusChanged(
                "Message size is invalid or too large"
            )
            return null
        }

        val framePayloadSize = mtu - 3 - HEADER_SIZE

        if (framePayloadSize <= 0) {
            listener.onStatusChanged(
                "Bluetooth MTU is too small"
            )
            return null
        }

        val total = (
            message.size + framePayloadSize - 1
        ) / framePayloadSize

        if (total <= 0 || total > MAX_FRAGMENTS) {
            listener.onStatusChanged(
                "Message contains too many fragments"
            )
            return null
        }

        val messageId = messageIdCounter.getAndIncrement()
        val frames = ArrayList<ByteArray>(total)

        var offset = 0

        for (index in 0 until total) {
            val length = minOf(
                framePayloadSize,
                message.size - offset
            )

            val frame = ByteBuffer.allocate(
                HEADER_SIZE + length
            ).order(ByteOrder.BIG_ENDIAN)

            frame.put(FRAME_MAGIC_1.toByte())
            frame.put(FRAME_MAGIC_2.toByte())
            frame.putInt(messageId)
            frame.putShort(index.toShort())
            frame.putShort(total.toShort())
            frame.put(message, offset, length)

            frames.add(frame.array())
            offset += length
        }

        return frames
    }

    private fun acceptFragment(
        device: BluetoothDevice,
        frame: ByteArray
    ) {
        if (frame.size < HEADER_SIZE) return

        try {
            val buffer = ByteBuffer.wrap(frame)
                .order(ByteOrder.BIG_ENDIAN)

            val magic1 = buffer.get().toInt() and 0xFF
            val magic2 = buffer.get().toInt() and 0xFF

            if (magic1 != FRAME_MAGIC_1 ||
                magic2 != FRAME_MAGIC_2
            ) {
                return
            }

            val messageId = buffer.int
            val index = buffer.short.toInt() and 0xFFFF
            val total = buffer.short.toInt() and 0xFFFF

            if (total <= 0 ||
                total > MAX_FRAGMENTS ||
                index >= total
            ) {
                return
            }

            val payload = ByteArray(
                buffer.remaining()
            )

            buffer.get(payload)

            val key = device.address + ":" + messageId

            var completedMessage: ByteArray? = null

            synchronized(assemblies) {
                var assembly = assemblies[key]

                if (assembly == null) {
                    if (assemblies.size >= MAX_ASSEMBLIES) {
                        val oldest = assemblies.entries
                            .firstOrNull()

                        if (oldest != null) {
                            handler.removeCallbacks(
                                oldest.value.timeout
                            )
                            assemblies.remove(oldest.key)
                        }
                    }

                    assembly = Assembly(total)

                    val currentAssembly = assembly

                    assembly.timeout = Runnable {
                        synchronized(assemblies) {
                            if (assemblies[key] === currentAssembly) {
                                assemblies.remove(key)
                            }
                        }
                    }

                    assemblies[key] = assembly

                    handler.postDelayed(
                        assembly.timeout,
                        ASSEMBLY_TIMEOUT
                    )
                }

                if (assembly.total != total) {
                    handler.removeCallbacks(assembly.timeout)
                    assemblies.remove(key)
                    return
                }

                if (assembly.parts[index] == null) {
                    assembly.parts[index] = payload
                    assembly.received++
                    assembly.totalBytes += payload.size
                }

                if (assembly.totalBytes > MAX_MESSAGE_SIZE) {
                    handler.removeCallbacks(assembly.timeout)
                    assemblies.remove(key)
                    return
                }

                if (assembly.received == assembly.total) {
                    val output = ByteArray(assembly.totalBytes)
                    var outputOffset = 0

                    for (part in assembly.parts) {
                        val piece = part ?: return

                        System.arraycopy(
                            piece,
                            0,
                            output,
                            outputOffset,
                            piece.size
                        )

                        outputOffset += piece.size
                    }

                    completedMessage = output

                    handler.removeCallbacks(assembly.timeout)
                    assemblies.remove(key)
                }
            }

            completedMessage?.let {
                listener.onMessageReceived(device, it)
            }

        } catch (_: Exception) {
            listener.onStatusChanged(
                "Could not reassemble Bluetooth message"
            )
        }
    }

    private fun clearAssemblies(device: BluetoothDevice) {
        synchronized(assemblies) {
            val keys = assemblies.keys.filter {
                it.startsWith(device.address + ":")
            }

            for (key in keys) {
                assemblies[key]?.let {
                    handler.removeCallbacks(it.timeout)
                }
                assemblies.remove(key)
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun startServer(): Boolean {
        return try {
            if (server != null) return true

            val openedServer = bluetoothManager.openGattServer(
                appContext,
                serverCallback
            ) ?: run {
                listener.onStatusChanged(
                    "Could not start QOVRA GATT server"
                )
                return false
            }

            val service = BluetoothGattService(
                SERVICE_UUID,
                BluetoothGattService.SERVICE_TYPE_PRIMARY
            )

            service.addCharacteristic(messageCharacteristic)

            if (!openedServer.addService(service)) {
                openedServer.close()
                listener.onStatusChanged(
                    "Could not register QOVRA service"
                )
                return false
            }

            server = openedServer

            listener.onStatusChanged(
                "QOVRA connection service is ready"
            )

            true

        } catch (_: SecurityException) {
            listener.onStatusChanged(
                "Bluetooth permission is required"
            )
            false

        } catch (_: Exception) {
            listener.onStatusChanged(
                "Could not start connection service"
            )
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun connect(device: BluetoothDevice): Boolean {
        return try {
            disconnectClient()

            listener.onStatusChanged(
                "Connecting to QOVRA device..."
            )

            client = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                device.connectGatt(
                    appContext,
                    false,
                    clientCallback,
                    BluetoothDevice.TRANSPORT_LE
                )
            } else {
                device.connectGatt(
                    appContext,
                    false,
                    clientCallback
                )
            }

            if (client == null) {
                listener.onStatusChanged(
                    "Could not start GATT connection"
                )
                false
            } else {
                true
            }

        } catch (_: SecurityException) {
            listener.onStatusChanged(
                "Bluetooth permission is required"
            )
            false

        } catch (_: Exception) {
            listener.onStatusChanged(
                "Could not connect to this device"
            )
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun sendMessage(message: ByteArray): Boolean {
        return try {
            if (clientReady &&
                client != null &&
                clientCharacteristic != null
            ) {
                val gatt = client ?: return false
                val characteristic =
                    clientCharacteristic ?: return false

                val frames = makeFrames(message, clientMtu)
                    ?: return false

                synchronized(queueLock) {
                    if (clientQueue.size + frames.size >
                        MAX_QUEUED_FRAMES
                    ) {
                        listener.onStatusChanged(
                            "Bluetooth sending queue is full"
                        )
                        return false
                    }

                    frames.forEach {
                        clientQueue.addLast(it)
                    }
                }

                pumpClientQueue()
                return true
            }

            val target = serverSubscribedDevice
            val openedServer = server

            if (target == null || openedServer == null) {
                listener.onStatusChanged(
                    "No ready Bluetooth chat connection"
                )
                return false
            }

            val frames = makeFrames(message, serverMtu)
                ?: return false

            synchronized(queueLock) {
                if (serverQueue.size + frames.size >
                    MAX_QUEUED_FRAMES
                ) {
                    listener.onStatusChanged(
                        "Bluetooth sending queue is full"
                    )
                    return false
                }

                frames.forEach {
                    serverQueue.addLast(
                        ServerFrame(target, it)
                    )
                }
            }

            pumpServerQueue()
            true

        } catch (_: SecurityException) {
            listener.onStatusChanged(
                "Bluetooth permission is required"
            )
            false

        } catch (_: Exception) {
            listener.onStatusChanged(
                "Bluetooth message could not be sent"
            )
            false
        }
    }

    @SuppressLint("MissingPermission")
    private fun pumpClientQueue() {
        val gatt: BluetoothGatt
        val characteristic: BluetoothGattCharacteristic
        val frame: ByteArray

        synchronized(queueLock) {
            if (clientSending || clientQueue.isEmpty()) return
            if (!clientReady) return

            gatt = client ?: return
            characteristic = clientCharacteristic ?: return

            frame = clientQueue.removeFirst()
            clientSending = true
        }

        try {
            val started = if (Build.VERSION.SDK_INT >= 33) {
                gatt.writeCharacteristic(
                    characteristic,
                    frame,
                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                ) == BluetoothGatt.GATT_SUCCESS
            } else {
                @Suppress("DEPRECATION")
                characteristic.writeType =
                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT

                @Suppress("DEPRECATION")
                characteristic.value = frame

                @Suppress("DEPRECATION")
                gatt.writeCharacteristic(characteristic)
            }

            if (!started) {
                synchronized(queueLock) {
                    clientSending = false
                    clientQueue.clear()
                }

                listener.onStatusChanged(
                    "Could not send Bluetooth message fragment"
                )
            }

        } catch (_: Exception) {
            synchronized(queueLock) {
                clientSending = false
                clientQueue.clear()
            }

            listener.onStatusChanged(
                "Bluetooth sending failed"
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun pumpServerQueue() {
        val openedServer: BluetoothGattServer
        val next: ServerFrame

        synchronized(queueLock) {
            if (serverSending || serverQueue.isEmpty()) return

            openedServer = server ?: return

            next = serverQueue.removeFirst()

            if (serverSubscribedDevice?.address !=
                next.device.address
            ) {
                serverQueue.clear()
                return
            }

            serverSending = true
        }

        try {
            val started = if (Build.VERSION.SDK_INT >= 33) {
                openedServer.notifyCharacteristicChanged(
                    next.device,
                    messageCharacteristic,
                    false,
                    next.bytes
                ) == android.bluetooth.BluetoothStatusCodes.SUCCESS

            } else {
                @Suppress("DEPRECATION")
                messageCharacteristic.value = next.bytes

                @Suppress("DEPRECATION")
                openedServer.notifyCharacteristicChanged(
                    next.device,
                    messageCharacteristic,
                    false
                )
            }

            if (!started) {
                synchronized(queueLock) {
                    serverSending = false
                    serverQueue.clear()
                }

                listener.onStatusChanged(
                    "Could not send Bluetooth notification"
                )
            }

        } catch (_: Exception) {
            synchronized(queueLock) {
                serverSending = false
                serverQueue.clear()
            }

            listener.onStatusChanged(
                "Bluetooth notification failed"
            )
        }
    }

    private fun clearClientQueue() {
        synchronized(queueLock) {
            clientQueue.clear()
            clientSending = false
        }
    }

    private fun clearServerQueue() {
        synchronized(queueLock) {
            serverQueue.clear()
            serverSending = false
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnectClient() {
        clientReady = false
        clientMtu = 23
        clientCharacteristic = null

        clearClientQueue()

        try {
            client?.disconnect()
            client?.close()
        } catch (_: Exception) {
        } finally {
            client = null
        }
    }

    @SuppressLint("MissingPermission")
    fun close() {
        disconnectClient()

        clearServerQueue()

        synchronized(assemblies) {
            assemblies.values.forEach {
                handler.removeCallbacks(it.timeout)
            }
            assemblies.clear()
        }

        try {
            server?.close()
        } catch (_: Exception) {
        } finally {
            server = null
            connectedServerDevice = null
            serverSubscribedDevice = null
            serverMtu = 23

            if (activeInstance === this) {
                activeInstance = null
            }
        }
    }
}
