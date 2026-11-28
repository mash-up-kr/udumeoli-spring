package udumeoli.tripphoto.image.controller

import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RestController
import java.net.URI
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

@RestController
class ImageStreamController(
    @Value("\${app.security.kms-master-key}") private val masterKey: String,
) {
    /**
     * 이미지 URL을 Go 이미지 서버(Nginx 경유)의 서명된 URL로 리다이렉트한다.
     * 이 경로에는 아직 팟 멤버 권한 검사가 없다.
     */
    @GetMapping("/api/images/original/{fileName}")
    fun redirectOriginal(
        @PathVariable fileName: String,
    ): ResponseEntity<Void> = createRedirect("original/$fileName", "original")

    @GetMapping("/api/images/original/{fileName}/thumbnail")
    fun redirectThumbnail(
        @PathVariable fileName: String,
    ): ResponseEntity<Void> = createRedirect("original/$fileName", "thumb")

    @GetMapping("/api/images/original/campaign/{fileName}")
    fun redirectCampaignOriginal(
        @PathVariable fileName: String,
    ): ResponseEntity<Void> = createRedirect("original/campaign/$fileName", "original")

    @GetMapping("/api/images/original/campaign/{fileName}/thumbnail")
    fun redirectCampaignThumbnail(
        @PathVariable fileName: String,
    ): ResponseEntity<Void> = createRedirect("original/campaign/$fileName", "thumb")

    private fun createRedirect(
        objectKey: String,
        type: String,
    ): ResponseEntity<Void> =
        ResponseEntity
            .status(HttpStatus.FOUND)
            .location(signedLocation(objectKey, type, System.currentTimeMillis() / MILLIS_PER_SECOND))
            .build()

    internal fun signedLocation(
        objectKey: String,
        type: String,
        nowSeconds: Long,
    ): URI {
        // 5분 동안 같은 URL을 발급하고, 마지막 발급 시점에도 10분 이상 유효하게 둔다.
        val expires = ((nowSeconds / URL_WINDOW_SECONDS) + 1) * URL_WINDOW_SECONDS + MIN_VALIDITY_SECONDS
        val payload = "$objectKey:$expires"
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(masterKey.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val sigBytes = mac.doFinal(payload.toByteArray(Charsets.UTF_8))
        val sig = Base64.getUrlEncoder().withoutPadding().encodeToString(sigBytes)

        return URI.create("/stream/$objectKey?type=$type&expires=$expires&sig=$sig")
    }

    companion object {
        private const val MILLIS_PER_SECOND = 1_000L
        private const val URL_WINDOW_SECONDS = 5 * 60L
        private const val MIN_VALIDITY_SECONDS = 10 * 60L
    }
}
