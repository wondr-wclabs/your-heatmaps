package com.example.yourheatmaps

import android.os.Bundle
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.view.WindowCompat
import com.example.yourheatmaps.theme.YourHeatmapsTheme
import com.example.yourheatmaps.ui.MapScreen
import com.example.yourheatmaps.ui.PlaceHistoryScreen
import com.example.yourheatmaps.ui.HeatmarkMapController
import com.example.yourheatmaps.service.EXTRA_HISTORY_DAY
import com.example.yourheatmaps.service.EXTRA_HISTORY_END

class MainActivity : ComponentActivity() {
  private var historyRequest by mutableStateOf<Long?>(null)
  private var historyEndRequest by mutableStateOf<Long?>(null)
  private fun consumeHistory(intent: Intent?) {
    historyRequest = readHistoryRequest(intent)
    historyEndRequest = intent?.getLongExtra(EXTRA_HISTORY_END,-1)?.takeIf {
      historyRequest != null && it > historyRequest!! && it <= System.currentTimeMillis()
    }
    intent?.removeExtra(EXTRA_HISTORY_DAY); intent?.removeExtra(EXTRA_HISTORY_END)
  }
  private fun readHistoryRequest(intent: Intent?): Long? = intent?.getLongExtra(EXTRA_HISTORY_DAY, -1)
    ?.takeIf { it > 0 && it <= System.currentTimeMillis() }
  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent); setIntent(intent)
    consumeHistory(intent)
  }
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    enableEdgeToEdge()
    consumeHistory(intent)
    setContent {
      YourHeatmapsTheme {
        val dark = isSystemInDarkTheme()
        SideEffect {
          WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
          }
        }
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
          val controller = remember { HeatmarkMapController() }
          var history by rememberSaveable { mutableStateOf(false) }
          var day by rememberSaveable { mutableStateOf<Long?>(null) }
          var reportEnd by rememberSaveable { mutableStateOf<Long?>(null) }
          LaunchedEffect(historyRequest) {
            historyRequest?.let { day = it; reportEnd = historyEndRequest; history = true; historyRequest = null }
          }
          if (history) key(day, reportEnd) {
            PlaceHistoryScreen((application as YourHeatmapsApplication).container.placeHistory, day,
              initialEnd = reportEnd,
              onBack = { history = false })
          }
          else MapScreen(sharedController = controller, onOpenHistory = { day = null; reportEnd = null; history = true })
        }
      }
    }
  }
}
