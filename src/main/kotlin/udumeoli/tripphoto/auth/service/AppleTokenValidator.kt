package udumeoli.tripphoto.auth.service

import com.fasterxml.jackson.databind.ObjectMapper
import com.github.benmanes.caffeine.cache.Caffeine
import io.jsonwebtoken.JwtException
import io.jsonwebtoken.Jwts
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import udumeoli.tripphoto.auth.entity.OAuth2Provider
import java.io.IOException
import java.math.BigInteger
import java.security.KeyFactory
import java.security.PublicKey
import java.security.spec.RSAPublicKeySpec
import java.time.Duration
import java.util.Base64

@Component
class AppleTokenValidator(
    @Value("\${spring.security.oauth2.client.registration.apple.client-id}")
    private val appleWebClientId: String,
    @Value("\${auth.platforms.ios.apple-client-id:}")
    private val appleIosClientId: String?,
    private val objectMapper: ObjectMapper,
    @Qualifier("socialLoginRestClient") private val restClient: RestClient,
) : SocialTokenValidator {
    companion object {
        private const val APPLE_PUBLIC_KEYS_URL = "https://appleid.apple.com/auth/keys"
        private const val APPLE_ISSUER = "https://appleid.apple.com"
        private val KEY_CACHE_TTL = Duration.ofHours(1)
        private val UNKNOWN_KEY_REFRESH_INTERVAL = Duration.ofMinutes(1)
    }

    private val publicKeys =
        Caffeine
            .newBuilder()
            .maximumSize(1)
            .expireAfterWrite(KEY_CACHE_TTL)
            .build<String, Map<String, PublicKey>>()
    private val unknownKeyRefresh =
        Caffeine
            .newBuilder()
            .maximumSize(1)
            .expireAfterWrite(UNKNOWN_KEY_REFRESH_INTERVAL)
            .build<String, Boolean>()

    private val allowedAudiences =
        buildSet {
            add(appleWebClientId)
            appleIosClientId?.takeIf { it.isNotBlank() }?.let { add(it) }
        }

    override fun supports(provider: OAuth2Provider): Boolean = provider == OAuth2Provider.APPLE

    override fun validate(token: String): SocialProfile {
        val publicKey = getApplePublicKey(token)

        val claims =
            try {
                val parsedClaims =
                    Jwts
                        .parser()
                        .verifyWith(publicKey as java.security.interfaces.RSAPublicKey)
                        .requireIssuer(APPLE_ISSUER)
                        .build()
                        .parseSignedClaims(token)
                        .payload

                val tokenAudiences = parsedClaims.audience ?: emptySet()
                val hasValidAudience = tokenAudiences.any { it in allowedAudiences }

                if (!hasValidAudience) {
                    throw AuthException(
                        AuthErrorCode.INVALID_TOKEN,
                        HttpStatus.UNAUTHORIZED,
                        "error.auth.apple-audience-invalid",
                    )
                }

                parsedClaims
            } catch (e: JwtException) {
                throw AuthException(
                    AuthErrorCode.INVALID_TOKEN,
                    HttpStatus.UNAUTHORIZED,
                    "error.auth.apple-token-invalid",
                    e,
                )
            }

        return SocialProfile(
            provider = OAuth2Provider.APPLE.registrationId,
            providerUserId = claims.subject,
            email = claims["email"] as? String,
            profileImageUrl = null,
        )
    }

    @Synchronized
    private fun getApplePublicKey(token: String): PublicKey {
        val kid = extractKidFromToken(token)
        val cached = publicKeys.getIfPresent(APPLE_ISSUER)
        cached?.get(kid)?.let { return it }

        if (cached != null) {
            if (unknownKeyRefresh.getIfPresent(APPLE_ISSUER) != null) {
                throw keyNotFound()
            }
            // A new kid can indicate key rotation; arbitrary kids must not trigger unlimited HTTP requests.
            unknownKeyRefresh.put(APPLE_ISSUER, true)
        }
        val keys = fetchApplePublicKeys()
        publicKeys.put(APPLE_ISSUER, keys)
        return keys[kid] ?: throw keyNotFound()
    }

    private fun keyNotFound() =
        AuthException(
            AuthErrorCode.INVALID_TOKEN,
            HttpStatus.UNAUTHORIZED,
            "error.auth.apple-key-not-found",
        )

    private fun extractKidFromToken(token: String): String =
        try {
            val header = token.substringBefore('.')
            val decodedHeader = Base64.getUrlDecoder().decode(header)
            val headerMap = objectMapper.readValue(decodedHeader, Map::class.java) ?: throw invalidHeader()
            (headerMap["kid"] as? String)?.takeIf { it.isNotBlank() }
                ?: throw invalidHeader()
        } catch (e: IllegalArgumentException) {
            throw invalidHeader(e)
        } catch (e: IOException) {
            throw invalidHeader(e)
        }

    private fun invalidHeader(cause: Throwable? = null) =
        AuthException(
            AuthErrorCode.INVALID_TOKEN,
            HttpStatus.UNAUTHORIZED,
            "error.auth.apple-header-invalid",
            cause,
        )

    private fun fetchApplePublicKeys(): Map<String, PublicKey> =
        try {
            val jwks =
                restClient
                    .get()
                    .uri(APPLE_PUBLIC_KEYS_URL)
                    .retrieve()
                    .body(Map::class.java)
            val keys =
                (jwks?.get("keys") as? List<*>)
                    ?.associate { raw ->
                        val key = raw as? Map<*, *> ?: throw IllegalArgumentException("Invalid Apple key")
                        val kid = key["kid"] as? String ?: throw IllegalArgumentException("Missing Apple key ID")
                        kid to createPublicKey(key)
                    }?.takeIf { it.isNotEmpty() } ?: throw IllegalArgumentException("Missing Apple keys")
            keys
        } catch (e: RestClientException) {
            throw keysUnavailable(e)
        } catch (e: IllegalArgumentException) {
            throw keysUnavailable(e)
        } catch (e: java.security.GeneralSecurityException) {
            throw keysUnavailable(e)
        }

    private fun keysUnavailable(cause: Throwable) =
        AuthException(
            AuthErrorCode.EXTERNAL_API_ERROR,
            HttpStatus.SERVICE_UNAVAILABLE,
            "error.auth.apple-keys-unavailable",
            cause,
        )

    private fun createPublicKey(key: Map<*, *>): PublicKey {
        val n =
            key["n"] as? String
                ?: throw AuthException(
                    AuthErrorCode.INVALID_TOKEN,
                    HttpStatus.UNAUTHORIZED,
                    "error.auth.apple-key-invalid",
                )
        val e =
            key["e"] as? String
                ?: throw AuthException(
                    AuthErrorCode.INVALID_TOKEN,
                    HttpStatus.UNAUTHORIZED,
                    "error.auth.apple-key-invalid",
                )

        val modulus = BigInteger(1, Base64.getUrlDecoder().decode(n))
        val exponent = BigInteger(1, Base64.getUrlDecoder().decode(e))

        val spec = RSAPublicKeySpec(modulus, exponent)
        val keyFactory = KeyFactory.getInstance("RSA")
        return keyFactory.generatePublic(spec)
    }
}
