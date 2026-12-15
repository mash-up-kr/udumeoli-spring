package udumeoli.tripphoto.trip.repository

import org.springframework.beans.factory.annotation.Value
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Component
import udumeoli.tripphoto.image.dto.ImagePayload
import udumeoli.tripphoto.image.dto.toPayload
import udumeoli.tripphoto.image.entity.Image
import udumeoli.tripphoto.trip.dto.RegionMemberSlotPayload
import udumeoli.tripphoto.user.dto.UserPayload
import udumeoli.tripphoto.user.entity.ServiceUser
import java.sql.ResultSet

/** Explicit DTO construction shares the image URL policy without reflective entity hydration. */
@Component("visitedRegionRowMapper")
class VisitedRegionRowMapper(
    @Value("\${app.api-base-url}") private val apiBaseUrl: String,
) : RowMapper<VisitedRegionRow> {
    override fun mapRow(
        rs: ResultSet,
        rowNum: Int,
    ): VisitedRegionRow {
        rs.getLong("membership_id")
        val authorized = !rs.wasNull()
        val tripId = rs.getLong("trip_id")
        if (!authorized || rs.wasNull()) return VisitedRegionRow(authorized, null, null, false)
        val member = member(rs)
        return VisitedRegionRow(
            authorized = true,
            region = VisitedRegionEntry(tripId, rs.getString("region_code")),
            slot = member?.let { RegionMemberSlotPayload(it, image(rs)) },
            viewerRecorded = rs.getInt("viewer_recorded") != 0,
        )
    }

    private fun member(rs: ResultSet): UserPayload? {
        val id = rs.getLong("member_id")
        if (rs.wasNull()) return null
        return UserPayload(
            id,
            rs.getString("member_nickname"),
            rs.getLong("member_profile_image"),
            defaultCountryCode = rs.getString("member_default_country_code"),
        )
    }

    private fun uploader(rs: ResultSet): ServiceUser? {
        val id = rs.getLong("uploader_id")
        if (rs.wasNull()) return null
        return ServiceUser(
            id,
            rs.getString("uploader_nickname"),
            rs.getLong("uploader_profile_image"),
            defaultCountryCode = rs.getString("uploader_default_country_code"),
        )
    }

    private fun image(rs: ResultSet): ImagePayload? {
        val id = rs.getLong("image_id")
        if (rs.wasNull()) return null
        val uploaderId = rs.getLong("image_uploader_id").let { if (rs.wasNull()) null else it }
        return Image(
            id = id,
            objectKey = rs.getString("object_key"),
            originalUrl = rs.getString("original_url"),
            thumbnailUrl = rs.getString("thumbnail_url"),
            encryptedKey = rs.getString("encrypted_key"),
            uploaderId = uploaderId,
            createdAt = rs.getTimestamp("image_created_at").toLocalDateTime(),
        ).toPayload(uploader(rs), apiBaseUrl)
    }
}
