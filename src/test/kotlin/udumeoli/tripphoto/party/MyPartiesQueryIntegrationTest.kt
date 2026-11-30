package udumeoli.tripphoto.party

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.jdbc.Sql
import udumeoli.tripphoto.common.graphql.GraphQlDomainException
import udumeoli.tripphoto.party.repository.PartyMemberRepository
import udumeoli.tripphoto.party.repository.PartyRepository
import udumeoli.tripphoto.party.service.PartyQueryService
import udumeoli.tripphoto.user.repository.ServiceUserRepository
import java.time.LocalDateTime

@SpringBootTest(properties = ["spring.datasource.url=jdbc:h2:mem:myparties;MODE=Oracle;DB_CLOSE_DELAY=-1"])
@ActiveProfiles("local")
@Sql("/my-parties.sql")
class MyPartiesQueryIntegrationTest {
    @Autowired lateinit var service: PartyQueryService

    @Autowired lateinit var parties: PartyRepository

    @Autowired lateinit var memberships: PartyMemberRepository

    @Autowired lateinit var users: ServiceUserRepository

    @AfterEach
    fun cleanup() {
        memberships.deleteAll()
        parties.deleteAll()
        users.deleteAll()
    }

    @Test
    fun `JOIN은 소속 팟만 최근 참여 순으로 반환하고 멤버 가입 순서와 필드를 보존한다`() {
        val result = service.myParties(1)
        assertThat(result.map { it.id }).containsExactly(30, 20, 10)
        assertThat(result[0].owner.nickname).isEqualTo("Carol")
        assertThat(result[0].inviteCode).isEqualTo("new123")
        assertThat(result[0].createdAt).isEqualTo(LocalDateTime.of(2026, 1, 1, 0, 0))
        assertThat(result[0].members.map { it.nickname }).containsExactly("Carol", "Alice")
        assertThat(result[2].members.map { it.nickname }).containsExactly("Bob", "Alice", "Carol")
        assertThat(result[2].members.map { it.profileImage }).containsExactly(2, 1, 3)
    }

    @Test
    fun `소속 없는 사용자와 삭제된 사용자를 한 SQL로 구분한다`() {
        assertThat(service.myParties(5)).isEmpty()
        assertThatThrownBy { service.myParties(999) }
            .isInstanceOf(GraphQlDomainException::class.java)
            .hasMessage("error.login.required")
    }

    @Test
    fun `여러 멤버의 결과를 사용자별로 분리하고 변경된 이름을 즉시 반영한다`() {
        assertThat(service.myParties(4).map { it.id }).containsExactly(40)
        assertThat(service.myParties(2).map { it.id }).containsExactly(20, 10)
        val party = parties.findById(20).orElseThrow()
        parties.save(party.copy(partyName = "Changed"))
        assertThat(service.myParties(1)[1].name).isEqualTo("Changed")
    }
}
