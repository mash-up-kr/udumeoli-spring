package udumeoli.tripphoto.auth

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.post
import udumeoli.tripphoto.auth.repository.RefreshTokenRepository
import udumeoli.tripphoto.auth.service.JwtTokenService
import udumeoli.tripphoto.user.entity.ServiceUser
import udumeoli.tripphoto.user.repository.ServiceUserRepository
import udumeoli.tripphoto.user.repository.SocialAccountRepository

@SpringBootTest(properties = ["spring.datasource.url=jdbc:h2:mem:jwtgraphql;MODE=Oracle;DB_CLOSE_DELAY=-1"])
@AutoConfigureMockMvc
@ActiveProfiles("local")
class JwtGraphQlSecurityIntegrationTest {
    @Autowired lateinit var mockMvc: MockMvc

    @Autowired lateinit var jwtTokenService: JwtTokenService

    @Autowired lateinit var refreshTokenRepository: RefreshTokenRepository

    @Autowired lateinit var serviceUserRepository: ServiceUserRepository

    @Autowired lateinit var socialAccountRepository: SocialAccountRepository

    @BeforeEach
    fun setUp() {
        cleanUp()
    }

    @AfterEach
    fun tearDown() {
        cleanUp()
    }

    private fun cleanUp() {
        refreshTokenRepository.deleteAll()
        socialAccountRepository.deleteAll()
        serviceUserRepository.deleteAll()
    }

    @Test
    fun `GraphQL은 Bearer access token의 사용자를 식별한다`() {
        val user = serviceUserRepository.save(ServiceUser(nickname = "JWT 회원", profileImage = 1L))
        val accessToken = jwtTokenService.issueTokenPair(requireNotNull(user.id)).response.accessToken

        mockMvc
            .post("/graphql") {
                header("Authorization", "Bearer $accessToken")
                contentType = MediaType.APPLICATION_JSON
                content = """{"query":"{ me { nickname } }"}"""
            }.andExpect {
                status { isOk() }
                jsonPath("$.data.me.nickname") { value("JWT 회원") }
            }
    }

    @Test
    fun `문서 캐시가 채워진 뒤에도 사용자 정보와 인증은 요청마다 확인한다`() {
        val first = serviceUserRepository.save(ServiceUser(nickname = "첫 회원", profileImage = 1L))
        val second = serviceUserRepository.save(ServiceUser(nickname = "둘째 회원", profileImage = 1L))
        val query = """{"query":"{ me { nickname } }"}"""
        listOf(first, second, first.copy(nickname = "바뀐 이름")).forEach { user ->
            serviceUserRepository.save(user)
            val token = jwtTokenService.issueTokenPair(requireNotNull(user.id)).response.accessToken
            mockMvc
                .post("/graphql") {
                    header("Authorization", "Bearer $token")
                    contentType = MediaType.APPLICATION_JSON
                    content = query
                }.andExpect {
                    status { isOk() }
                    jsonPath("$.data.me.nickname") { value(user.nickname) }
                }
        }
        mockMvc
            .post("/graphql") {
                contentType = MediaType.APPLICATION_JSON
                content = query
            }.andExpect {
                status { isOk() }
                jsonPath("$.errors[0].extensions.classification") { value("UNAUTHORIZED") }
            }
    }

    @Test
    fun `Bearer access token이 없으면 GraphQL 요청을 거절한다`() {
        mockMvc
            .post("/graphql") {
                contentType = MediaType.APPLICATION_JSON
                content = """{"query":"{ me { nickname } }"}"""
            }.andExpect {
                status { isOk() }
                jsonPath("$.errors[0].extensions.classification") { value("UNAUTHORIZED") }
            }
    }
}
