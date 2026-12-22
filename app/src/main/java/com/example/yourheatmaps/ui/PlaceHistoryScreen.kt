package com.example.yourheatmaps.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.yourheatmaps.data.*
import com.example.yourheatmaps.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*

private data class HistoryLoad(val summary: PlaceHistorySummary? = null, val error: String? = null)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaceHistoryScreen(repository: PlaceHistoryRepository, initialDay: Long?, initialEnd: Long? = null, onBack: () -> Unit) {
  BackHandler(onBack = onBack)
  var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
  LaunchedEffect(Unit) { while (true) { delay(60_000); now = System.currentTimeMillis() } }
  val zone = TimeZone.getDefault()
  val today = localDayBounds(now, zone).first
  var range by rememberSaveable { mutableStateOf(if (initialDay == null) "Today" else "Day") }
  var day by rememberSaveable { mutableLongStateOf(initialDay?.coerceIn(1, now) ?: today) }
  var cutoff by rememberSaveable { mutableStateOf(initialEnd) }
  var calendar by rememberSaveable { mutableStateOf(false) }
  var filter by rememberSaveable { mutableStateOf<Long?>(null) }
  var retry by remember { mutableIntStateOf(0) }
  val start = when (range) {
    "All time" -> 0L
    "7 days" -> Calendar.getInstance(zone).apply { timeInMillis = today; add(Calendar.DAY_OF_YEAR, -6) }.timeInMillis
    "Day" -> localDayBounds(day, zone).first
    else -> today
  }
  val end = if (range == "Day") minOf(localDayBounds(day, zone).second, cutoff?.takeIf { it>start } ?: Long.MAX_VALUE)
    else localDayBounds(now, zone).second
  Surface(Modifier.fillMaxSize(), color = AtlasSheetBackground) {
    Column(Modifier.statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
      Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AtlasControl("Back to map", "back", onClick = onBack)
        Column(Modifier.weight(1f)) {
          Text("Place history", style = MaterialTheme.typography.headlineMedium)
          Text("Real stays. Time well accounted for.", style = MaterialTheme.typography.bodySmall, color = AppSecondaryText)
        }
      }
      AtlasSegments(listOf("Today", "7 days", "All time"), range, { it }, {
        range = it; filter = null; cutoff = null
      }, Modifier.fillMaxWidth())
      Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { calendar = true }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
          Text(if (range == "Today" || range == "Day") SimpleDateFormat("EEE, d MMM yyyy", LocalConfiguration.current.locales[0]).format(Date(start))
            else "$range · choose a date", color = AppText)
        }
        AtlasControl("Previous day", "back", onClick = {
          day = Calendar.getInstance(zone).apply { timeInMillis = if (range == "Day") start else today; add(Calendar.DAY_OF_YEAR,-1) }.timeInMillis
          range = "Day"; filter = null; cutoff = null
        })
        Spacer(Modifier.width(8.dp))
        AtlasControl("Next day", "chevron", enabled = range == "Day" && start < today, onClick = {
          day = Calendar.getInstance(zone).apply { timeInMillis = start; add(Calendar.DAY_OF_YEAR,1) }.timeInMillis
          range = "Day"; filter = null; cutoff = null
        })
      }
      if(cutoff!=null) Text("Report through ${SimpleDateFormat("HH:mm",LocalConfiguration.current.locales[0]).format(Date(end))} · choose Today for live totals",
        color=AppSecondaryText,style=MaterialTheme.typography.bodySmall)
      key(start, end, retry) {
        val flow = remember(start, end, retry) {
          repository.observe(start, end).map { HistoryLoad(it) }.catch { emit(HistoryLoad(error = "Couldn't read place history.")) }
            .flowOn(Dispatchers.IO)
        }
        val load by flow.collectAsStateWithLifecycle(initialValue = HistoryLoad())
        val summary = load.summary
        if (load.error != null) {
          Text(load.error!!, color = MaterialTheme.colorScheme.error)
          TextButton(onClick = { retry++ }) { Text("Retry") }
        } else if (summary == null) {
          CircularProgressIndicator(Modifier.padding(24.dp).size(28.dp))
        } else {
          val entries = summary.entries.filter { filter == null || it.stay.placeId == filter }
          LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
              AtlasCard {
                Text("Recorded time", color = AppSecondaryText, style = MaterialTheme.typography.bodyMedium)
                Text(formatDwellDuration(summary.recordedMs), style = MaterialTheme.typography.displaySmall)
                Text("${formatDwellDuration(summary.namedMs)} matched to places and areas", color = AppSecondaryText)
                Text("${formatDwellDuration(summary.unassignedMs)} not assigned to a place or confirmed travel",
                  color = AppSecondaryText, style = MaterialTheme.typography.bodySmall)
              }
            }
            item {
              AtlasCard(raised = true) {
                Text("Road & travel time",style=MaterialTheme.typography.titleMedium)
                Text(formatDwellDuration(summary.travelMs),style=MaterialTheme.typography.displaySmall)
                Text("GPS movement estimate · ${formatDwellDuration(summary.mappedRoadMs)} matched to named mapped roads",
                  color=AppSecondaryText,style=MaterialTheme.typography.bodySmall)
                Text("Only measured movement intervals count. Venue stays and missing fixes are excluded. Travel within a campus can overlap campus context; it is not extra recorded time. This is not proof that every journey was on a public road.",
                  color=AppSecondaryText,style=MaterialTheme.typography.bodySmall)
              }
            }
            item {
              Text("Place time uses confirmed GPS intervals, not the whole heat-grid cell. Missing fixes, uncertainty and pauses break a stay; unassigned time is not guessed.",
                color = AppSecondaryText, style = MaterialTheme.typography.bodySmall)
              if (summary.reconstructed) Text("Some retained fixes were matched to current saved/downloaded map boundaries. These entries are labelled Reconstructed; they are not historical boundary snapshots.",
                color = AppSecondaryText, style = MaterialTheme.typography.bodySmall)
              if (summary.sampleLimitReached) Text("Older reconstruction is limited to the latest 50,000 fixes in this range (raw fixes are retained for 30 days). Durable recorded place stays are not limited by that window.",
                color = AppSecondaryText, style = MaterialTheme.typography.bodySmall)
            }
            if (summary.places.isEmpty()) item {
              AtlasCard(raised = true) {
                Text("No confirmed place stays", style = MaterialTheme.typography.titleMedium)
                Text("Name a place or download real map names and building boundaries in Settings. Older grid-only visits cannot identify a place reliably.", color = AppSecondaryText)
              }
            }
            if (summary.places.isNotEmpty()) item { AtlasSectionLabel("Time by place · tap to filter") }
            items(summary.places, key = { "place-${it.placeId}" }) { place ->
              Surface(onClick = { filter = if (filter == place.placeId) null else place.placeId },
                color = if (filter == place.placeId) MaterialTheme.colorScheme.primaryContainer else AppSurface,
                shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(place.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Text(formatDwellDuration(place.durationMs), style = MaterialTheme.typography.bodyMedium)
                  }
                  LinearProgressIndicator(progress = { if (summary.namedMs <= 0) 0f else (place.durationMs.toDouble()/summary.namedMs).toFloat() },
                    modifier = Modifier.fillMaxWidth())
                  Text("${place.stays} recorded intervals", color = AppSecondaryText, style = MaterialTheme.typography.bodySmall)
                }
              }
            }
            item {
              AtlasSectionLabel(if (filter == null) "Visit history" else "Filtered visit history")
              if (filter != null) TextButton(onClick = { filter = null }) { Text("Show all places") }
            }
            items(entries.take(1000)) { entry ->
              AtlasCard {
                Text(entry.stay.placeName, style = MaterialTheme.typography.titleMedium)
                if(entry.stay.contextPath.isNotBlank()) Text("In ${entry.stay.contextPath}",color=AppSecondaryText)
                Text(historyInterval(entry.stay.startedAt, entry.stay.endedAt), color = AppSecondaryText,
                  style = MaterialTheme.typography.bodyMedium)
                Text(formatDwellDuration(entry.stay.endedAt-entry.stay.startedAt), style = MaterialTheme.typography.headlineSmall)
                Text(if (entry.reconstructed) "Reconstructed · current boundary" else "Recorded · boundary snapshot",
                  color = AppSecondaryText, style = MaterialTheme.typography.bodySmall)
                Text((if(entry.stay.boundaryJson!=null) "Mapped ${if(entry.stay.isVenue) "building/place" else "area"} boundary" else
                  "${entry.stay.radiusMeters.toInt()}m saved radius") + " · GPS estimate, not room detection",
                  color = AppSecondaryText, style = MaterialTheme.typography.bodySmall)
                if(entry.stay.source=="osm") Text("Name and boundary from OpenStreetMap",color=AppSecondaryText,
                  style=MaterialTheme.typography.bodySmall)
              }
            }
            if(summary.journeys.isNotEmpty()) item { AtlasSectionLabel("Measured travel intervals") }
            items(summary.journeys.take(200)) { trip -> AtlasCard {
              Text(trip.roadName ?: "Travel · road not identified",style=MaterialTheme.typography.titleMedium)
              Text(historyInterval(trip.startedAt,trip.endedAt),color=AppSecondaryText)
              Text(formatDwellDuration(trip.endedAt-trip.startedAt),style=MaterialTheme.typography.headlineSmall)
            } }
            if(summary.journeys.size>200) item { Text("Showing the latest 200 travel intervals; totals include all eligible travel.",color=AppSecondaryText) }
            if (entries.size > 1000) item { Text("Showing the latest 1,000 intervals. Totals include every recorded interval in this range. Choose a day to see a smaller list.", color = AppSecondaryText) }
          }
        }
      }
    }
  }
  if (calendar) {
    val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
      val local = Calendar.getInstance(zone).apply { timeInMillis = if (range == "Day") day else today }
      clear(); set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH))
    }
    val latest = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
      val local = Calendar.getInstance(zone).apply { timeInMillis = today }
      clear(); set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
    val picker = rememberDatePickerState(initialSelectedDateMillis = utc.timeInMillis,
      selectableDates = object : SelectableDates {
        override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis > 0 && utcTimeMillis <= latest
        override fun isSelectableYear(year: Int) = year <= Calendar.getInstance(zone).get(Calendar.YEAR)
      })
    DatePickerDialog(onDismissRequest = { calendar = false }, confirmButton = {
      TextButton(enabled = picker.selectedDateMillis?.let { it in 1..latest } == true, onClick = {
        picker.selectedDateMillis?.let { millis ->
          val selected = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = millis }
          val local = Calendar.getInstance(zone).apply { clear(); set(selected.get(Calendar.YEAR), selected.get(Calendar.MONTH), selected.get(Calendar.DAY_OF_MONTH)) }
          if (local.timeInMillis <= today) { day = local.timeInMillis.coerceAtLeast(1); range = "Day"; filter = null; cutoff=null }
        }
        calendar = false
      }) { Text("Show day") }
    }, dismissButton = { TextButton(onClick = { calendar = false }) { Text("Cancel") } }) { DatePicker(picker) }
  }
}

private fun historyInterval(start: Long, end: Long) = SimpleDateFormat("d MMM · HH:mm", Locale.getDefault()).let {
  "${it.format(Date(start))} — ${it.format(Date(end))}"
}
