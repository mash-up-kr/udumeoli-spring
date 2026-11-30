package udumeoli.tripphoto.trip.repository

import org.springframework.data.jdbc.repository.query.Modifying
import org.springframework.data.jdbc.repository.query.Query
import org.springframework.data.repository.ListCrudRepository
import udumeoli.tripphoto.trip.entity.TripImage
import java.time.LocalDateTime

interface TripImageRepository : ListCrudRepository<TripImage, Long> {
    fun findAllByImageIdIn(imageIds: Collection<Long>): List<TripImage>

    fun findAllByTripRecordId(tripRecordId: Long): List<TripImage>

    fun findAllByTripRecordIdIn(tripRecordIds: Collection<Long>): List<TripImage>

    // Bulk copy bypasses entity auditing, so creation timestamps are supplied explicitly.
    @Modifying
    @Query(
        """
        INSERT INTO trip_image (trip_record_id, image_id, image_date, created_at)
        SELECT target_record.id, i.image_id, i.image_date, :copiedAt
          FROM trip_image i
          JOIN trip_record source_record ON source_record.id = i.trip_record_id
          JOIN trip source_trip ON source_trip.id = source_record.trip_id
          JOIN trip target_trip ON target_trip.party_id = :targetPartyId
                               AND target_trip.region_code = source_trip.region_code
          JOIN trip_record target_record ON target_record.trip_id = target_trip.id
                                        AND target_record.service_user_id = source_record.service_user_id
         WHERE source_trip.party_id = :sourcePartyId
        """,
    )
    fun copyFromParty(
        sourcePartyId: Long,
        targetPartyId: Long,
        copiedAt: LocalDateTime,
    ): Int
}
