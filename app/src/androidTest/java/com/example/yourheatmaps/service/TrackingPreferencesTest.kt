package com.example.yourheatmaps.service

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class TrackingPreferencesTest {
  @Test fun pauseAndRebootChoiceSurviveNewPreferenceInstances() {
    val base = ApplicationProvider.getApplicationContext<Context>()
    val name = "tracking-preferences-test-${UUID.randomUUID()}"
    val context = object : ContextWrapper(base) {
      override fun getApplicationContext(): Context = this
      override fun getSharedPreferences(ignored: String, mode: Int) = base.getSharedPreferences(name, mode)
    }
    try {
      val first = TrackingPreferences(context)
      assertTrue(first.trackingRequested)
      assertTrue(first.resumeAfterBoot)
      first.trackingRequested = false
      assertFalse(TrackingPreferences(context).trackingRequested)
      first.resumeAfterBoot = false
      val reopened = TrackingPreferences(context)
      assertFalse(reopened.resumeAfterBoot)
      reopened.trackingRequested = true
      assertTrue(TrackingPreferences(context).trackingRequested)
      assertFalse(TrackingPreferences(context).resumeAfterBoot)
    } finally {
      base.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
      if (android.os.Build.VERSION.SDK_INT >= 24) base.deleteSharedPreferences(name)
    }
  }
}
