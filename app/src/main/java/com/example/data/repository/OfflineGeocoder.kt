package com.example.data.repository

import kotlin.math.abs

object OfflineGeocoder {

  private data class CityRegion(
    val name: String,
    val lat: Double,
    val lon: Double,
    val radiusDeg: Double,
  )

  private val indonesianRegions =
    listOf(
      CityRegion("Jakarta", -6.2088, 106.8456, 0.35),
      CityRegion("Bogor", -6.5971, 106.8060, 0.25),
      CityRegion("Depok", -6.4025, 106.7942, 0.15),
      CityRegion("Tangerang", -6.1783, 106.6319, 0.22),
      CityRegion("Bekasi", -6.2383, 106.9756, 0.22),
      CityRegion("Bandung", -6.9175, 107.6191, 0.32),
      CityRegion("Cirebon", -6.7320, 108.5523, 0.25),
      CityRegion("Semarang", -6.9667, 110.4167, 0.30),
      CityRegion("Solo", -7.5755, 110.8243, 0.25),
      CityRegion("Yogyakarta", -7.7956, 110.3695, 0.32),
      CityRegion("Magelang", -7.4797, 110.2177, 0.22),
      CityRegion("Malang", -7.9666, 112.6326, 0.32),
      CityRegion("Surabaya", -7.2575, 112.7521, 0.35),
      CityRegion("Banyuwangi", -8.2192, 114.3691, 0.35),
      CityRegion("Bali", -8.4095, 115.1889, 0.55),
      CityRegion("Lombok", -8.6500, 116.3249, 0.45),
      CityRegion("Medan", 3.5952, 98.6722, 0.35),
      CityRegion("Padang", -0.9471, 100.4172, 0.35),
      CityRegion("Palembang", -2.9761, 104.7754, 0.35),
      CityRegion("Lampung", -5.4292, 105.2610, 0.40),
      CityRegion("Pontianak", -0.0263, 109.3425, 0.35),
      CityRegion("Banjarmasin", -3.3194, 114.5908, 0.35),
      CityRegion("Balikpapan", -1.2379, 116.8529, 0.35),
      CityRegion("Makassar", -5.1477, 119.4327, 0.35),
      CityRegion("Manado", 1.4748, 124.8421, 0.35),
      CityRegion("Jayapura", -2.5916, 140.6690, 0.40),
    )

  fun resolveRegion(latitude: Double?, longitude: Double?): String {
    if (latitude == null || longitude == null) return ""
    var bestMatch: CityRegion? = null
    var bestScore = Double.MAX_VALUE
    for (region in indonesianRegions) {
      val dLat = abs(latitude - region.lat)
      val dLon = abs(longitude - region.lon)
      if (dLat <= region.radiusDeg && dLon <= region.radiusDeg) {
        val dist = dLat * dLat + dLon * dLon
        if (dist < bestScore) {
          bestScore = dist
          bestMatch = region
        }
      }
    }
    return bestMatch?.name.orEmpty()
  }
}
