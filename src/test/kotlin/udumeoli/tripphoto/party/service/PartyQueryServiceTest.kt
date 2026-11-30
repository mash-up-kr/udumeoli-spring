package udumeoli.tripphoto.party.service

import io.mockk.Called
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import udumeoli.tripphoto.common.graphql.GraphQlDomainException
import udumeoli.tripphoto.party.repository.MyPartyRow
import udumeoli.tripphoto.party.repository.PartyListEntry
import udumeoli.tripphoto.party.repository.PartyMemberRepository
import udumeoli.tripphoto.party.repository.PartyRepository
import udumeoli.tripphoto.user.dto.UserPayload
import udumeoli.tripphoto.user.service.UserService
import java.time.LocalDateTime

class PartyQueryServiceTest {
    private val parties = mockk<PartyRepository>()
    private val members = mockk<PartyMemberRepository>()
    private val users = mockk<UserService>()
    private val service = PartyQueryService(parties, members, users)

    @BeforeEach
    fun setUp() {
        clearMocks(parties, members, users)
    }

    @Test
    fun `목록과 멤버는 조회 순서를 유지하며 추가 DB 조회 없이 조립한다`() {
        val owner = UserPayload(1, "방장", 2)
        val member = UserPayload(2, "멤버", 3)
        val recent = entry(30, "최근", owner)
        val older = entry(10, "이전", member)
        every { parties.findMyPartyRows(1) } returns
            listOf(MyPartyRow(recent, owner), MyPartyRow(recent, member), MyPartyRow(older, member))

        val result = service.myParties(1)

        assertThat(result.map { it.name }).containsExactly("최근", "이전")
        assertThat(result[0].members).containsExactly(owner, member)
        assertThat(result[1].owner).isEqualTo(member)
        assertThat(result[0].inviteCode).isEqualTo("abc123")
        assertThat(result[0].createdAt).isEqualTo(recent.createdAt)
        verify(exactly = 1) { parties.findMyPartyRows(1) }
        verify { members wasNot Called }
        verify { users wasNot Called }
    }

    @Test
    fun `존재하는 사용자에게 소속 팟이 없으면 빈 배열을 반환한다`() {
        every { parties.findMyPartyRows(1) } returns listOf(MyPartyRow(null, null))
        assertThat(service.myParties(1)).isEmpty()
    }

    @Test
    fun `삭제된 사용자는 빈 목록 대신 인증 오류를 반환한다`() {
        every { parties.findMyPartyRows(1) } returns emptyList()
        assertThatThrownBy { service.myParties(1) }
            .isInstanceOf(GraphQlDomainException::class.java)
            .hasMessage("error.login.required")
    }

    @Test
    fun `팟의 방장을 찾을 수 없으면 기존 인증 오류를 유지한다`() {
        every { parties.findMyPartyRows(1) } returns listOf(MyPartyRow(entry(10, "팟", null), null))
        assertThatThrownBy { service.myParties(1) }
            .isInstanceOf(GraphQlDomainException::class.java)
            .hasMessage("error.party.owner-not-found")
    }

    private fun entry(
        id: Long,
        name: String,
        owner: UserPayload?,
    ) = PartyListEntry(id, name, "abc123", owner, LocalDateTime.of(2026, 1, 1, 0, 0))
}
