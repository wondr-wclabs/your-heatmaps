package com.example.yourheatmaps.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.yourheatmaps.theme.*

/** Original Quiet Atlas surfaces: soft geometry and spacing, not outlined boxes. */
@Composable
fun AtlasCard(modifier: Modifier = Modifier, raised: Boolean = false,
  content: @Composable ColumnScope.() -> Unit) {
  Surface(modifier, shape = RoundedCornerShape(AtlasTokens.cardRadius),
    color = if (raised) AppRaisedSurface else AppSurface, shadowElevation = if (raised) 0.dp else 4.dp) {
    Column(Modifier.padding(AtlasTokens.cardPadding), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
  }
}

@Composable
fun AtlasGroup(content: @Composable ColumnScope.() -> Unit) {
  Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(AtlasTokens.groupRadius), color = AppSurface) {
    Column(content = content)
  }
}

@Composable
fun AtlasDivider() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = AppBorder)

@Composable
fun AtlasSectionLabel(text: String) {
  Text(text, modifier = Modifier.padding(start = 4.dp, top = 8.dp),
    style = MaterialTheme.typography.labelMedium, color = AppSecondaryText)
}

/** Entire row is one switch target; the decorative trailing switch has no duplicate action. */
@Composable
fun AtlasToggleRow(title: String, description: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
  Row(Modifier.fillMaxWidth().heightIn(min = 72.dp)
    .toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
    .padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(title, style = MaterialTheme.typography.bodyLarge, color = AppText)
      Text(description, style = MaterialTheme.typography.bodySmall, color = AppSecondaryText)
    }
    Switch(checked, onCheckedChange = null)
  }
}

@Composable
fun AtlasActionRow(title: String, description: String, icon: String = "locate",
  destructive: Boolean = false, onClick: () -> Unit) {
  Surface(onClick = onClick, color = Color.Transparent, modifier = Modifier.fillMaxWidth()) {
    Row(Modifier.heightIn(min = 72.dp).padding(16.dp), verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      val tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
      Box(Modifier.size(36.dp).background(tint.copy(alpha = .09f), RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center) { AtlasGlyph(icon, tint) }
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = if (destructive) tint else AppText, style = MaterialTheme.typography.bodyLarge)
        Text(description, color = AppSecondaryText, style = MaterialTheme.typography.bodySmall)
      }
      AtlasGlyph("chevron", AppSecondaryText)
    }
  }
}

@Composable
fun AtlasControl(label: String, icon: String, active: Boolean = false, enabled: Boolean = true,
  rotation: Float = 0f, onClick: () -> Unit) {
  Surface(shape = CircleShape, color = if (active) MaterialTheme.colorScheme.primaryContainer else AppSurface,
    shadowElevation = 3.dp) {
    IconButton(onClick, enabled = enabled, modifier = Modifier.size(AtlasTokens.touchTarget)
      .semantics { contentDescription = label }) {
      AtlasGlyph(icon, if (!enabled) AppSecondaryText.copy(alpha = .5f)
        else if (active) MaterialTheme.colorScheme.primary else AppText, rotation)
    }
  }
}

