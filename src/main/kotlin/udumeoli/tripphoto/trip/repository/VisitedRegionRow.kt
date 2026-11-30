package udumeoli.tripphoto.trip.repository

import udumeoli.tripphoto.trip.dto.RegionMemberSlotPayload

/** No rows means the viewer is absent; an unauthorized row keeps missing membership distinct. */
data class VisitedRegionRow(
    val authorized: Boolean,
    val region: VisitedRegionEntry?,
    val slot: RegionMemberSlotPayload?,
    val viewerRecorded: Boolean,
)

data class VisitedRegionEntry(
    val tripId: Long,
    val regionCode: String,
)
