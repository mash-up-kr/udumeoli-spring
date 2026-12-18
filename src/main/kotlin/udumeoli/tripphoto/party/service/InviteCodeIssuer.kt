package udumeoli.tripphoto.party.service

import org.springframework.stereotype.Component
import udumeoli.tripphoto.common.graphql.GraphQlDomainException
import udumeoli.tripphoto.common.graphql.GraphQlErrorCode
import udumeoli.tripphoto.common.i18n.MessageKeys
import udumeoli.tripphoto.party.repository.PartyRepository
import java.security.SecureRandom

@Component
class InviteCodeIssuer(
    private val partyRepository: PartyRepository,
) {
    fun issue(): InviteCode {
        repeat(INVITE_CODE_GENERATION_ATTEMPTS) {
            val inviteCode = generateInviteCode()
            if (!partyRepository.existsByInviteCode(inviteCode.value)) {
                return inviteCode
            }
        }
        throw GraphQlDomainException(
            GraphQlErrorCode.INVITE_CODE_CONFLICT,
            MessageKeys.Invite.CONFLICT,
        )
    }

    // 새로 발급하는 코드는 숫자만 쓴다. 기존 영문+숫자 코드는 마이그레이션하지 않으므로
    // InviteCode.parse는 옛 코드도 계속 받아들인다.
    private fun generateInviteCode(): InviteCode {
        val code =
            (1..InviteCode.LENGTH)
                .map { INVITE_CODE_DIGITS[random.nextInt(INVITE_CODE_DIGITS.length)] }
                .joinToString("")
        return InviteCode.parse(code)
    }

    companion object {
        private const val INVITE_CODE_GENERATION_ATTEMPTS = 10
        private const val INVITE_CODE_DIGITS = "0123456789"
        private val random = SecureRandom()
    }
}
