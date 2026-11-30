package udumeoli.tripphoto.trip.service

import udumeoli.tripphoto.image.entity.Image
import udumeoli.tripphoto.trip.entity.TripImage
import udumeoli.tripphoto.trip.entity.TripRecord
import java.time.LocalDate

/**
 * [TripRecordReader]가 한 번에 읽어 온 기록·사진을 조회 화면이 쓰기 좋게 색인해 둔 묶음.
 *
 * 여행 목록·상세([TripQueryService.trips])에서 여행 → 멤버별 기록 → 사진 순으로 읽는다.
 * 지역 카드는 별도 JOIN 조회를 사용한다.
 *
 * 원본 [TripImage]는 밖으로 내보내지 않고, 사진 선택 규칙에 따라 [Image]로 바꿔서 돌려준다.
 */
class TripRecordBundle(
    records: List<TripRecord>,
    tripImages: List<TripImage>,
    private val imagesById: Map<Long, Image>,
) {
    private val recordsByTripId = records.groupBy { it.tripId }
    private val tripImagesByRecordId = tripImages.groupBy { it.tripRecordId }
    private val tripIdsByMemberId = records.groupBy({ it.serviceUserId }, { it.tripId })

    /** 기록을 남긴 멤버 id (팟을 떠난 멤버도 포함될 수 있다) */
    val recordedMemberIds: Set<Long> = tripIdsByMemberId.keys

    val uploaderIds: Set<Long> = imagesById.values.mapNotNullTo(mutableSetOf()) { it.uploaderId }

    fun recordsOf(tripId: Long): List<TripRecord> = recordsByTripId[tripId].orEmpty()

    /** [정책] 기록 1건에 사진 1장. 과거 데이터로 여러 장이 붙어 있으면 가장 최신 것을 쓴다. */
    fun imageOfRecord(recordId: Long): Image? =
        tripImagesByRecordId[recordId]
            .orEmpty()
            .minWithOrNull(LATEST)
            ?.let { imagesById[it.imageId] }

    companion object {
        val EMPTY = TripRecordBundle(emptyList(), emptyList(), emptyMap())

        // 촬영일 최신순 — 촬영일 미상은 맨 뒤로, 동률이면 나중에 등록된 사진이 앞으로
        private val LATEST: Comparator<TripImage> =
            compareByDescending<TripImage> { it.imageDate ?: LocalDate.MIN }
                .thenByDescending { it.id ?: 0L }
    }
}
