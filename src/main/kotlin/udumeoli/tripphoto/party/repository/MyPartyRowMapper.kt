package udumeoli.tripphoto.party.repository

import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Component
import udumeoli.tripphoto.user.dto.UserPayload
import java.sql.ResultSet

/** Explicit construction avoids reflective DTO mapping in the native executable. */
@Component("myPartyRowMapper")
class MyPartyRowMapper : RowMapper<MyPartyRow> {
    override fun mapRow(
        rs: ResultSet,
        rowNum: Int,
    ): MyPartyRow {
        val partyId = rs.getLong("party_id")
        if (rs.wasNull()) return MyPartyRow(null, null)
        return MyPartyRow(
            party =
                PartyListEntry(
                    id = partyId,
                    name = rs.getString("party_name"),
                    inviteCode = rs.getString("invite_code"),
                    owner = user(rs, "owner"),
                    createdAt = rs.getTimestamp("party_created_at").toLocalDateTime(),
                ),
            member = user(rs, "member"),
        )
    }

    private fun user(
        rs: ResultSet,
        prefix: String,
    ): UserPayload? {
        val id = rs.getLong("${prefix}_id")
        if (rs.wasNull()) return null
        return UserPayload(
            id,
            rs.getString("${prefix}_nickname"),
            rs.getLong("${prefix}_profile_image"),
            defaultCountryCode = rs.getString("${prefix}_default_country_code"),
        )
    }
}
