package com.example.yourheatmaps.service

import com.example.yourheatmaps.data.*
import java.util.TimeZone

data class PlaceNotificationContent(val title: String,val text: String)
fun currentPlaceNotification(state: CurrentPlaceContext, now: Long, active: Boolean,
  zone: TimeZone=TimeZone.getDefault()): PlaceNotificationContent {
  val sameDay=localDayBounds(now,zone).first==localDayBounds(state.observedAt,zone).first
  return PlaceNotificationContent(state.label(now,active),if(state.place==null) "Time here not yet confirmed" else
    "${formatDwellDuration(if(sameDay) state.durationMs else 0)} here today" +
      if(!active || !state.supported || now-state.supportedAt !in 0..PLACE_FIX_GAP_MS) " · last confirmed time" else "")
}
