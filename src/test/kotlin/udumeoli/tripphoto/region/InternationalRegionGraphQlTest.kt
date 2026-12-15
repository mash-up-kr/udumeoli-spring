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
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.context.jdbc.Sql
import udumeoli.tripphoto.image.thumbnail.HttpThumbnailAdapter
import udumeoli.tripphoto.region.service.RegionNameService
import udumeoli.tripphoto.trip.repository.TripRepository
import java.util.Locale

@SpringBootTest(properties = ["spring.datasource.url=jdbc:h2:mem:internationalregions;MODE=Oracle;DB_CLOSE_DELAY=-1"])
@ActiveProfiles("local")
@Sql(scripts = ["/visited-regions.sql", "/international-regions.sql"])
class InternationalRegionGraphQlTest {
    @Autowired lateinit var graphQlService: ExecutionGraphQlService

    @Autowired lateinit var trips: TripRepository

    @Autowired lateinit var regionNames: RegionNameService

    @MockitoBean lateinit var thumbnailAdapter: HttpThumbnailAdapter

    @AfterEach
    fun clearAuthentication() {
        SecurityContextHolder.clearContext()
    }

    @Test
    fun `지역명 사전의 기본 한국 168개를 유지하고 국가와 하위 지역을 섞지 않는다`() {
        tester(locale = Locale.ENGLISH)
            .document("query { regions { regionCode countryCode } japan: regions(countryCode: \"JP\") { regionCode } }")
            .execute()
            .path("regions")
            .entityList(Any::class.java)
            .hasSize(168)
            .path("regions[?(@.countryCode != 'KR')]")
            .entityList(Any::class.java)
            .hasSize(0)
            .path("japan[*].regionCode")
            .entityList(String::class.java)
            .containsExactly("JP:OSAKA")
    }

    @Test
    fun `기본 조회에는 해외를 섞지 않고 지정한 국가의 국가 핀과 도시 핀을 함께 반환한다`() {
        tester()
            .document(
                """
                query {
                  partyTrips(partyId: "10") { regionCode }
                  partyVisitedRegions(partyId: "10") { regionCode }
                  partyTripStats(partyId: "10") { regionCount }
                  japan: partyTrips(partyId: "10", countryCode: "JP") { id regionCode }
                  album: partyVisitedRegions(partyId: "10", countryCode: "JP") {
                    regionCode regionName memberCount recordedMemberCount hasUnrecordedTrip
                    slots { member { id } image { id } }
                  }
                  stats: partyTripStats(partyId: "10", countryCode: "JP") { regionCount }
                }
                """.trimIndent(),
            ).execute()
            .path("partyTrips[*].regionCode")
            .entityList(String::class.java)
            .containsExactly("26", "11")
            .path("partyVisitedRegions[*].regionCode")
            .entityList(String::class.java)
            .containsExactly("26", "11")
            .path("partyTripStats.regionCount")
            .entity(Int::class.java)
            .isEqualTo(2)
            .path("japan[*].regionCode")
            .entityList(String::class.java)
            .containsExactly("JP:OSAKA", "JP")
            .path("album[0].regionName")
            .entity(String::class.java)
            .isEqualTo("오사카시")
            .path("album[0].memberCount")
            .entity(Int::class.java)
            .isEqualTo(3)
            .path("album[0].recordedMemberCount")
            .entity(Int::class.java)
            .isEqualTo(2)
            .path("album[0].hasUnrecordedTrip")
            .entity(Boolean::class.java)
            .isEqualTo(false)
            .path("album[1].hasUnrecordedTrip")
            .entity(Boolean::class.java)
            .isEqualTo(false)
            .path("stats.regionCount")
            .entity(Int::class.java)
            .isEqualTo(2)
    }

    @Test
    fun `여행 국가 목록은 국가와 도시 기록을 한 국가로 묶고 기존 한국 지역을 보존한다`() {
        tester(locale = Locale.ENGLISH)
            .document(
                """
                query {
                  partyVisitedCountries(partyId: "10") {
                    countryCode countryName memberCount recordedMemberCount hasUnrecordedTrip
                    slots { member { id } image { id originalUrl thumbnailUrl } }
                  }
                }
                """.trimIndent(),
            ).execute()
            .path("partyVisitedCountries[*].countryCode")
            .entityList(String::class.java)
            .containsExactly("FR", "JP", "KR")
            .path("partyVisitedCountries[1].countryName")
            .entity(String::class.java)
            .isEqualTo("Japan")
            .path("partyVisitedCountries[1].memberCount")
            .entity(Int::class.java)
            .isEqualTo(3)
            .path("partyVisitedCountries[1].recordedMemberCount")
            .entity(Int::class.java)
            .isEqualTo(2)
            .path("partyVisitedCountries[1].hasUnrecordedTrip")
            .entity(Boolean::class.java)
            .isEqualTo(false)
            .path("partyVisitedCountries[1].slots[*].member.id")
            .entityList(String::class.java)
            .containsExactly("1", "2", "3")
            .path("partyVisitedCountries[1].slots[0].image.id")
            .entity(String::class.java)
            .isEqualTo("103")
            .path("partyVisitedCountries[1].slots[2].image")
            .valueIsNull()
            .path("partyVisitedCountries[2].countryName")
            .entity(String::class.java)
            .isEqualTo("South Korea")
        assertThat(trips.findById(40).orElseThrow().regionCode).isEqualTo("JP")
        assertThat(trips.findById(10).orElseThrow().regionCode).isEqualTo("11")
    }

