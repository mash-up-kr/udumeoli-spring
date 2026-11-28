package udumeoli.tripphoto.party.service

import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.catchThrowable
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import udumeoli.tripphoto.common.entity.AuditMetadata
import udumeoli.tripphoto.common.graphql.GraphQlDomainException
import udumeoli.tripphoto.common.graphql.GraphQlErrorCode
import udumeoli.tripphoto.party.dto.PartyPayload
import udumeoli.tripphoto.party.entity.Party
import udumeoli.tripphoto.party.entity.PartyMember
import udumeoli.tripphoto.party.repository.PartyMemberRepository
import udumeoli.tripphoto.party.repository.PartyRepository
import udumeoli.tripphoto.user.entity.ServiceUser
import udumeoli.tripphoto.user.service.UserService
import java.time.LocalDateTime

class PartyJoinServiceTest {
    private lateinit var partyRepository: PartyRepository
    private lateinit var partyMemberRepository: PartyMemberRepository
    private lateinit var userService: UserService
    private lateinit var joinPartyRateLimiter: JoinPartyRateLimiter
    private lateinit var partyCopyService: PartyCopyService
    private lateinit var partyJoinService: PartyJoinService

    private val now = LocalDateTime.of(2026, 7, 17, 16, 30)

    @BeforeEach
    fun setUp() {
        partyRepository = mockk()
        partyMemberRepository = mockk()
        userService = mockk()
        joinPartyRateLimiter = mockk()
        partyCopyService = mockk()
        every { partyCopyService.isCampaignSource(any()) } returns false

        val partyQueryService = PartyQueryService(partyRepository, partyMemberRepository, userService)
        partyJoinService =
            PartyJoinService(
                partyRepository = partyRepository,
                partyMemberRepository = partyMemberRepository,
                userService = userService,
                joinPartyRateLimiter = joinPartyRateLimiter,
                partyQueryService = partyQueryService,
                partyCopyService = partyCopyService,
            )
    }

    @Test
    fun `설정된 원본 팟의 일반 초대는 참여 대신 복사한다`() {
        val member = user(7, "팬")
        val copied = mockk<PartyPayload>()
        val service =
            PartyJoinService(
                partyRepository = partyRepository,
                partyMemberRepository = partyMemberRepository,
                userService = userService,
                joinPartyRateLimiter = joinPartyRateLimiter,
                partyQueryService = PartyQueryService(partyRepository, partyMemberRepository, userService),
                partyCopyService = partyCopyService,
            )

        every { userService.getCurrentUser(7L) } returns member
        every { joinPartyRateLimiter.check(7L) } just Runs
        every { partyRepository.findByInviteCode("abc123") } returns party()
        every { partyCopyService.isCampaignSource(10L) } returns true
        every { partyCopyService.copyParty(7L, "abc123") } returns copied

        assertThat(service.joinParty(7L, "abc123")).isSameAs(copied)
        verify(exactly = 1) { partyCopyService.copyParty(7L, "abc123") }
        verify(exactly = 0) { partyRepository.findByInviteCodeForUpdate(any()) }
        verify(exactly = 0) { partyMemberRepository.save(any<PartyMember>()) }
    }

    @Test
    fun `초대코드가 유효하고 정원이 남아 있으면 여행팟에 참여한다`() {
        val owner = user(1, "방장")
        val member = user(2, "멤버")
        val party = party()
        val savedMemberSlot = slot<PartyMember>()

        every { userService.getCurrentUser(2L) } returns member
        every { joinPartyRateLimiter.check(2L) } just Runs
        every { partyRepository.findByInviteCode("abc123") } returns party
        every { partyRepository.findByInviteCodeForUpdate("abc123") } returns party
        every { partyMemberRepository.existsByPartyIdAndServiceUserId(10L, 2L) } returns false
        every { partyMemberRepository.countByPartyId(10L) } returns 1
        every { partyMemberRepository.save(capture(savedMemberSlot)) } answers {
            savedMemberSlot.captured.copy(id = 101)
        }
        stubPartyPayload(
            partyId = 10,
            memberUserIds = listOf(1, 2),
            users = listOf(owner, member),
        )

        val result = partyJoinService.joinParty(currentUserId = 2, inviteCode = "abc123")

        assertThat(result.members.map { it.nickname }).containsExactly("방장", "멤버")
        assertThat(savedMemberSlot.captured.partyId).isEqualTo(10)
        assertThat(savedMemberSlot.captured.serviceUserId).isEqualTo(2)
        verify { joinPartyRateLimiter.check(2L) }
        verify(exactly = 1) { partyRepository.findByInviteCodeForUpdate("abc123") }
    }

