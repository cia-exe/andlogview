package name.mlopatkin.andlogview.device.tools

import com.android.ddmlib.AndroidDebugBridge
import com.android.ddmlib.AndroidDebugBridge.IDebugBridgeChangeListener
import com.android.ddmlib.AndroidDebugBridge.IDeviceChangeListener
import com.android.ddmlib.IDevice
import java.io.File
import java.time.Duration

/**
 * Standalone helper to exercise [AndroidDebugBridge.createBridge] outside the main app.
 *
 *
 * Usage:
 * <pre>
 * ./gradlew :device:runAdbBridgeSmoke -PadbPath=/path/to/adb
</pre> *
 * If no adbPath is provided, "adb" is used and resolved from system PATH.
 */
object AdbBridgeSmoke {
    private val BRIDGE_READY_TIMEOUT: Duration = Duration.ofSeconds(10)

    @kotlin.Throws(Exception::class)
    @kotlin.jvm.JvmStatic
    fun main(args: Array<String>) {
        var adbPath = if (args.size > 0) args[0] else System.getProperty("adb.path")
        if (adbPath == null || adbPath.isBlank()) {
            adbPath = "adb" // Let OS resolve from PATH
        }

        // If user provided explicit path, validate it exists
        if (adbPath.contains(File.separator) || adbPath.contains("/")) {
            val adbFile = File(adbPath)
            require(adbFile.isFile()) {
                ("adb executable not found at: " + adbFile.getAbsolutePath() + ". Pass -PadbPath=/full/path/to/adb")
            }
            adbPath = adbFile.getAbsolutePath()
        }

        System.out.printf("[DEBUG] Using adb path: %s%n", adbPath)
        System.out.printf("[DEBUG] Initializing ddmlib...%n")

        AndroidDebugBridge.initIfNeeded(false)
        System.out.printf("[DEBUG] ddmlib initialized%n")

        // Register listeners before creating bridge to capture all events
        registerDebugListeners()

        System.out.printf("[DEBUG] Creating bridge...%n")
        val bridge = AndroidDebugBridge.createBridge(adbPath, false)
        checkNotNull(bridge) { "AndroidDebugBridge.createBridge returned null" }
        System.out.printf("[DEBUG] Bridge created, waiting for initial device list...%n")

        try {
            waitForInitialDeviceList(bridge)
            System.out.printf("[INFO] Bridge ready, %d device(s) found%n", bridge.getDevices().size)
            for (device in bridge.getDevices()) {
                System.out.printf("[INFO]   - %s (%s)%n", device.getSerialNumber(), device.getState())
            }
        } finally {
            System.out.printf("[DEBUG] Disconnecting bridge...%n")
            AndroidDebugBridge.disconnectBridge()
            System.out.printf("[DEBUG] Terminating ddmlib...%n")
            AndroidDebugBridge.terminate()
            System.out.printf("[DEBUG] Cleanup complete%n")
        }
    }

    private fun registerDebugListeners() {
        AndroidDebugBridge.addDebugBridgeChangeListener(IDebugBridgeChangeListener { bridge: AndroidDebugBridge? ->
            System.out.printf("[DEBUG] Bridge changed: %s%n", bridge)
        })

        AndroidDebugBridge.addDeviceChangeListener(object : IDeviceChangeListener {
            override fun deviceConnected(device: IDevice) {
                System.out.printf("[DEBUG] Device connected: %s%n", device.getSerialNumber())
            }

            override fun deviceDisconnected(device: IDevice) {
                System.out.printf("[DEBUG] Device disconnected: %s%n", device.getSerialNumber())
            }

            override fun deviceChanged(device: IDevice, changeMask: Int) {
                System.out.printf("[DEBUG] Device changed: %s (mask=%d)%n", device.getSerialNumber(), changeMask)
            }
        })
    }

    @kotlin.Throws(InterruptedException::class)
    private fun waitForInitialDeviceList(bridge: AndroidDebugBridge) {
        val deadline = System.nanoTime() + BRIDGE_READY_TIMEOUT.toNanos()
        var dots = 0
        while (!bridge.hasInitialDeviceList()) {
            if (System.nanoTime() > deadline) {
                println()
                throw IllegalStateException(
                    "Timed out waiting for ddmlib to populate the initial device list"
                )
            }
            if (dots++ % 10 == 0) {
                System.out.printf("[DEBUG] Waiting for device list (connected=%b)...%n", bridge.isConnected())
            }
            Thread.sleep(100)
        }
    }
}
