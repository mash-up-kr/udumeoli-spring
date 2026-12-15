package udumeoli.tripphoto.party.repository

import org.springframework.data.jdbc.repository.query.Query
import org.springframework.data.repository.ListCrudRepository
import udumeoli.tripphoto.party.entity.Party

interface PartyRepository : ListCrudRepository<Party, Long> {
    // Start from the viewer so an existing user with no memberships still produces one empty row.
    @Query(
        value = """
            SELECT p.id AS party_id, p.party_name, p.invite_code, p.created_at AS party_created_at,
                   owner_user.id AS owner_id, owner_user.nickname AS owner_nickname,
                   owner_user.profile_image AS owner_profile_image,
                   owner_user.default_country_code AS owner_default_country_code,
                   member_user.id AS member_id, member_user.nickname AS member_nickname,
                   member_user.profile_image AS member_profile_image,
                   member_user.default_country_code AS member_default_country_code
              FROM service_user viewer
              LEFT JOIN party_member mine ON mine.service_user_id = viewer.id
              LEFT JOIN party p ON p.id = mine.party_id
              LEFT JOIN service_user owner_user ON owner_user.id = p.owner_id
              LEFT JOIN party_member membership ON membership.party_id = p.id
              LEFT JOIN service_user member_user ON member_user.id = membership.service_user_id
             WHERE viewer.id = :currentUserId
             ORDER BY mine.created_at DESC NULLS LAST, mine.id DESC NULLS LAST,
                      membership.created_at ASC NULLS FIRST, membership.id ASC NULLS LAST
        """,
        rowMapperRef = "myPartyRowMapper",
    )
    fun findMyPartyRows(currentUserId: Long): List<MyPartyRow>

    fun findByInviteCode(inviteCode: String): Party?

    fun existsByInviteCode(inviteCode: String): Boolean

    @Query("SELECT * FROM party WHERE invite_code = :inviteCode FOR UPDATE")
    fun findByInviteCodeForUpdate(inviteCode: String): Party?
}
