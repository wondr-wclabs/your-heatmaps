package com.example.yourheatmaps.service

import android.content.Context

/** User intent survives process death and reboot. An explicit pause must also survive them. */
class TrackingPreferences(context: Context) {
  private val preferences = context.applicationContext.getSharedPreferences("tracking", Context.MODE_PRIVATE)
  var trackingRequested: Boolean
    get() = preferences.getBoolean("tracking_requested", true)
    set(value) { check(preferences.edit().putBoolean("tracking_requested", value).commit()) }
  var resumeAfterBoot: Boolean
    get() = preferences.getBoolean("resume_after_boot", true)
    set(value) { check(preferences.edit().putBoolean("resume_after_boot", value).commit()) }
}

/** Pure policy, independently tested. Never bypass Android permission or paused-user intent. */
fun canResumeTracking(trackingRequested: Boolean, resumeAfterBoot: Boolean,
  unlocked: Boolean, foregroundLocationGranted: Boolean, backgroundLocationGranted: Boolean): Boolean =
  trackingRequested && resumeAfterBoot && unlocked && foregroundLocationGranted && backgroundLocationGranted
