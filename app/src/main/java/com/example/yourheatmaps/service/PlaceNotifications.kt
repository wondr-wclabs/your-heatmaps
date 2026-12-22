package com.example.yourheatmaps.service

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.example.yourheatmaps.commitEdit
import com.example.yourheatmaps.MainActivity
import com.example.yourheatmaps.R
import com.example.yourheatmaps.YourHeatmapsApplication
import com.example.yourheatmaps.data.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.*

const val EXTRA_HISTORY_DAY = "heatmark.history.day"
const val EXTRA_HISTORY_END = "heatmark.history.end"
private const val ARRIVAL_ID = 7301
private const val RECAP_ID = 7302
private const val ARRIVAL_CHANNEL = "heatmark-arrivals"
private const val RECAP_CHANNEL = "heatmark-daily-recap"

fun nextRecapTime(now: Long, zone: TimeZone = TimeZone.getDefault()): Long {
  val calendar = Calendar.getInstance(zone).apply {
    timeInMillis = now
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 5); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
  }
  if (calendar.timeInMillis <= now) calendar.add(Calendar.DAY_OF_YEAR, 1)
  return calendar.timeInMillis
}

class PlaceNotifications(private val context: Context) {
  private val preferences = context.getSharedPreferences("place_notifications", Context.MODE_PRIVATE)
  var arrivals: Boolean
    get() = preferences.getBoolean("arrivals", true)
    set(value) { check(preferences.commitEdit { putBoolean("arrivals", value) }); if (!value) manager.cancel(ARRIVAL_ID) }
  var dailyRecap: Boolean
    get() = preferences.getBoolean("daily", true)
    set(value) { check(preferences.commitEdit { putBoolean("daily", value) }); schedule(); if (!value) manager.cancel(RECAP_ID) }
  var reportMinutes: Int
    get() = preferences.getInt("report_minutes",22*60).coerceIn(0,1439)
    set(value) { require(value in 0..1439); check(preferences.commitEdit { putInt("report_minutes",value) }); schedule() }
  var todaySoFar: Boolean
    get() = preferences.getBoolean("report_today",true)
    set(value) { check(preferences.commitEdit { putBoolean("report_today",value) }); schedule() }
  private val manager get() = NotificationManagerCompat.from(context)
  fun canNotify(): Boolean = manager.areNotificationsEnabled() && (Build.VERSION.SDK_INT < 33 ||
    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

  fun presence(result: PlacePresence, fixAt: Long) {
    if (result.confirmedExit) preferences.edit { remove("last_place") }
    val place = arrivalNoticePlace(result, fixAt, System.currentTimeMillis(), preferences.getLong("last_place", -1)) ?: return
    // Mark presence even when alerts are disabled: enabling a toggle is not an arrival.
    preferences.edit { putLong("last_place", place.id) }
    if (!arrivals) return
    post(ARRIVAL_ID, ARRIVAL_CHANNEL, "Place arrivals", "Arrived at ${place.name}",
      "Confirmed boundary estimate from repeated GPS fixes. Not room-level positioning.", fixAt)
  }

  private fun post(id: Int, channel: String, channelName: String, title: String, text: String, day: Long, end: Long? = null): Boolean {
    if (!canNotify()) return false
    return try {
      if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(NotificationChannel(channel, channelName,
        NotificationManager.IMPORTANCE_DEFAULT).apply { description = "Private local Heatmark updates" })
      val intent = Intent(context, MainActivity::class.java).putExtra(EXTRA_HISTORY_DAY, day)
        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
      if(end!=null) intent.putExtra(EXTRA_HISTORY_END,end)
      val content = PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
      val public = NotificationCompat.Builder(context, channel).setSmallIcon(R.drawable.ic_tracking)
        .setContentTitle("Heatmark").setContentText("A private location update is available.").build()
      manager.notify(id, NotificationCompat.Builder(context, channel).setSmallIcon(R.drawable.ic_tracking)
        .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
        .setContentIntent(content).setAutoCancel(true).setOnlyAlertOnce(false)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(public).build())
      true
    } catch (_: SecurityException) { false }
      catch (_: Exception) { false } // Notification denial must never stop recording.
  }

  /** Inexact daily user notification, not an exact alarm or a second location collector. */
  fun schedule() {
    val alarm = context.getSystemService(AlarmManager::class.java) ?: return
    val pending = PendingIntent.getBroadcast(context, 7303, Intent(context, DailyPlaceRecapReceiver::class.java)
      .setAction("com.wondr.heatmark.DAILY_RECAP"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    if (!dailyRecap) { alarm.cancel(pending); return }
    runCatching { alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextReportTime(System.currentTimeMillis(),reportMinutes), pending) }
  }

  suspend fun reportDueDay(repository: PlaceHistoryRepository) {
    if (!dailyRecap || !canNotify()) return
    val window=dueReportWindow(System.currentTimeMillis(),reportMinutes,todaySoFar)
    val start=window.start; val end=window.end
    val key = "$start:$end:${window.dueAt}"
    if (preferences.getString("last_recap", null) == key) return
    val summary = repository.read(start, end)
    val placesText = if (summary.places.isEmpty()) "No place could be identified reliably."
      else summary.places.take(5).joinToString("\n") { "${it.name}: ${formatDwellDuration(it.durationMs)}" } +
        if (summary.reconstructed) "\nSome retained fixes were matched to current boundaries." else ""
    val cutoff=SimpleDateFormat("HH:mm",Locale.getDefault()).format(Date(end))
    val text="Road/travel: ${formatDwellDuration(summary.travelMs)} (GPS estimate).\n$placesText" +
      if(todaySoFar) "\nToday through $cutoff." else "\nPrevious completed day."
    val date = SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date(start))
    if (summary.recordedMs <= 0 || post(RECAP_ID, RECAP_CHANNEL, "Daily place recap", "Your day · $date", text, start, end))
      preferences.edit { putString("last_recap", key) }
  }

  fun clearHistoryState() {
    preferences.edit { remove("last_place").remove("last_recap") }
    manager.cancel(ARRIVAL_ID); manager.cancel(RECAP_ID)
  }
}

class DailyPlaceRecapReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action !in setOf("com.wondr.heatmark.DAILY_RECAP", Intent.ACTION_BOOT_COMPLETED,
        Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)) return
    val app = context.applicationContext as YourHeatmapsApplication
    val pending = goAsync()
    app.container.applicationScope.launch {
      try {
        withTimeout(8_000) {
          app.container.locationWriteMutex.withLock {
            if (!app.container.deletingTrackingData.value) app.container.placeNotifications.reportDueDay(app.container.placeHistory)
          }
        }
      } catch (cancelled: CancellationException) { throw cancelled }
      catch (_: Exception) { /* Keep history intact; retry on a later recap/launch. */ }
      finally { app.container.placeNotifications.schedule(); pending.finish() }
    }
  }
}