    @Test
    fun `국가 자체 핀 없이 도시 기록만 있어도 여행 국가 목록에 한 번 나타난다`() {
        trips.deleteById(40)
        tester()
            .document("query { partyVisitedCountries(partyId: \"10\") { countryCode countryName } }")
            .execute()
            .path("partyVisitedCountries[*].countryCode")
            .entityList(String::class.java)
            .containsExactly("FR", "JP", "KR")
            .path("partyVisitedCountries[1].countryName")
            .entity(String::class.java)
            .isEqualTo("일본")
    }

    @Test
    fun `다른 국가나 빈 팟의 여행 지역 조회도 정상적인 빈 목록을 반환한다`() {
        tester()
            .document(
                """
                query {
                  partyVisitedCountries(partyId: "30") { countryCode }
                  empty: partyVisitedRegions(partyId: "10", countryCode: "US") { regionCode }
                  map: partyMapOverview(partyId: "10", countryCode: "US") { country { regionCode } }
                  japan: partyMapOverview(partyId: "10", countryCode: "JP") {
                    country { regionCode regionCount }
                    provinces { regionCode }
                    municipalities { regionCode }
                  }
                }
                """.trimIndent(),
            ).execute()
            .path("partyVisitedCountries")
            .entityList(Any::class.java)
            .hasSize(0)
            .path("empty")
            .entityList(Any::class.java)
            .hasSize(0)
            .path("map.country")
            .valueIsNull()
            .path("japan.country.regionCode")
            .entity(String::class.java)
            .isEqualTo("JP")
            .path("japan.country.regionCount")
            .entity(Int::class.java)
            .isEqualTo(2)
            .path("japan.provinces[*].regionCode")
            .entityList(String::class.java)
            .containsExactly("JP:OSAKA-PREF")
            .path("japan.municipalities[*].regionCode")
            .entityList(String::class.java)
            .containsExactly("JP:OSAKA")
    }

    @Test
    fun `처음 방문한 해외 국가는 기존 등록 API로 국가 핀을 생성하고 국가 목록에 반영한다`() {
        tester()
            .document(
                """
                mutation {
                  createTrip(input: {partyId: "10", regionCode: "US", keyword: PHOTO, image: {imageId: "103"}}) {
                    regionCode
                  }
                }
                """.trimIndent(),
            ).execute()
            .path("createTrip.regionCode")
            .entity(String::class.java)
            .isEqualTo("US")
        tester(locale = Locale.ENGLISH)
            .document(
                """
                query {
                  partyVisitedCountries(partyId: "10") { countryCode countryName recordedMemberCount }
                }
                """.trimIndent(),
            ).execute()
            .path("partyVisitedCountries[0].countryCode")
            .entity(String::class.java)
            .isEqualTo("US")
            .path("partyVisitedCountries[0].countryName")
            .entity(String::class.java)
            .isEqualTo("United States")
            .path("partyVisitedCountries[0].recordedMemberCount")
            .entity(Int::class.java)
            .isEqualTo(1)
    }

    @Test
    fun `국가 단위 재등록도 기존 핀에 기록하고 한국 루트와 집계용 지역은 등록하지 못한다`() {
        val mutation =
            """
            mutation(${'$'}code: String!) {
              createTrip(input: {partyId: "10", regionCode: ${'$'}code, keyword: FOOD, image: {imageId: "103"}}) {
                id regionCode
              }
            }
            """.trimIndent()
        tester()
            .document(mutation)
            .variable("code", "JP")
            .execute()
            .path("createTrip.id")
            .entity(String::class.java)
            .isEqualTo("40")
        assertThat(trips.findAllByPartyIdAndCountryCode(10, 1, "JP")).hasSize(2)
        listOf("KR", "JP:OSAKA-PREF", "ZZ").forEach { code ->
            tester()
                .document(mutation)
                .variable("code", code)
                .execute()
                .errors()
                .expect { it.extensions["code"] == "REGION_NOT_FOUND" }
                .verify()
        }
    }

    @Test
    fun `여행 국가 목록과 지역 목록은 빈 결과에서도 멤버 권한을 검사한다`() {
        listOf(
            "partyVisitedCountries(partyId: \"10\") { countryCode }",
            "partyVisitedRegions(partyId: \"10\", countryCode: \"US\") { regionCode }",
        ).forEach { field ->
            tester(userId = "5")
                .document("query { $field }")
                .execute()
                .errors()
                .expect { it.extensions["code"] == "FORBIDDEN" }
                .verify()
        }
        tester(userId = "999")
            .document("query { partyVisitedCountries(partyId: \"10\") { countryCode } }")
            .execute()
            .errors()
            .expect { it.extensions["code"] == "UNAUTHENTICATED" }
            .verify()
        tester(userId = "999")
            .document("query { partyVisitedRegions(partyId: \"10\", countryCode: \"JP\") { regionCode } }")
            .execute()
            .errors()
            .expect { it.extensions["code"] == "UNAUTHENTICATED" }
            .verify()
    }

    @Test
    fun `해외는 코드 접두사가 아닌 명시된 상위 지역으로만 집계한다`() {
        assertThat(regionNames.provinceCode("JP")).isNull()
        assertThat(regionNames.provinceCode("JP:OSAKA")).isEqualTo("JP:OSAKA-PREF")
        assertThat(regionNames.provinceCode("32030")).isEqualTo("32")
    }

    private fun tester(
        userId: String = "1",
        locale: Locale = Locale.KOREAN,
    ): ExecutionGraphQlServiceTester {
        SecurityContextHolder.getContext().authentication = TestingAuthenticationToken(userId, null, emptyList())
        return ExecutionGraphQlServiceTester
            .builder(graphQlService)
            .configureExecutionInput { _, builder -> builder.locale(locale).build() }
            .build()
    }
}
