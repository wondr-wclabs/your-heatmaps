package com.example.yourheatmaps.service

import com.example.yourheatmaps.data.PLACE_FIX_GAP_MS
import com.example.yourheatmaps.data.PlacePresence
import com.example.yourheatmaps.data.db.NamedPlaceEntity

/** A fresh transition, not a repeated fix, startup replay or permission-toggle event. */
internal fun arrivalNoticePlace(result: PlacePresence, fixAt: Long, now: Long, lastPlaceId: Long): NamedPlaceEntity? =
  result.place?.takeIf { result.newlyConfirmed && now-fixAt in 0..PLACE_FIX_GAP_MS && it.id != lastPlaceId }
