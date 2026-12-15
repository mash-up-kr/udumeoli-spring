package udumeoli.tripphoto.trip.dto

/** 여행 국가 카드. 국가 자체와 하위 지역 기록을 묶고, 멤버별 가장 최근 업로드 사진을 보여 준다. */
data class VisitedCountryPayload(
    val countryCode: String,
    val memberCount: Int,
    val recordedMemberCount: Int,
    val slots: List<RegionMemberSlotPayload>,
    /** 국가 전체에 내 기록이 하나도 없으면 true. */
    val hasUnrecordedTrip: Boolean,
)
