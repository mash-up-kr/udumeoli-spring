package udumeoli.tripphoto.auth.service

import com.fasterxml.jackson.databind.ObjectMapper
import io.jsonwebtoken.Jwts
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.client.ExpectedCount
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withException
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import java.net.SocketTimeoutException
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPublicKey
import java.time.Instant
import java.util.Base64
import java.util.Date
import java.util.concurrent.Callable
import java.util.concurrent.Executors

class AppleTokenValidatorTest {
    private val mapper = ObjectMapper()
    private val builder = RestClient.builder()
    private val server = MockRestServiceServer.bindTo(builder).build()
    private val validator = AppleTokenValidator("web-client", "ios-client", mapper, builder.build())

    @Test
    fun `동시 로그인은 공개키를 한 번만 가져온다`() {
        val pair = keyPair()
        expectKeys("first", pair)
        val token = token("first", pair)
        val executor = Executors.newFixedThreadPool(4)
        try {
            val profiles = executor.invokeAll(List(8) { Callable { validator.validate(token) } }).map { it.get() }
            assertThat(profiles.map { it.providerUserId }).containsOnly("apple-user")
        } finally {
            executor.shutdownNow()
        }
        server.verify()
    }

    @Test
    fun `새 kid는 목록을 갱신하고 알 수 없는 kid의 반복 요청은 제한한다`() {
        val first = keyPair()
        val second = keyPair()
        expectKeys("first", first)
        expectKeys("second", second)
        validator.validate(token("first", first))
        assertThat(validator.validate(token("second", second)).providerUserId).isEqualTo("apple-user")
        repeat(3) {
            assertThatThrownBy { validator.validate(token("unknown-$it", first)) }
                .isInstanceOf(AuthException::class.java)
                .hasMessage("error.auth.apple-key-not-found")
        }
        server.verify()
    }

    @Test
    fun `캐시된 키로도 잘못된 서명과 audience는 거부한다`() {
        val pair = keyPair()
        expectKeys("first", pair)
        validator.validate(token("first", pair))
        assertThatThrownBy { validator.validate(token("first", keyPair())) }
            .hasMessage("error.auth.apple-token-invalid")
        assertThatThrownBy { validator.validate(token("first", pair, "wrong-client")) }
            .hasMessage("error.auth.apple-audience-invalid")
        server.verify()
    }

    @Test
    fun `깨진 토큰 헤더는 공개키 요청 없이 거부한다`() {
        assertThatThrownBy { validator.validate("not-json.payload.signature") }
            .isInstanceOf(AuthException::class.java)
            .hasMessage("error.auth.apple-header-invalid")
        server.verify()
    }

    @Test
    fun `공개키 조회 타임아웃은 외부 서비스 오류로 반환한다`() {
        server.expect(requestTo(KEYS_URL)).andRespond(withException(SocketTimeoutException("timeout")))
        assertThatThrownBy { validator.validate(token("first", keyPair())) }
            .isInstanceOfSatisfying(AuthException::class.java) {
                assertThat(it.code).isEqualTo(AuthErrorCode.EXTERNAL_API_ERROR)
                assertThat(it.status).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE)
            }
        server.verify()
    }

    private fun expectKeys(
        kid: String,
        pair: KeyPair,
    ) {
        val key = pair.public as RSAPublicKey

        fun encode(bytes: ByteArray): String =
            Base64
                .getUrlEncoder()
                .withoutPadding()
                .encodeToString(bytes.dropWhile { it == 0.toByte() }.toByteArray())
        val json =
            mapper.writeValueAsString(
                mapOf(
                    "keys" to
                        listOf(
                            mapOf(
                                "kid" to kid,
                                "kty" to "RSA",
                                "n" to encode(key.modulus.toByteArray()),
                                "e" to encode(key.publicExponent.toByteArray()),
                            ),
                        ),
                ),
            )
        server
            .expect(ExpectedCount.once(), requestTo(KEYS_URL))
            .andRespond(withSuccess(json, MediaType.APPLICATION_JSON))
    }

    private fun token(
        kid: String,
        pair: KeyPair,
        audience: String = "ios-client",
    ): String =
        Jwts
            .builder()
            .header()
            .keyId(kid)
            .and()
            .issuer("https://appleid.apple.com")
            .subject("apple-user")
            .audience()
            .add(audience)
            .and()
            .expiration(Date.from(Instant.now().plusSeconds(300)))
            .signWith(pair.private)
            .compact()

    private fun keyPair(): KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()

    private companion object {
        const val KEYS_URL = "https://appleid.apple.com/auth/keys"
    }
}
