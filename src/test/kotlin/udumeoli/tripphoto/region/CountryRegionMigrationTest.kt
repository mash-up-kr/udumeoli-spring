package udumeoli.tripphoto.region

import org.assertj.core.api.Assertions.assertThat
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Test
import java.sql.DriverManager

class CountryRegionMigrationTest {
    @Test
    fun `기존 시 지역과 여행 사진 연결을 그대로 두고 국가 계층을 추가한다`() {
        val url = "jdbc:h2:mem:countrymigration;MODE=Oracle;DB_CLOSE_DELAY=-1"
        Flyway
            .configure()
            .dataSource(url, "sa", "")
            .target("12")
            .load()
            .migrate()
        seedLegacyData(url)
        Flyway
            .configure()
            .dataSource(url, "sa", "")
            .load()
            .migrate()
        DriverManager.getConnection(url, "sa", "").use { connection ->
            connection.createStatement().use { sql ->
                sql
                    .executeQuery(
                        """
                        SELECT t.region_code,r.country_code,r.parent_region_code,record.comment_text,link.image_id
                        FROM trip t JOIN region r ON r.region_code=t.region_code
                        JOIN trip_record record ON record.trip_id=t.id JOIN trip_image link ON link.trip_record_id=record.id
                        WHERE t.id=1
                        """.trimIndent(),
                    ).use { result ->
                        assertThat(result.next()).isTrue()
                        assertThat(result.getString("region_code")).isEqualTo("32030")
                        assertThat(result.getString("country_code")).isEqualTo("KR")
                        assertThat(result.getString("parent_region_code")).isEqualTo("KR")
                        assertThat(result.getString("comment_text")).isEqualTo("기존 기록")
                        assertThat(result.getLong("image_id")).isEqualTo(1)
                    }
                sql.executeQuery("SELECT COUNT(*) FROM region WHERE country_code='KR' AND recordable=1").use { result ->
                    result.next()
                    assertThat(result.getInt(1)).isEqualTo(168)
                }
                sql.executeQuery("SELECT COUNT(*) FROM region WHERE region_level='country'").use { result ->
                    result.next()
                    assertThat(result.getInt(1)).isEqualTo(249)
                }
                sql.executeQuery("SELECT COUNT(*) FROM trip").use { result ->
                    result.next()
                    assertThat(result.getInt(1)).isEqualTo(1)
                }
                sql.executeQuery("SELECT default_country_code FROM service_user WHERE id=1").use { result ->
                    result.next()
                    assertThat(result.getString(1)).isEqualTo("KR")
                }
            }
        }
    }

    private fun seedLegacyData(url: String) {
        DriverManager.getConnection(url, "sa", "").use { connection ->
            connection.createStatement().use { sql ->
                sql.execute("INSERT INTO service_user (id,nickname,profile_image) VALUES (1,'기존 사용자',1)")
                sql.execute("INSERT INTO party (id,party_name,invite_code,owner_id) VALUES (1,'기존 팟','old123',1)")
                sql.execute("INSERT INTO trip (id,party_id,region_code,created_by) VALUES (1,1,'32030',1)")
                sql.execute(
                    "INSERT INTO trip_record (id,trip_id,service_user_id,keyword,comment_text) " +
                        "VALUES (1,1,1,'PHOTO','기존 기록')",
                )
                sql.execute(
                    "INSERT INTO image (id,object_key,original_url) " +
                        "VALUES (1,'original/old.jpg','https://example/old.jpg')",
                )
                sql.execute("INSERT INTO trip_image (id,trip_record_id,image_id) VALUES (1,1,1)")
            }
        }
    }
}
