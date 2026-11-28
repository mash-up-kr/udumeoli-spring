@file:Suppress("ThrowsCount")

package udumeoli.tripphoto.auth.service

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.web.client.RestClientResponseException
import udumeoli.tripphoto.auth.entity.OAuth2Provider

@Component
class KakaoTokenValidator(
    @Qualifier("socialLoginRestClient") private val restClient: RestClient,
) : SocialTokenValidator {
    companion object {
        private const val KAKAO_TOKEN_INFO_URL = "https://kapi.kakao.com/v1/user/access_token_info"
        private const val KAKAO_USER_INFO_URL = "https://kapi.kakao.com/v2/user/me"
    }

    override fun supports(provider: OAuth2Provider): Boolean = provider == OAuth2Provider.KAKAO

    override fun validate(token: String): SocialProfile {
        // 1. 토큰 유효성 검증
        validateTokenInfo(token)

        // 2. 사용자 정보 가져오기
        return fetchUserInfo(token)
    }

    private fun validateTokenInfo(accessToken: String) {
        try {
            restClient
                .get()
                .uri(KAKAO_TOKEN_INFO_URL)
                .headers { it.setBearerAuth(accessToken) }
                .retrieve()
                .toBodilessEntity()
        } catch (e: RestClientResponseException) {
            if (e.statusCode == HttpStatus.UNAUTHORIZED || e.statusCode == HttpStatus.BAD_REQUEST) {
                throw AuthException(
                    AuthErrorCode.INVALID_TOKEN,
                    HttpStatus.UNAUTHORIZED,
                    "error.auth.kakao-token-invalid",
                    e,
                )
            }
            throw unavailable(e)
        } catch (e: RestClientException) {
            throw unavailable(e)
        }
    }

    private fun unavailable(cause: Throwable) =
        AuthException(
            AuthErrorCode.EXTERNAL_API_ERROR,
            HttpStatus.SERVICE_UNAVAILABLE,
            "error.auth.kakao-user-unavailable",
            cause,
        )

    private fun fetchUserInfo(accessToken: String): SocialProfile {
        try {
            val body =
                restClient
                    .get()
                    .uri(KAKAO_USER_INFO_URL)
                    .headers { it.setBearerAuth(accessToken) }
                    .retrieve()
                    .body(Map::class.java)
                    ?: throw unavailable(IllegalStateException("Missing Kakao user info"))

            val providerUserId =
                body["id"]?.toString()
                    ?: throw AuthException(
                        AuthErrorCode.VALIDATION_ERROR,
                        HttpStatus.BAD_REQUEST,
                        "error.auth.kakao-user-invalid",
                    )

            val account = body["kakao_account"] as? Map<*, *>
            val profile = account?.get("profile") as? Map<*, *>

            return SocialProfile(
                provider = OAuth2Provider.KAKAO.registrationId,
                providerUserId = providerUserId,
                email = account?.get("email") as? String,
                profileImageUrl = profile?.get("profile_image_url") as? String,
            )
        } catch (e: RestClientException) {
            throw AuthException(
                AuthErrorCode.EXTERNAL_API_ERROR,
                HttpStatus.SERVICE_UNAVAILABLE,
                "error.auth.kakao-user-unavailable",
                e,
            )
        }
    }
}
