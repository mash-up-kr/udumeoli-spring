package udumeoli.tripphoto.image.controller

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.setup.MockMvcBuilders

class ImageStreamControllerTest {
    private val controller = ImageStreamController("01234567890123456789012345678901")

    @Test
    fun `캠페인 원본과 썸네일 경로가 서명된 이미지 경로로 연결된다`() {
        val mvc = MockMvcBuilders.standaloneSetup(controller).build()

        val original = mvc.perform(get("/api/images/original/campaign/photo.png")).andReturn().response
        val thumbnail = mvc.perform(get("/api/images/original/campaign/photo.png/thumbnail")).andReturn().response

        assertThat(original.status).isEqualTo(302)
        assertThat(original.getHeader("Location")).startsWith("/stream/original/campaign/photo.png?type=original&")
        assertThat(thumbnail.status).isEqualTo(302)
        assertThat(thumbnail.getHeader("Location")).startsWith("/stream/original/campaign/photo.png?type=thumb&")
    }

    @Test
    fun `같은 5분 구간에는 같은 서명 URL을 발급한다`() {
        val first = controller.signedLocation("original/photo.jpg", "thumb", 1_700_000_100)
        val second = controller.signedLocation("original/photo.jpg", "thumb", 1_700_000_199)

        assertThat(second).isEqualTo(first)
        assertThat(first.query).contains("expires=1700001000")
    }

    @Test
    fun `다음 구간에는 URL을 갱신하고 원본과 썸네일을 구분한다`() {
        val before = controller.signedLocation("original/photo.jpg", "original", 1_700_000_399)
        val after = controller.signedLocation("original/photo.jpg", "original", 1_700_000_400)
        val thumbnail = controller.signedLocation("original/photo.jpg", "thumb", 1_700_000_400)

        assertThat(after).isNotEqualTo(before)
        assertThat(thumbnail).isNotEqualTo(after)
    }
}