    @Test
    fun `이미 참여 중인 멤버의 초대코드 참여를 거절한다`() {
        val member = user(2, "멤버")

        every { userService.getCurrentUser(2L) } returns member
        every { joinPartyRateLimiter.check(2L) } just Runs
        every { partyRepository.findByInviteCode("abc123") } returns party()
        every { partyRepository.findByInviteCodeForUpdate("abc123") } returns party()
        every { partyMemberRepository.existsByPartyIdAndServiceUserId(10L, 2L) } returns true

        val thrown =
            catchThrowable {
                partyJoinService.joinParty(currentUserId = 2, inviteCode = "abc123")
            }

        assertThat(thrown).isInstanceOf(GraphQlDomainException::class.java)
        assertThat((thrown as GraphQlDomainException).code).isEqualTo(GraphQlErrorCode.ALREADY_JOINED_PARTY)

        verify(exactly = 0) { partyMemberRepository.save(any<PartyMember>()) }
    }

    @Test
    fun `일반 팟 코드가 잠금 전 무효화되면 참여하지 않는다`() {
        every { userService.getCurrentUser(7L) } returns user(7, "멤버")
        every { joinPartyRateLimiter.check(7L) } just Runs
        every { partyRepository.findByInviteCode("abc123") } returns party()
        every { partyRepository.findByInviteCodeForUpdate("abc123") } returns null

        val thrown = catchThrowable { partyJoinService.joinParty(7L, "abc123") }

        assertThat(thrown).isInstanceOf(GraphQlDomainException::class.java)
        assertThat((thrown as GraphQlDomainException).code).isEqualTo(GraphQlErrorCode.INVALID_INVITE_CODE)
        verify(exactly = 0) { partyMemberRepository.save(any<PartyMember>()) }
    }

    @Test
    fun `여행팟 정원이 가득 차면 초대코드 참여를 거절한다`() {
        val member = user(7, "멤버")

        every { userService.getCurrentUser(7L) } returns member
        every { joinPartyRateLimiter.check(7L) } just Runs
        every { partyRepository.findByInviteCode("abc123") } returns party()
        every { partyRepository.findByInviteCodeForUpdate("abc123") } returns party()
        every { partyMemberRepository.existsByPartyIdAndServiceUserId(10L, 7L) } returns false
        every { partyMemberRepository.countByPartyId(10L) } returns PartyJoinService.MAX_PARTY_MEMBERS

        val thrown =
            catchThrowable {
                partyJoinService.joinParty(currentUserId = 7, inviteCode = "abc123")
            }

        assertThat(thrown).isInstanceOf(GraphQlDomainException::class.java)
        assertThat((thrown as GraphQlDomainException).code).isEqualTo(GraphQlErrorCode.PARTY_FULL)

        verify(exactly = 0) { partyMemberRepository.save(any<PartyMember>()) }
    }

    private fun stubPartyPayload(
        partyId: Long,
        memberUserIds: List<Long>,
        users: List<ServiceUser>,
    ) {
        val usersById = users.associateBy { requireNotNull(it.id) }

        every { partyMemberRepository.findAllByPartyId(partyId) } returns
            memberUserIds.mapIndexed { index, userId ->
                PartyMember(id = index + 1L, partyId = partyId, serviceUserId = userId)
            }
        every { userService.findAllById(any<Iterable<Long>>()) } answers {
            firstArg<Iterable<Long>>().mapNotNull { usersById[it] }
        }
    }

    private fun user(
        id: Long,
        nickname: String,
    ): ServiceUser = ServiceUser(id = id, nickname = nickname, profileImage = 1L)

    private fun party(): Party =
        Party(
            id = 10,
            partyName = "우리 팟",
            inviteCode = "abc123",
            ownerId = 1,
            auditMetadata = audit(),
        )

    private fun audit(): AuditMetadata = AuditMetadata(createdAt = now, updatedAt = now)
}
