package com.example.yourheatmaps.positioning

import java.security.MessageDigest
import kotlin.math.abs

data class RadioReading(val identifierHash: String, val rssi: Int, val elapsedNs: Long)
data class RadioFingerprint(val name: String, val signals: Map<String, Int>)

fun localRadioHash(salt: String, identifier: String): String = MessageDigest.getInstance("SHA-256")
  .digest((salt + ":" + identifier.lowercase()).toByteArray(Charsets.UTF_8))
  .joinToString("") { "%02x".format(it) }

/** Experimental surveyed context only. No single strongest AP/beacon can establish a room. */
fun matchRadioContext(readings: List<RadioReading>, fingerprints: List<RadioFingerprint>, nowNs: Long): String? {
  val fresh = readings.filter { nowNs-it.elapsedNs in 0..30_000_000_000L }.associate { it.identifierHash to it.rssi }
  val scores = fingerprints.mapNotNull { fingerprint ->
    val matches = fingerprint.signals.keys.intersect(fresh.keys)
    if (matches.size < 3 || matches.size.toDouble()/fingerprint.signals.size < 0.6) return@mapNotNull null
    fingerprint.name to matches.sumOf { abs(fresh.getValue(it)-fingerprint.signals.getValue(it)) }.toDouble()/matches.size
  }.sortedBy { it.second }
  val best = scores.firstOrNull() ?: return null
  if (best.second > 8 || (scores.size > 1 && scores[1].second-best.second < 5)) return null
  return best.first
}
