# QOVRA
QOVRA - Connect Beyond Boundaries | Created by RAJU

Offline calling development update
This update adds an Android Wi-Fi Direct discovery/group setup screen. Wi-Fi Direct creates a local peer-to-peer link and does not require a router or internet connection. Open Offline Link from the home screen on both Android phones; create a group on one phone, then discover and connect from the other. Android may show system Wi-Fi Direct prompts, and device support varies by manufacturer.
Important implementation status
Existing Bluetooth LE transport: message and call-control signalling only. It is not a Bluetooth audio channel and must not be described as Bluetooth voice calling.
Wi-Fi Direct: nearby device discovery and link establishment are implemented in this update.
Live Wi-Fi Direct voice/video streaming: not implemented yet.
Bluetooth voice calling: not implemented yet; this needs a suitable classic Bluetooth audio/data transport or another supported media link. BLE GATT used by the current project is not sufficient for real-time audio.
SIM fallback: not implemented. Android can launch the native dialer, but carrier Wi-Fi Calling is controlled by the mobile operator/device and cannot be enabled by an ordinary app.
The new screen deliberately reports link setup separately from a live call so users are not misled into thinking media is flowing. Test Wi-Fi Direct on two physical Android devices; emulator-only testing is not sufficient.
Permissions
The app now requests NEARBY_WIFI_DEVICES on Android 13+ and location permission on older Android versions for Wi-Fi Direct discovery. Wi-Fi Direct traffic remains local and does not need internet access.
