package udumeoli.tripphoto.image.dto

import udumeoli.tripphoto.image.entity.Image
import udumeoli.tripphoto.user.dto.UserPayload
import udumeoli.tripphoto.user.dto.toPayload
import udumeoli.tripphoto.user.entity.ServiceUser
import java.time.LocalDateTime

data class ImagePayload(
    val id: Long,
    val originalUrl: String,
    val thumbnailUrl: String?,
    val uploader: UserPayload?,
    val createdAt: LocalDateTime,
)

fun Image.toPayload(
    uploader: ServiceUser?,
    apiBaseUrl: String,
): ImagePayload {
    // 공개 원본도 같은 조회 경로로 보내 캐시한다. 예전 썸네일 키는 이 경로에 매핑되지 않는다.
    val streamViaApi = encryptedKey != null || objectKey.startsWith(ORIGINAL_OBJECT_PREFIX)
    val imageUrl = if (streamViaApi) "${apiBaseUrl.trimEnd('/')}/api/images/$objectKey" else originalUrl
    return ImagePayload(
        id = requireNotNull(id),
        originalUrl = imageUrl,
        thumbnailUrl =
            when {
                thumbnailUrl.isNullOrBlank() -> imageUrl
                streamViaApi -> "$imageUrl/thumbnail"
                else -> thumbnailUrl
            },
        uploader = uploader?.toPayload(),
        createdAt = requireNotNull(createdAt),
    )
}

private const val ORIGINAL_OBJECT_PREFIX = "original/"
