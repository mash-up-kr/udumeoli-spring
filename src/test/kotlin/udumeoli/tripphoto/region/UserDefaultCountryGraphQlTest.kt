package udumeoli.tripphoto.region

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.graphql.ExecutionGraphQlService
import org.springframework.graphql.test.tester.ExecutionGraphQlServiceTester
import org.springframework.security.authentication.TestingAuthenticationToken
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.jdbc.Sql
import udumeoli.tripphoto.user.entity.ServiceUser
import udumeoli.tripphoto.user.repository.ServiceUserRepository

@SpringBootTest(properties = ["spring.datasource.url=jdbc:h2:mem:usercountry;MODE=Oracle;DB_CLOSE_DELAY=-1"])
@ActiveProfiles("local")
@Sql(
    scripts = ["/visited-regions.sql", "/international-regions.sql"],
    statements = ["ALTER TABLE service_user ALTER COLUMN id RESTART WITH 1000"],
)
class UserDefaultCountryGraphQlTest {
    @Autowired lateinit var graphQlService: ExecutionGraphQlService

    @Autowired lateinit var users: ServiceUserRepository

    @AfterEach
    fun clearAuthentication() {
        SecurityContextHolder.clearContext()
    }

    @Test
    fun `초기 기본 국가는 KR이고 모델로 가입한 사용자도 KR을 유지한다`() {
        tester()
            .document("query { me { defaultCountryCode } }")
            .execute()
            .path("me.defaultCountryCode")
            .entity(String::class.java)
            .isEqualTo("KR")
        val user = users.save(ServiceUser(nickname = "신규", profileImage = 1))
        assertThat(users.findById(requireNotNull(user.id)).orElseThrow().defaultCountryCode).isEqualTo("KR")
    }

    @Test
    fun `국가 생략 시 여행 지역 목록과 지도 통계 사전 모두 사용자 기본 국가를 적용한다`() {
        setCountry("JP")
        tester()
            .document(
                """
                query {
                  partyVisitedRegions(partyId: "10") { regionCode }
                  partyTrips(partyId: "10") { regionCode }
                  partyTripStats(partyId: "10") { regionCount }
                  partyMapOverview(partyId: "10") { country { regionCode } }
                  regions { regionCode }
                  partyVisitedCountries(partyId: "10") { countryCode }
                }
                """.trimIndent(),
            ).execute()
            .path("partyVisitedRegions[*].regionCode")
            .entityList(String::class.java)
            .containsExactly("JP:OSAKA", "JP")
            .path("partyTrips[*].regionCode")
            .entityList(String::class.java)
            .containsExactly("JP:OSAKA", "JP")
            .path("partyTripStats.regionCount")
            .entity(Int::class.java)
            .isEqualTo(2)
            .path("partyMapOverview.country.regionCode")
            .entity(String::class.java)
            .isEqualTo("JP")
            .path("regions[*].regionCode")
            .entityList(String::class.java)
            .containsExactly("JP:OSAKA")
            .path("partyVisitedCountries[*].countryCode")
            .entityList(String::class.java)
            .containsExactly("FR", "JP", "KR")
    }

    @Test
    fun `명시한 국가가 설정값보다 우선하고 null이면 사용자 기본 국가를 따른다`() {
        setCountry("JP")
        tester()
            .document(
                """
                query {
                  explicit: partyVisitedRegions(partyId: "10", countryCode: "KR") { regionCode }
                  implicit: partyVisitedRegions(partyId: "10", countryCode: null) { regionCode }
                  stats: partyTripStats(partyId: "10", countryCode: "FR") { regionCount }
                  map: partyMapOverview(partyId: "10", countryCode: "KR") { country { regionCode } }
                  regions(countryCode: "KR") { regionCode }
                }
                """.trimIndent(),
            ).execute()
            .path("explicit[*].regionCode")
            .entityList(String::class.java)
            .containsExactly("26", "11")
            .path("implicit[*].regionCode")
            .entityList(String::class.java)
            .containsExactly("JP:OSAKA", "JP")
            .path("stats.regionCount")
            .entity(Int::class.java)
            .isEqualTo(1)
            .path("map.country.regionCode")
            .entity(String::class.java)
            .isEqualTo("KR")
            .path("regions")
            .entityList(Any::class.java)
            .hasSize(168)
        tester(userId = "2")
            .document("query { partyVisitedRegions(partyId: \"10\") { regionCode } }")
            .execute()
            .path("partyVisitedRegions[*].regionCode")
            .entityList(String::class.java)
            .containsExactly("26", "11")
    }

