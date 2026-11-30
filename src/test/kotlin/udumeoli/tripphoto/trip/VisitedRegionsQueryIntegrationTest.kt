package udumeoli.tripphoto.trip

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.jdbc.Sql
import udumeoli.tripphoto.common.graphql.GraphQlDomainException
import udumeoli.tripphoto.image.repository.ImageRepository
import udumeoli.tripphoto.party.repository.PartyMemberRepository
import udumeoli.tripphoto.party.repository.PartyRepository
import udumeoli.tripphoto.trip.repository.TripImageRepository
import udumeoli.tripphoto.trip.repository.TripRecordRepository
import udumeoli.tripphoto.trip.repository.TripRepository
import udumeoli.tripphoto.trip.service.TripQueryService
import udumeoli.tripphoto.user.repository.ServiceUserRepository
import java.time.LocalDateTime
import javax.sql.DataSource

@SpringBootTest(
    properties = [
        "spring.datasource.url=jdbc:h2:mem:visitedregions;MODE=Oracle;DB_CLOSE_DELAY=-1",
        "app.api-base-url=https://api.example",
    ],
)
@ActiveProfiles("local")
@Sql("/visited-regions.sql")
class VisitedRegionsQueryIntegrationTest {
    @Autowired lateinit var service: TripQueryService

    @Autowired lateinit var images: ImageRepository

    @Autowired lateinit var imageLinks: TripImageRepository

    @Autowired lateinit var records: TripRecordRepository

    @Autowired lateinit var trips: TripRepository

    @Autowired lateinit var memberships: PartyMemberRepository

    @Autowired lateinit var parties: PartyRepository

    @Autowired lateinit var users: ServiceUserRepository

    @Autowired lateinit var dataSource: DataSource

    @AfterEach
    fun cleanup() {
        imageLinks.deleteAll()
        records.deleteAll()
        trips.deleteAll()
        images.deleteAll()
        memberships.deleteAll()
        parties.deleteAll()
        users.deleteAll()
    }

    @Test
    fun `지역과 멤버 순서 및 빈 자리와 내 기록 여부를 유지한다`() {
        val result = service.visitedRegions(1, 10)
        assertThat(result.map { it.regionCode }).containsExactly("26", "11")
        result.forEach { region ->
            assertThat(region.memberCount).isEqualTo(3)
            assertThat(region.recordedMemberCount).isEqualTo(1)
            assertThat(region.slots.map { it.member.nickname }).containsExactly("Owner", "Member", "Empty slot")
            assertThat(region.slots[2].image).isNull()
        }
        assertThat(result[0].hasUnrecordedTrip).isTrue()
        // A record without a photo is still my record, but is not counted as a recorded photo slot.
        assertThat(result[1].hasUnrecordedTrip).isFalse()
        assertThat(result[1].slots[0].image).isNull()
    }

    @Test
    fun `사진 프록시 및 썸네일 fallback과 업로더 정보를 유지한다`() {
        val result = service.visitedRegions(1, 10)
        val encrypted = requireNotNull(result[0].slots[1].image)
        assertThat(encrypted.originalUrl).isEqualTo("https://api.example/api/images/legacy/private.jpg")
        assertThat(encrypted.thumbnailUrl).isEqualTo(encrypted.originalUrl)
        assertThat(encrypted.uploader?.nickname).isEqualTo("Member")
        val public = requireNotNull(result[1].slots[1].image)
        assertThat(public.thumbnailUrl).isEqualTo("https://api.example/api/images/original/a.jpg/thumbnail")
        assertThat(public.uploader?.nickname).isEqualTo("Owner")
        assertThat(public.createdAt).isEqualTo(LocalDateTime.of(2026, 1, 2, 0, 0))
    }

    @Test
    fun `빈 팟과 없는 사용자 및 멤버가 아닌 사용자를 구분한다`() {
        assertThat(service.visitedRegions(1, 30)).isEmpty()
        assertThatThrownBy { service.visitedRegions(999, 10) }
            .isInstanceOf(GraphQlDomainException::class.java)
            .hasMessage("error.login.required")
        assertThatThrownBy { service.visitedRegions(5, 10) }
            .isInstanceOf(GraphQlDomainException::class.java)
            .hasMessage("error.party.members-only")
        assertThatThrownBy { service.visitedRegions(1, 999) }
            .isInstanceOf(GraphQlDomainException::class.java)
            .hasMessage("error.party.members-only")
    }

    @Test
    fun `이미지 경로 변경과 삭제된 업로더를 다음 조회에 반영한다`() {
        val image = images.findById(100).orElseThrow()
        images.save(image.copy(objectKey = "legacy/a.jpg", thumbnailUrl = null))
        // thumbnail_url is read-only on the entity, so verify source URL changes without caching a payload.
        users.deleteById(1)
        val slot =
            service
                .visitedRegions(2, 10)
                .last()
                .slots
                .single { it.member.id == 2L }
        assertThat(slot.image?.originalUrl).isEqualTo("https://storage.example/a.jpg")
        assertThat(slot.image?.uploader).isNull()
    }

    @Test
    fun `여러 사진이 남은 과거 데이터는 촬영일과 등록 순서로 하나만 선택한다`() {
        dataSource.connection.use { connection ->
            connection.createStatement().use { sql ->
                sql.execute("ALTER TABLE trip_image DROP CONSTRAINT uq_trip_image_record")
                try {
                    sql.execute(
                        """
                        INSERT INTO trip_image (id,trip_record_id,image_id,image_date)
                        VALUES (1000,10,103,TIMESTAMP '2026-02-01 17:00:00')
                        """.trimIndent(),
                    )
                    sql.execute("INSERT INTO trip_image (id,trip_record_id,image_id) VALUES (1001,10,104)")
                    sql.execute(
                        """
                        INSERT INTO trip_image (id,trip_record_id,image_id,image_date)
                        VALUES (1002,10,105,TIMESTAMP '2026-02-01 08:00:00')
                        """.trimIndent(),
                    )
                    val slot =
                        service
                            .visitedRegions(1, 10)
                            .last()
                            .slots
                            .first()
                    assertThat(slot.image?.id).isEqualTo(105)
                } finally {
                    sql.execute("DELETE FROM trip_image WHERE trip_record_id = 10")
                    sql.execute("ALTER TABLE trip_image ADD CONSTRAINT uq_trip_image_record UNIQUE (trip_record_id)")
                }
            }
        }
    }
}
