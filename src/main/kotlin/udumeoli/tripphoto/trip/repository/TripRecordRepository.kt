package udumeoli.tripphoto.trip.repository

import org.springframework.data.jdbc.repository.query.Modifying
import org.springframework.data.jdbc.repository.query.Query
import org.springframework.data.repository.ListCrudRepository
import udumeoli.tripphoto.trip.entity.TripRecord
import java.time.LocalDateTime

interface TripRecordRepository : ListCrudRepository<TripRecord, Long> {
    fun findAllByTripId(tripId: Long): List<TripRecord>

    fun findAllByTripIdIn(tripIds: Collection<Long>): List<TripRecord>

    fun findByTripIdAndServiceUserId(
        tripId: Long,
        serviceUserId: Long,
    ): TripRecord?

    // Bulk copy bypasses entity auditing, so creation timestamps are supplied explicitly.
    @Modifying
    @Query(
        """
        INSERT INTO trip_record (trip_id, service_user_id, keyword, comment_text, created_at, updated_at)
        SELECT target_trip.id, r.service_user_id, r.keyword, r.comment_text, :copiedAt, :copiedAt
          FROM trip_record r
          JOIN trip source_trip ON source_trip.id = r.trip_id
          JOIN trip target_trip ON target_trip.party_id = :targetPartyId
                               AND target_trip.region_code = source_trip.region_code
         WHERE source_trip.party_id = :sourcePartyId
        """,
    )
    fun copyFromParty(
        sourcePartyId: Long,
        targetPartyId: Long,
        copiedAt: LocalDateTime,
    ): Int
}
