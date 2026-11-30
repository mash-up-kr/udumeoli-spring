package udumeoli.tripphoto.party.repository

import udumeoli.tripphoto.user.dto.UserPayload
import java.time.LocalDateTime

/** A null party represents an existing user with no matching party. No rows means the user is absent. */
data class MyPartyRow(
    val party: PartyListEntry?,
    val member: UserPayload?,
)

data class PartyListEntry(
    val id: Long,
    val name: String,
    val inviteCode: String,
    val owner: UserPayload?,
    val createdAt: LocalDateTime,
)
