package com.example.yourheatmaps.service

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.UserManager
import androidx.core.content.ContextCompat

/** BOOT_COMPLETED is after first unlock. No location history is moved into Direct Boot storage. */
class TrackingBootReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)) return
    val preferences = TrackingPreferences(context)
    fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    val foreground = granted(Manifest.permission.ACCESS_FINE_LOCATION) || granted(Manifest.permission.ACCESS_COARSE_LOCATION)
    val background = Build.VERSION.SDK_INT < 29 || granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    if (canResumeTracking(preferences.trackingRequested, preferences.resumeAfterBoot,
        context.getSystemService(UserManager::class.java)?.isUserUnlocked == true, foreground, background)) {
      LocationTrackingService.start(context, userInitiated = false)
    }
  }
}
