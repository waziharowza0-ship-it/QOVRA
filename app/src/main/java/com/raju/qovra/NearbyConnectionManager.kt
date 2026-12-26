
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
import java.util.UUID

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
    }

    private val appContext = context.applicationContext

    private val bluetoothManager =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE)
            as BluetoothManager

    private var server: BluetoothGattServer? = null
    private var client: BluetoothGatt? = null

    private var clientCharacteristic: BluetoothGattCharacteristic? = null
    private var connectedServerDevice: BluetoothDevice? = null
    private var serverSubscribedDevice: BluetoothDevice? = null

    @Volatile
    private var clientReady = false

    @Volatile
    private var clientMtu = 23

    @Volatile
    private var serverMtu = 23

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

                listener.onDeviceDisconnected(device)
                listener.onStatusChanged("Device disconnected")
            } else if (status != BluetoothGatt.GATT_SUCCESS) {
                listener.onStatusChanged("GATT connection failed: $status")
            }
        }

        override fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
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
                    listener.onStatusChanged("Two-way messaging is ready")
                } else if (
                    serverSubscribedDevice?.address == device.address
                ) {
                    serverSubscribedDevice = null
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
            val valid = characteristic.uuid == MESSAGE_CHARACTERISTIC_UUID &&
                offset == 0 &&
                !preparedWrite

            if (valid) {
                listener.onMessageReceived(device, value.copyOf())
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
                listener.onStatusChanged("Connected. Checking QOVRA service...")
                gatt.requestMtu(512)
                gatt.discoverServices()

            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {

                clientReady = false
                clientMtu = 23
                clientCharacteristic = null

                listener.onDeviceDisconnected(gatt.device)
                listener.onStatusChanged("Device disconnected")

                if (client == gatt) client = null
                gatt.close()

            } else if (status != BluetoothGatt.GATT_SUCCESS) {

                clientReady = false
                clientMtu = 23

                listener.onStatusChanged("GATT connection failed: $status")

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
                listener.onStatusChanged("Could not inspect QOVRA services")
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

            val descriptor = characteristic.getDescriptor(CCCD_UUID)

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

        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (characteristic.uuid == MESSAGE_CHARACTERISTIC_UUID) {
                characteristic.value?.let {
                    listener.onMessageReceived(gatt.device, it.copyOf())
                }
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (characteristic.uuid == MESSAGE_CHARACTERISTIC_UUID) {
                listener.onMessageReceived(gatt.device, value.copyOf())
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
            listener.onStatusChanged("QOVRA connection service is ready")
            true

        } catch (_: SecurityException) {
            listener.onStatusChanged("Bluetooth permission is required")
            false
        } catch (_: Exception) {
            listener.onStatusChanged("Could not start connection service")
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun connect(device: BluetoothDevice): Boolean {
        return try {
            disconnectClient()
            listener.onStatusChanged("Connecting to QOVRA device...")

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
            listener.onStatusChanged("Bluetooth permission is required")
            false
        } catch (_: Exception) {
            listener.onStatusChanged("Could not connect to this device")
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun sendMessage(message: ByteArray): Boolean {
        return try {

            // Client side: write message to the connected GATT server.
            if (clientReady && client != null &&
                clientCharacteristic != null
            ) {
                val gatt = client ?: return false
                val characteristic =
                    clientCharacteristic ?: return false

                if (message.size > clientMtu - 3) {
                    listener.onStatusChanged(
                        "Message is too large for the current Bluetooth MTU"
                    )
                    return false
                }

                if (Build.VERSION.SDK_INT >= 33) {
                    val result = gatt.writeCharacteristic(
                        characteristic,
                        message,
                        BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    )

                    return result == BluetoothGatt.GATT_SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    characteristic.writeType =
                        BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT

                    @Suppress("DEPRECATION")
                    characteristic.value = message

                    @Suppress("DEPRECATION")
                    return gatt.writeCharacteristic(characteristic)
                }
            }

            // Server side: send a notification back to the subscribed client.
            val target = serverSubscribedDevice
            val openedServer = server

            if (target == null || openedServer == null) {
                listener.onStatusChanged(
                    "No ready Bluetooth chat connection"
                )
                return false
            }

            if (message.size > serverMtu - 3) {
                listener.onStatusChanged(
                    "Message is too large for the current Bluetooth MTU"
                )
                return false
            }

            if (Build.VERSION.SDK_INT >= 33) {
                val result = openedServer.notifyCharacteristicChanged(
                    target,
                    messageCharacteristic,
                    false,
                    message
                )

                result == android.bluetooth.BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                messageCharacteristic.value = message

                @Suppress("DEPRECATION")
                openedServer.notifyCharacteristicChanged(
                    target,
                    messageCharacteristic,
                    false
                )
            }

        } catch (_: SecurityException) {
            listener.onStatusChanged("Bluetooth permission is required")
            false
        } catch (_: Exception) {
            listener.onStatusChanged("Bluetooth message could not be sent")
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnectClient() {
        clientReady = false
        clientMtu = 23
        clientCharacteristic = null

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
