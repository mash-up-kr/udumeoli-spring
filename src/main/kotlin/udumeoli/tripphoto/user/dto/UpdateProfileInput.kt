package udumeoli.tripphoto.user.dto

data class UpdateProfileInput(
    val nickname: String,
    val profileImage: Long?,
    val defaultCountryCode: String? = null,
)
