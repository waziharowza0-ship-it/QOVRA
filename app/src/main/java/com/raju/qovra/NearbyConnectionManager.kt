
package com.raju.qovra

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothGattService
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
    }

    private val appContext = context.applicationContext

    private val bluetoothManager =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE)
            as BluetoothManager

    private var server: BluetoothGattServer? = null
    private var client: BluetoothGatt? = null
    private var connectedServerDevice: BluetoothDevice? = null

    private val messageCharacteristic =
        BluetoothGattCharacteristic(
            MESSAGE_CHARACTERISTIC_UUID,
            BluetoothGattCharacteristic.PROPERTY_WRITE or
                BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE or
                BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_WRITE
        )

    private val serverCallback = object : BluetoothGattServerCallback() {

        override fun onConnectionStateChange(
            device: BluetoothDevice,
            status: Int,
            newState: Int
        ) {
            if (newState == BluetoothProfile.STATE_CONNECTED &&
                status == BluetoothGatt.GATT_SUCCESS
            ) {
                connectedServerDevice = device
                listener.onDeviceConnected(device)
                listener.onStatusChanged("Connected to QOVRA device")
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                if (connectedServerDevice?.address == device.address) {
                    connectedServerDevice = null
                }
                listener.onDeviceDisconnected(device)
                listener.onStatusChanged("Device disconnected")
            } else if (status != BluetoothGatt.GATT_SUCCESS) {
                listener.onStatusChanged("GATT connection failed: $status")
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
            if (characteristic.uuid == MESSAGE_CHARACTERISTIC_UUID) {
                if (offset == 0) {
                    listener.onMessageReceived(device, value.copyOf())
                }

                if (responseNeeded) {
                    server?.sendResponse(
                        device,
                        requestId,
                        BluetoothGatt.GATT_SUCCESS,
                        offset,
                        value
                    )
                }
            } else if (responseNeeded) {
                server?.sendResponse(
                    device,
                    requestId,
                    BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED,
                    offset,
                    null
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
                gatt.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                listener.onDeviceDisconnected(gatt.device)
                listener.onStatusChanged("Device disconnected")

                if (client == gatt) client = null
                gatt.close()
            } else if (status != BluetoothGatt.GATT_SUCCESS) {
                listener.onStatusChanged("GATT connection failed: $status")

                if (client == gatt) client = null
                gatt.close()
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

            val service = gatt.getService(SERVICE_UUID)
            val characteristic =
                service?.getCharacteristic(MESSAGE_CHARACTERISTIC_UUID)

            if (characteristic == null) {
                listener.onStatusChanged(
                    "This device does not expose QOVRA service"
                )
                disconnectClient()
                return
            }

            listener.onDeviceConnected(gatt.device)
            listener.onStatusChanged("QOVRA device connected")
        }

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
                listener.onStatusChanged("Could not start QOVRA GATT server")
                return false
            }

            val service = BluetoothGattService(
                SERVICE_UUID,
                BluetoothGattService.SERVICE_TYPE_PRIMARY
            )

            service.addCharacteristic(messageCharacteristic)

            if (!openedServer.addService(service)) {
                openedServer.close()
                listener.onStatusChanged("Could not register QOVRA service")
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
                device.connectGatt(appContext, false, clientCallback)
            }

            if (client == null) {
                listener.onStatusChanged("Could not start GATT connection")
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
    fun disconnectClient() {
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
        }
    }
}
