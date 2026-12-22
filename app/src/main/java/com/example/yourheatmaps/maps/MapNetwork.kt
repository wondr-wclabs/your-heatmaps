package com.example.yourheatmaps.maps

import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import org.maplibre.android.module.http.HttpRequestUtil
import java.util.concurrent.TimeUnit

/** A small download concurrency budget prevents glyph/tile bursts on mobile data. */
internal object MapNetwork {
  val client: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .dispatcher(Dispatcher().apply { maxRequests = 8; maxRequestsPerHost = 4 })
      .connectTimeout(20, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
      .callTimeout(60, TimeUnit.SECONDS).build()
  }
  private val configured by lazy {
    HttpRequestUtil.setOkHttpClient(client)
    true
  }
  fun configure() { check(configured) }
}
