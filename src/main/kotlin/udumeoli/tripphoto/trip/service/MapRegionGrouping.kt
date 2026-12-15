package udumeoli.tripphoto.trip.service

import udumeoli.tripphoto.region.RegionCodes

internal data class MapRegionGrouping(
    val countryCode: String = RegionCodes.KOREA,
    val provinceCode: (String) -> String? = { it.take(2) },
)
