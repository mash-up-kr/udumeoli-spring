package udumeoli.tripphoto.party.service

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import udumeoli.tripphoto.common.graphql.GraphQlDomainException
import udumeoli.tripphoto.common.graphql.GraphQlErrorCode
import udumeoli.tripphoto.party.dto.PartyPayload
import udumeoli.tripphoto.party.dto.toPayload
import udumeoli.tripphoto.party.entity.Party
import udumeoli.tripphoto.party.entity.PartyMember
import udumeoli.tripphoto.party.repository.PartyMemberRepository
import udumeoli.tripphoto.party.repository.PartyRepository
import udumeoli.tripphoto.user.entity.ServiceUser
import udumeoli.tripphoto.user.service.UserService
import java.time.LocalDateTime

@Service
class PartyQueryService(
    private val partyRepository: PartyRepository,
    private val partyMemberRepository: PartyMemberRepository,
    private val userService: UserService,
) {
    /** 마이페이지 "내 팟" 목록. 가장 최근에 참여한 팟이 맨 위에 온다. */
    @Transactional(readOnly = true)
    fun myParties(currentUserId: Long): List<PartyPayload> {
        val rows = partyRepository.findMyPartyRows(currentUserId)
        if (rows.isEmpty()) {
            throw GraphQlDomainException(GraphQlErrorCode.UNAUTHENTICATED, "error.login.required")
        }
        // groupBy preserves SQL order: recent memberships first, then members in join order.
        return rows
            .filter { it.party != null }
            .groupBy { requireNotNull(it.party).id }
            .values
            .map { members ->
                val party = requireNotNull(members.first().party)
                val owner =
                    party.owner
                        ?: throw GraphQlDomainException(GraphQlErrorCode.UNAUTHENTICATED, "error.party.owner-not-found")
                PartyPayload(
                    id = party.id,
                    name = party.name,
                    inviteCode = party.inviteCode,
                    owner = owner,
                    members = members.mapNotNull { it.member },
                    createdAt = party.createdAt,
                )
            }
    }

    @Transactional(readOnly = true)
    fun party(
        currentUserId: Long,
        partyId: Long,
    ): PartyPayload {
        val party = requireParty(partyId)
        requireMember(partyId, currentUserId)
        return toPayload(party)
    }

    @Transactional(readOnly = true)
    fun isOwner(
        partyId: Long,
        userId: Long,
    ): Boolean {
        userService.getCurrentUser(userId)
        return requireParty(partyId).isOwner(userId)
    }

    fun toPayload(party: Party): PartyPayload {
        val partyId = requireNotNull(party.id)
        val memberUserIds = memberUserIdsInJoinOrder(partyId)
        val usersById =
            userService
                .findAllById((memberUserIds + party.ownerId).distinct())
                .associateBy { requireNotNull(it.id) }
        return toPayload(party, memberUserIds, usersById)
    }

    private fun toPayload(
        party: Party,
        memberUserIds: List<Long>,
        usersById: Map<Long, ServiceUser>,
    ): PartyPayload {
        val owner =
            usersById[party.ownerId]
                ?: throw GraphQlDomainException(GraphQlErrorCode.UNAUTHENTICATED, "error.party.owner-not-found")

        return party.toPayload(
            owner = owner,
            members = memberUserIds.mapNotNull { usersById[it] },
        )
    }

    fun requireMember(
        partyId: Long,
        userId: Long,
    ) {
        userService.getCurrentUser(userId)
        if (!partyMemberRepository.existsByPartyIdAndServiceUserId(partyId, userId)) {
            throw GraphQlDomainException(GraphQlErrorCode.FORBIDDEN, "error.party.members-only")
        }
    }

    /**
     * 팟원을 가입 순서로 반환한다 (owner가 항상 첫 번째).
     */
    fun memberUserIdsInJoinOrder(partyId: Long): List<Long> =
        partyMemberRepository
            .findAllByPartyId(partyId)
            .sortedWith(JOIN_ORDER)
            .map { it.serviceUserId }

    private fun requireParty(partyId: Long): Party =
        partyRepository.findById(partyId).orElseThrow {
            GraphQlDomainException(GraphQlErrorCode.PARTY_NOT_FOUND, "error.party.not-found")
        }

    companion object {
        private val JOIN_ORDER: Comparator<PartyMember> =
            compareBy<PartyMember> { it.createdAt ?: LocalDateTime.MIN }
                .thenBy { it.id ?: Long.MAX_VALUE }
    }
}
