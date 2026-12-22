package com.example.yourheatmaps.ui

import android.graphics.drawable.AdaptiveIconDrawable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.yourheatmaps.R
import com.example.yourheatmaps.theme.YourHeatmapsTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ThemeAndIconTest {
  @get:Rule val compose = createComposeRule()
  @Test fun themeSwitchUpdatesRenderedContentAndSemanticColors() {
    val dark = mutableStateOf(false)
    var background = Color.Transparent
    var text = Color.Transparent
    compose.setContent {
      YourHeatmapsTheme(darkTheme = dark.value) {
        val scheme = MaterialTheme.colorScheme
        SideEffect { background = scheme.background; text = scheme.onSurface }
        Surface(Modifier.fillMaxSize(), color = scheme.background) {
          Text(if (dark.value) "Dark appearance" else "Light appearance")
        }
      }
    }
    compose.onNodeWithText("Light appearance").assertIsDisplayed()
    compose.runOnIdle {
      assertEquals(0xFFF1F5F4.toInt(), background.toArgb())
      assertEquals(0xFF1D2B32.toInt(), text.toArgb())
      dark.value = true
    }
    compose.onNodeWithText("Dark appearance").assertIsDisplayed()
    compose.runOnIdle {
      assertEquals(0xFF09090B.toInt(), background.toArgb())
      assertEquals(0xFFEEF0F4.toInt(), text.toArgb())
    }
  }
  @Test fun launcherLoadsHeatmarkAdaptiveArtwork() {
    val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    val info = context.packageManager.getApplicationInfo(context.packageName, 0)
    assertEquals(R.mipmap.heatmark_launcher, info.icon)
    // HONOR may wrap/flatten PackageManager icons for its launcher theme.
    // Validate the declared adaptive asset and then the actual package-loaded artwork.
    assertTrue(context.getDrawable(info.icon) is AdaptiveIconDrawable)
    val icon = info.loadIcon(context.packageManager)
    val bitmap = android.graphics.Bitmap.createBitmap(108, 108, android.graphics.Bitmap.Config.ARGB_8888)
    icon.setBounds(0, 0, 108, 108)
    icon.draw(android.graphics.Canvas(bitmap))
    val colors = IntArray(108 * 108)
    bitmap.getPixels(colors, 0, 108, 0, 0, 108, 108)
    assertTrue("Loaded icon must retain a warm Heatmark core", colors.any {
      android.graphics.Color.red(it) > 220 && android.graphics.Color.green(it) > 150 && android.graphics.Color.blue(it) < 140
    })
    assertFalse(colors.any { it == android.graphics.Color.parseColor("#3DDC84") })
  }
}
