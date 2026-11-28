package udumeoli.tripphoto.auth.service

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.header
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withException
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import java.net.SocketTimeoutException

class KakaoTokenValidatorTest {
    private val builder = RestClient.builder()
    private val server = MockRestServiceServer.bindTo(builder).build()
    private val validator = KakaoTokenValidator(builder.build())

    @Test
    fun `카카오 검증과 사용자 조회에 bearer 토큰을 전달한다`() {
        server
            .expect(requestTo("https://kapi.kakao.com/v1/user/access_token_info"))
            .andExpect(header("Authorization", "Bearer access-token"))
            .andRespond(withSuccess())
        server
            .expect(requestTo("https://kapi.kakao.com/v2/user/me"))
            .andExpect(header("Authorization", "Bearer access-token"))
            .andRespond(
                withSuccess(
                    """{"id":123,"kakao_account":{"email":"test@example.com"}}""",
                    MediaType.APPLICATION_JSON,
                ),
            )
        assertThat(validator.validate("access-token").providerUserId).isEqualTo("123")
        server.verify()
    }

    @Test
    fun `카카오 검증 타임아웃을 토큰 오류로 처리하지 않는다`() {
        server
            .expect(requestTo("https://kapi.kakao.com/v1/user/access_token_info"))
            .andRespond(withException(SocketTimeoutException("timeout")))
        assertThatThrownBy { validator.validate("token") }
            .isInstanceOfSatisfying(AuthException::class.java) {
                assertThat(it.code).isEqualTo(AuthErrorCode.EXTERNAL_API_ERROR)
                assertThat(it.status).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE)
            }
        server.verify()
    }

    @Test
    fun `카카오가 토큰을 거부하면 인증 오류로 처리한다`() {
        server
            .expect(requestTo("https://kapi.kakao.com/v1/user/access_token_info"))
            .andRespond(withStatus(HttpStatus.UNAUTHORIZED))
        assertThatThrownBy { validator.validate("token") }
            .hasMessage("error.auth.kakao-token-invalid")
        server.verify()
    }
}
