package udumeoli.tripphoto.trip.repository

import org.springframework.data.jdbc.repository.query.Modifying
import org.springframework.data.jdbc.repository.query.Query
import org.springframework.data.repository.ListCrudRepository
import udumeoli.tripphoto.trip.entity.Trip
import java.time.LocalDateTime

interface TripRepository : ListCrudRepository<Trip, Long> {
    @Query(
        value = """
            WITH ranked_images AS (
                SELECT link.trip_record_id, link.image_id,
                       ROW_NUMBER() OVER (
                           PARTITION BY link.trip_record_id
                           ORDER BY TRUNC(link.image_date) DESC NULLS LAST, link.id DESC
                       ) AS image_rank
                  FROM trip_image link
                  JOIN trip_record source_record ON source_record.id = link.trip_record_id
                  JOIN trip source_trip ON source_trip.id = source_record.trip_id
                 WHERE source_trip.party_id = :partyId
            )
            SELECT mine.id AS membership_id, t.id AS trip_id, t.region_code,
                   member_user.id AS member_id, member_user.nickname AS member_nickname,
                   member_user.profile_image AS member_profile_image,
                   CASE WHEN r.service_user_id = :currentUserId THEN 1 ELSE 0 END AS viewer_recorded,
                   i.id AS image_id, i.object_key, i.original_url, i.thumbnail_url, i.encrypted_key,
                   i.uploader_id AS image_uploader_id, i.created_at AS image_created_at,
                   uploader.id AS uploader_id, uploader.nickname AS uploader_nickname,
                   uploader.profile_image AS uploader_profile_image
              FROM service_user viewer
              LEFT JOIN party_member mine ON mine.service_user_id = viewer.id AND mine.party_id = :partyId
              LEFT JOIN trip t ON t.party_id = mine.party_id
              LEFT JOIN party_member membership ON membership.party_id = mine.party_id
              LEFT JOIN service_user member_user ON member_user.id = membership.service_user_id
              LEFT JOIN trip_record r ON r.trip_id = t.id AND r.service_user_id = membership.service_user_id
              LEFT JOIN ranked_images latest ON latest.trip_record_id = r.id AND latest.image_rank = 1
              LEFT JOIN image i ON i.id = latest.image_id
              LEFT JOIN service_user uploader ON uploader.id = i.uploader_id
             WHERE viewer.id = :currentUserId
             ORDER BY t.created_at DESC NULLS LAST, t.id DESC NULLS LAST,
                      membership.created_at ASC NULLS FIRST, membership.id ASC NULLS LAST
        """,
        rowMapperRef = "visitedRegionRowMapper",
    )
    fun findVisitedRegionRows(
        currentUserId: Long,
        partyId: Long,
    ): List<VisitedRegionRow>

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
