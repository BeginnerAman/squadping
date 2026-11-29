package com.squadping.app.mesh

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import com.squadping.app.util.GeoRadarMath
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight BLE manufacturer-data proximity beacon & RSSI scanner.
 * Enables indoor & close-range "getting closer / arrived" signal strength tracking
 * without GPS or external servers. Fails gracefully on devices lacking BLE peripheral mode.
 */
class BleProximityTracker(
    private val context: Context,
    private val onPeerRssi: (riderIdHash: Int, rssiDbm: Int) -> Unit
) {
    companion object {
        private const val MANUFACTURER_ID = 0x5350 // 'SP'
    }

    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private var advertiser: BluetoothLeAdvertiser? = null
    private var scanner: BluetoothLeScanner? = null
    private var activeChannelHash: Int = 0
    private var isAdvertising = false
    private var isScanning = false
    private val rssiWindows = ConcurrentHashMap<Int, ArrayDeque<Int>>()

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
            isAdvertising = true
        }

        override fun onStartFailure(errorCode: Int) {
            isAdvertising = false
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val data = result.scanRecord?.getManufacturerSpecificData(MANUFACTURER_ID) ?: return
            if (data.size < 8) return
            val buf = ByteBuffer.wrap(data)
            val channelHash = buf.int
            val riderHash = buf.int
            if (channelHash == activeChannelHash) {
                val window = rssiWindows.getOrPut(riderHash) { ArrayDeque(5) }
                val smoothed = synchronized(window) {
                    if (window.size >= 5) window.removeFirst()
                    window.addLast(result.rssi)
                    GeoRadarMath.smoothRssi(window.toList()) ?: result.rssi
                }
                onPeerRssi(riderHash, smoothed)
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun start(channelHash: Int, selfRiderHash: Int, highPrecision: Boolean = false) {
        stop()
        val adapter = bluetoothManager?.adapter ?: return
        if (!adapter.isEnabled) return

        activeChannelHash = channelHash

        runCatching {
            val adv = adapter.bluetoothLeAdvertiser
            if (adv != null) {
                val payload = ByteBuffer.allocate(8)
                    .putInt(channelHash)
                    .putInt(selfRiderHash)
                    .array()

                val settings = AdvertiseSettings.Builder()
                    .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
                    .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
                    .setConnectable(false)
                    .build()

                val data = AdvertiseData.Builder()
                    .setIncludeDeviceName(false)
                    .addManufacturerData(MANUFACTURER_ID, payload)
                    .build()

                advertiser = adv
                adv.startAdvertising(settings, data, advertiseCallback)
            }
        }

        startScan(highPrecision)
    }

    @SuppressLint("MissingPermission")
    fun updatePrecision(highPrecision: Boolean) {
        if (!isScanning) return
        stopScan()
        startScan(highPrecision)
    }

    @SuppressLint("MissingPermission")
    private fun startScan(highPrecision: Boolean) {
        val adapter = bluetoothManager?.adapter ?: return
        if (!adapter.isEnabled) return

        runCatching {
            val bleScanner = adapter.bluetoothLeScanner ?: return
            val filter = ScanFilter.Builder()
                .setManufacturerData(MANUFACTURER_ID, ByteArray(0))
                .build()
            val settings = ScanSettings.Builder()
                .setScanMode(
                    if (highPrecision) ScanSettings.SCAN_MODE_LOW_LATENCY
                    else ScanSettings.SCAN_MODE_BALANCED
                )
                .build()

            scanner = bleScanner
            bleScanner.startScan(listOf(filter), settings, scanCallback)
            isScanning = true
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopScan() {
        if (isScanning) {
            runCatching { scanner?.stopScan(scanCallback) }
        }
        isScanning = false
        scanner = null
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        stopScan()
        if (isAdvertising) {
            runCatching { advertiser?.stopAdvertising(advertiseCallback) }
        }
        isAdvertising = false
        advertiser = null
        rssiWindows.clear()
    }
}
