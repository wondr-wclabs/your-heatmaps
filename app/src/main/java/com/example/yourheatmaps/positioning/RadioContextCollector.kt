package com.example.yourheatmaps.positioning

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.*
import android.content.*
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.ParcelUuid
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.example.yourheatmaps.data.db.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong

data class RadioSnapshot(val wifiStatus: String = "Disabled", val bleStatus: String = "Disabled",
  val freshWifiSignals: Int = 0, val beaconRssi: Int? = null, val experimentalContext: String? = null,
  val uwbSupported: Boolean = false, val rttSupported: Boolean = false)

/** Optional real scans. Wi-Fi remains passive except a user-requested survey scan. */
class RadioContextCollector(private val context: Context, private val dao: RadioDao,
  private val scope: CoroutineScope, val preferences: RadioPreferences) {
  private val epoch = AtomicLong()
  private val writes = Mutex()
  private val mutableState = MutableStateFlow(RadioSnapshot(
    uwbSupported = context.packageManager.hasSystemFeature("android.hardware.uwb"),
    rttSupported = context.packageManager.hasSystemFeature("android.hardware.wifi.rtt")))
  val state = mutableState.asStateFlow()
  private val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
  private var readings = emptyList<RadioReading>()
  private var fingerprints = emptyList<RadioFingerprint>()
  private var receiver: BroadcastReceiver? = null
  private var scanner: BluetoothLeScanner? = null
  private var callback: ScanCallback? = null
  private var job: Job? = null
  @Volatile private var active = false
  private var beaconAt = 0L
  private fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
  private fun locationOn(): Boolean {
    val manager = context.getSystemService(LocationManager::class.java) ?: return false
    return if (Build.VERSION.SDK_INT >= 28) manager.isLocationEnabled else
      manager.isProviderEnabled(LocationManager.GPS_PROVIDER) || manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
  }
  private fun wifiAllowed() = granted(Manifest.permission.ACCESS_FINE_LOCATION) && locationOn()
  private fun bleAllowed() = wifiAllowed() && (Build.VERSION.SDK_INT < 31 || granted(Manifest.permission.BLUETOOTH_SCAN))
  @Synchronized fun start() {
    stop()
    if (!preferences.wifiEnabled && !preferences.bleEnabled) return
    val token = epoch.incrementAndGet(); active = true
    val previous = job
    job = scope.launch(Dispatchers.Main.immediate) {
      previous?.join()
      if (!active || epoch.get() != token) return@launch
      try {
        fingerprints = withContext(Dispatchers.IO) { dao.fingerprints() }.groupBy { it.contextName }
          .map { (name, rows) -> RadioFingerprint(name, rows.associate { it.identifierHash to it.rssi }) }
        if (!active || epoch.get() != token) return@launch
        if (preferences.wifiEnabled) {
          receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
              if (active && epoch.get() == token) readWifi(token)
            }
          }
          ContextCompat.registerReceiver(context, receiver, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION),
            ContextCompat.RECEIVER_EXPORTED) // System broadcasts; never trust contents, read platform results instead.
          readWifi(token)
        }
        var nextBle = 0L
        var stopBleAt = 0L
        while (active && epoch.get() == token) {
          val now = SystemClock.elapsedRealtimeNanos()
          val fresh = readings.filter { now-it.elapsedNs in 0..30_000_000_000L }
          mutableState.value = mutableState.value.copy(freshWifiSignals = fresh.size,
            experimentalContext = if (wifiAllowed()) matchRadioContext(fresh, fingerprints, now) else null,
            beaconRssi = mutableState.value.beaconRssi?.takeIf { now-beaconAt in 0..15_000_000_000L },
            wifiStatus = if (fresh.isEmpty() && mutableState.value.wifiStatus == "Fresh passive scan")
              "Stale; waiting for system scan" else mutableState.value.wifiStatus)
          if (preferences.wifiEnabled && !wifiAllowed()) {
            readings = emptyList()
            mutableState.value = mutableState.value.copy(wifiStatus = "Needs precise location and enabled location services", freshWifiSignals = 0)
          }
          if (preferences.bleEnabled && now >= nextBle) {
            startBle(token); nextBle = now+60_000_000_000L; stopBleAt = now+10_000_000_000L
          }
          if (scanner != null && (now >= stopBleAt || !bleAllowed())) stopBle()
          if (preferences.bleEnabled && !bleAllowed()) mutableState.value = mutableState.value.copy(
            bleStatus = "Needs Bluetooth scan and precise location access", beaconRssi = null)
          else if (scanner == null && mutableState.value.beaconRssi == null && beaconAt != 0L)
            mutableState.value = mutableState.value.copy(bleStatus = "Configured beacon stale; waiting for next burst")
          delay(1000)
        }
      } catch (cancelled: CancellationException) { throw cancelled
      } catch (_: Exception) {
        if (epoch.get() == token) mutableState.value = mutableState.value.copy(wifiStatus = "Radio context unavailable", bleStatus = "Radio context unavailable")
      } finally {
        // stop() already detached platform resources. A new generation is never touched here.
        if (epoch.get() == token) { detach(); active = false }
      }
    }
  }
  @SuppressLint("MissingPermission")
  private fun readWifi(token: Long) {
    if (!wifiAllowed() || epoch.get() != token || !active) {
      mutableState.value = mutableState.value.copy(wifiStatus = "Needs precise location and enabled location services")
      return
    }
    try {
      val now = SystemClock.elapsedRealtimeNanos()
      readings = wifi?.scanResults.orEmpty().filter { now-it.timestamp*1000 in 0..30_000_000_000L }
        .filter { it.BSSID?.matches(Regex("(?:[0-9a-fA-F]{2}:){5}[0-9a-fA-F]{2}")) == true && it.BSSID != "00:00:00:00:00:00" }
        .take(128).map { RadioReading(localRadioHash(preferences.salt, it.BSSID), it.level, it.timestamp*1000) }
        .distinctBy { it.identifierHash }
      mutableState.value = mutableState.value.copy(wifiStatus = if (readings.isEmpty()) "Waiting for fresh system scan" else "Fresh passive scan")
    } catch (_: SecurityException) {
      readings = emptyList(); mutableState.value = mutableState.value.copy(wifiStatus = "Wi-Fi permission required")
    }
  }
  @SuppressLint("MissingPermission")
  fun requestWifiSurveyScan(): Boolean {
    if (!active || !preferences.wifiEnabled || !wifiAllowed()) return false
    @Suppress("DEPRECATION") val accepted = runCatching { wifi?.startScan() == true }.getOrDefault(false)
    if (!accepted) mutableState.value = mutableState.value.copy(wifiStatus = "Scan throttled or unavailable; wait for system scan")
    return accepted
  }
  suspend fun survey(name: String): Boolean {
    val token = epoch.get()
    val clean = name.trim()
    if (clean.length !in 1..60 || !active || !wifiAllowed()) return false
    val now = SystemClock.elapsedRealtimeNanos()
    val fresh = readings.filter { now-it.elapsedNs in 0..30_000_000_000L }
    if (fresh.size < 3) return false
    return writes.withLock {
      if (!active || epoch.get() != token) return@withLock false
      dao.replace(clean, fresh.map { RadioFingerprintEntity(clean, it.identifierHash, it.rssi, System.currentTimeMillis()) })
      fingerprints = dao.fingerprints().groupBy { it.contextName }.map { (label, rows) ->
        RadioFingerprint(label, rows.associate { it.identifierHash to it.rssi }) }
      true
    }
  }
  @SuppressLint("MissingPermission")
  private fun startBle(token: Long) {
    if (!bleAllowed()) {
      mutableState.value = mutableState.value.copy(bleStatus = "Needs Bluetooth scan and precise location access"); return
    }
    val uuid = runCatching { ParcelUuid.fromString(preferences.beaconService) }.getOrNull()
    if (uuid == null) { mutableState.value = mutableState.value.copy(bleStatus = "Configure a service-advertising beacon UUID first"); return }
    try {
      scanner = context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner
      if (scanner == null) { mutableState.value = mutableState.value.copy(bleStatus = "Bluetooth off or unavailable"); return }
      val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
          if (!active || epoch.get() != token || !bleAllowed() || result.scanRecord?.serviceUuids?.contains(uuid) != true) return
          if (SystemClock.elapsedRealtimeNanos()-result.timestampNanos !in 0..15_000_000_000L) return
          beaconAt = result.timestampNanos
          mutableState.value = mutableState.value.copy(beaconRssi = result.rssi, bleStatus = "Configured beacon observed · RSSI is not position")
        }
        override fun onScanFailed(errorCode: Int) {
          if (active && epoch.get() == token) mutableState.value = mutableState.value.copy(bleStatus = "Scan failed ($errorCode)")
        }
      }
      callback = scanCallback
      scanner!!.startScan(listOf(ScanFilter.Builder().setServiceUuid(uuid).build()),
        ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_POWER).build(), scanCallback)
      mutableState.value = mutableState.value.copy(bleStatus = "Filtered beacon scan · 10s / minute")
    } catch (_: Exception) { stopBle(); mutableState.value = mutableState.value.copy(bleStatus = "Bluetooth scan unavailable") }
  }
  @SuppressLint("MissingPermission") private fun stopBle() {
    callback?.let { runCatching { scanner?.stopScan(it) } }; scanner = null; callback = null
  }
  private fun detach() {
    receiver?.let { runCatching { context.unregisterReceiver(it) } }; receiver = null
    stopBle()
  }
  @Synchronized fun stop() {
    active = false; epoch.incrementAndGet(); detach()
    readings = emptyList(); fingerprints = emptyList(); beaconAt = 0
    mutableState.value = mutableState.value.copy(wifiStatus = "Disabled / tracking paused", bleStatus = "Disabled / tracking paused",
      freshWifiSignals = 0, beaconRssi = null, experimentalContext = null)
  }
  suspend fun stopAndDrain() { stop(); job?.join(); writes.withLock { } }
}
