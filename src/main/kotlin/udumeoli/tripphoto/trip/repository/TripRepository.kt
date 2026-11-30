package udumeoli.tripphoto.trip.repository

import org.springframework.data.jdbc.repository.query.Modifying
import org.springframework.data.jdbc.repository.query.Query
import org.springframework.data.repository.ListCrudRepository
import udumeoli.tripphoto.trip.entity.Trip
import java.time.LocalDateTime

interface TripRepository : ListCrudRepository<Trip, Long> {
    fun findAllByPartyId(partyId: Long): List<Trip>

    /** 지역당 핀은 하나뿐이다(uq_trip_party_region). */
    fun findByPartyIdAndRegionCode(
        partyId: Long,
        regionCode: String,
    ): Trip?

    // Bulk copy bypasses entity auditing, so creation timestamps are supplied explicitly.
    @Modifying
    @Query(
        """
        INSERT INTO trip (party_id, region_code, created_by, created_at, updated_at)
        SELECT :targetPartyId, region_code, created_by, :copiedAt, :copiedAt
          FROM trip WHERE party_id = :sourcePartyId
        """,
    )
    fun copyFromParty(
        sourcePartyId: Long,
        targetPartyId: Long,
        copiedAt: LocalDateTime,
    ): Int
}