@Composable
fun <T> AtlasSegments(options: List<T>, selected: T, label: (T) -> String,
  onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
  Surface(modifier, shape = RoundedCornerShape(28.dp), color = AppRaisedSurface, shadowElevation = 2.dp) {
    Row(Modifier.padding(4.dp).selectableGroup()) {
      options.forEach { option ->
        val chosen = option == selected
        val fill by animateColorAsState(if (chosen) AtlasSelectedSurface else Color.Transparent,
          tween(AtlasTokens.transitionMillis), label = "Range selection")
        Box(Modifier.weight(1f).heightIn(min = AtlasTokens.touchTarget)
          .clip(CircleShape)
          .background(fill, CircleShape)
          .selectable(chosen, role = Role.Tab, onClick = { onSelect(option) })
          .padding(horizontal = 8.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
          Text(label(option), color = if (chosen) AppText else AppSecondaryText,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal)
        }
      }
    }
  }
}

/** Native Android sheet/back handling, shared title, explicit dismiss action and scrolling. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AtlasSheet(title: String, subtitle: String, onDismiss: () -> Unit,
  content: @Composable ColumnScope.() -> Unit) {
  ModalBottomSheet(onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor = AtlasSheetBackground, shape = RoundedCornerShape(topStart = AtlasTokens.sheetRadius,
      topEnd = AtlasTokens.sheetRadius), tonalElevation = 0.dp) {
    Column(Modifier.fillMaxWidth().fillMaxHeight(.9f)) {
      Row(Modifier.fillMaxWidth().padding(horizontal = AtlasTokens.screenInset),
        verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(title, style = MaterialTheme.typography.headlineMedium, color = AppText)
          Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = AppSecondaryText)
        }
        AtlasControl("Close $title", "close", onClick = onDismiss)
      }
      Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = AtlasTokens.screenInset)
        .padding(top = 24.dp, bottom = 24.dp).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
    }
  }
}

@Composable
fun AtlasGlyph(icon: String, color: Color, bearing: Float = 0f) {
  Canvas(Modifier.size(AtlasTokens.iconSize)) {
    val s = size.width / 24f
    fun p(x: Float, y: Float) = Offset(x * s, y * s)
    fun line(x: Float, y: Float, a: Float, b: Float) = drawLine(color, p(x, y), p(a, b), 1.7f * s)
    when (icon) {
      "plus", "minus" -> { line(5f,12f,19f,12f); if (icon == "plus") line(12f,5f,12f,19f) }
      "close" -> { line(6f,6f,18f,18f); line(18f,6f,6f,18f) }
      "chevron" -> { line(9f,6f,15f,12f); line(15f,12f,9f,18f) }
      "back" -> { line(15f,6f,9f,12f); line(9f,12f,15f,18f) }
      "history" -> { drawCircle(color, 9*s, style=Stroke(1.7f*s)); line(12f,6f,12f,12f); line(12f,12f,16f,14f) }
      "pause" -> {
        drawRoundRect(color, p(5f,4f), androidx.compose.ui.geometry.Size(4*s,16*s),
          androidx.compose.ui.geometry.CornerRadius(s), style = Stroke(1.7f*s))
        drawRoundRect(color, p(15f,4f), androidx.compose.ui.geometry.Size(4*s,16*s),
          androidx.compose.ui.geometry.CornerRadius(s), style = Stroke(1.7f*s))
      }
      "play" -> drawPath(Path().apply { moveTo(6*s,3*s); lineTo(21*s,12*s); lineTo(6*s,21*s); close() },
        color, style = Stroke(1.7f*s))
      "layers" -> {
        drawPath(Path().apply { moveTo(12*s,3*s); lineTo(22*s,9*s); lineTo(12*s,15*s); lineTo(2*s,9*s); close() },color,style=Stroke(1.7f*s))
        line(3f,13f,12f,18f); line(12f,18f,21f,13f); line(3f,17f,12f,22f); line(12f,22f,21f,17f)
      }
      "compass" -> rotate(-bearing) {
        drawPath(Path().apply { moveTo(3*s,3*s); lineTo(21*s,10*s); lineTo(13*s,13*s); lineTo(10*s,21*s); close() },
          color,style=Stroke(1.7f*s))
      }
      "settings" -> {
        drawCircle(color,6*s,style=Stroke(1.7f*s)); drawCircle(color,2*s,style=Stroke(1.7f*s))
        repeat(8) { n -> rotate(n*45f) { line(12f,2f,12f,5f) } }
      }
      "download" -> { line(12f,3f,12f,15f); line(7f,10f,12f,15f); line(12f,15f,17f,10f)
        line(4f,17f,4f,21f); line(4f,21f,20f,21f); line(20f,21f,20f,17f) }
      else -> {
        drawCircle(color,7*s,style=Stroke(1.7f*s)); drawCircle(color,2*s)
        line(12f,1f,12f,5f); line(12f,19f,12f,23f); line(1f,12f,5f,12f); line(19f,12f,23f,12f)
      }
    }
  }
}
