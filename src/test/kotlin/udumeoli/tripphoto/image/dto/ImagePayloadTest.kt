package udumeoli.tripphoto.image.dto

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import udumeoli.tripphoto.image.entity.Image
import java.time.LocalDateTime

class ImagePayloadTest {
    private val now = LocalDateTime.of(2026, 11, 28, 12, 0)

    @Test
    fun `공개 원본도 API 이미지 경로를 사용한다`() {
        val image =
            Image(
                id = 1,
                objectKey = "original/campaign/photo.jpg",
                originalUrl = "https://storage.example/original/campaign/photo.jpg",
                thumbnailUrl = "https://storage.example/thumb_1.jpg",
                createdAt = now,
            )

        val payload = image.toPayload(null, "https://api.example/")

        assertThat(payload.originalUrl).isEqualTo("https://api.example/api/images/original/campaign/photo.jpg")
        assertThat(payload.thumbnailUrl)
            .isEqualTo("https://api.example/api/images/original/campaign/photo.jpg/thumbnail")
    }

    @Test
    fun `예전 썸네일 키는 기존 공개 URL을 유지한다`() {
        val image =
            Image(
                id = 2,
                objectKey = "thumb_2.jpg",
                originalUrl = "https://storage.example/thumb_2.jpg",
                thumbnailUrl = "https://storage.example/thumb_2_small.jpg",
                createdAt = now,
            )

        val payload = image.toPayload(null, "https://api.example")

        assertThat(payload.originalUrl).isEqualTo(image.originalUrl)
        assertThat(payload.thumbnailUrl).isEqualTo(image.thumbnailUrl)
    }

    @Test
    fun `암호화된 원본의 썸네일이 없으면 원본 경로를 사용한다`() {
        val image =
            Image(
                id = 3,
                objectKey = "original/private.jpg",
                originalUrl = "https://storage.example/original/private.jpg",
                encryptedKey = "encrypted",
                createdAt = now,
            )

        val payload = image.toPayload(null, "https://api.example")

        assertThat(payload.thumbnailUrl).isEqualTo(payload.originalUrl)
    }
}