    @Test
    fun `설정 변경은 다음 조회에 반영되고 프로필에서 국가를 생략하면 기존 설정이 유지된다`() {
        setCountry(" jp ")
        assertThat(users.findById(1).orElseThrow().defaultCountryCode).isEqualTo("JP")
        tester()
            .document("mutation { updateProfile(input: {nickname: \"Owner\"}) { defaultCountryCode } }")
            .execute()
            .path("updateProfile.defaultCountryCode")
            .entity(String::class.java)
            .isEqualTo("JP")
        setCountry("FR")
        tester()
            .document("query { partyVisitedRegions(partyId: \"10\") { regionCode } }")
            .execute()
            .path("partyVisitedRegions[*].regionCode")
            .entityList(String::class.java)
            .containsExactly("FR")
    }

    @Test
    fun `국가 코드만 설정할 수 있고 도시나 존재하지 않는 코드는 저장하지 않는다`() {
        listOf("JP:OSAKA", "32030", "ZZ", "").forEach { code ->
            tester()
                .document(UPDATE_DOCUMENT)
                .variable("code", code)
                .execute()
                .errors()
                .expect { it.extensions["code"] == "VALIDATION_ERROR" }
                .verify()
        }
        assertThat(users.findById(1).orElseThrow().defaultCountryCode).isEqualTo("KR")
    }

    @Test
    fun `다른 사용자의 응답에도 실제 저장된 기본 국가를 반환한다`() {
        setCountry("JP")
        tester(userId = "2")
            .document(
                """
                query {
                  myParties { owner { id defaultCountryCode } members { id defaultCountryCode } }
                  partyVisitedRegions(partyId: "10", countryCode: "KR") {
                    slots { member { id defaultCountryCode } image { uploader { id defaultCountryCode } } }
                  }
                }
                """.trimIndent(),
            ).execute()
            .path("myParties[?(@.owner.id == '1')].owner.defaultCountryCode")
            .entityList(String::class.java)
            .containsExactly("JP")
            .path("partyVisitedRegions[1].slots[0].member.defaultCountryCode")
            .entity(String::class.java)
            .isEqualTo("JP")
            .path("partyVisitedRegions[1].slots[1].image.uploader.defaultCountryCode")
            .entity(String::class.java)
            .isEqualTo("JP")
    }

    @Test
    fun `설정 국가에 기록이 없어도 권한 검사를 생략하지 않는다`() {
        setCountry("US")
        tester()
            .document("query { partyVisitedRegions(partyId: \"10\") { regionCode } }")
            .execute()
            .path("partyVisitedRegions")
            .entityList(Any::class.java)
            .hasSize(0)
        tester(userId = "5")
            .document("query { partyVisitedRegions(partyId: \"10\") { regionCode } }")
            .execute()
            .errors()
            .expect { it.extensions["code"] == "FORBIDDEN" }
            .verify()
        tester(userId = "999")
            .document("query { partyVisitedRegions(partyId: \"10\") { regionCode } }")
            .execute()
            .errors()
            .expect { it.extensions["code"] == "UNAUTHENTICATED" }
            .verify()
    }

    private fun setCountry(countryCode: String) {
        tester()
            .document(UPDATE_DOCUMENT)
            .variable("code", countryCode)
            .execute()
            .path("updateProfile.defaultCountryCode")
            .hasValue()
    }

    private fun tester(userId: String = "1"): ExecutionGraphQlServiceTester {
        SecurityContextHolder.getContext().authentication = TestingAuthenticationToken(userId, null, emptyList())
        return ExecutionGraphQlServiceTester.create(graphQlService)
    }

    private companion object {
        const val UPDATE_DOCUMENT = """
            mutation(${'$'}code: String!) {
              updateProfile(input: {nickname: "Owner", defaultCountryCode: ${'$'}code}) { defaultCountryCode }
            }
        """
    }
}
