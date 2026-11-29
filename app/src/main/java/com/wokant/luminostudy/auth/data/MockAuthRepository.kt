package com.wokant.luminostudy.auth.data

import com.wokant.luminostudy.auth.domain.AuthRepository
import com.wokant.luminostudy.auth.domain.AuthResult
import com.wokant.luminostudy.auth.domain.AuthRole

/** Local synthetic data only. This repository never creates or persists an authenticated session. */
class MockAuthRepository : AuthRepository {
    override fun authenticate(email: String, password: String): AuthResult = when {
        email.equals("estudiante@lumino.test", ignoreCase = true) && password == "LuminoDemo26!" ->
            AuthResult.Accepted(AuthRole.STUDENT)
        email.equals("acudiente@lumino.test", ignoreCase = true) && password == "LuminoDemo26!" ->
            AuthResult.Accepted(AuthRole.GUARDIAN)
        email.equals("profesor@lumino.test", ignoreCase = true) && password == "LuminoDemo26!" ->
            AuthResult.Accepted(AuthRole.TEACHER)
        else -> AuthResult.Rejected
    }
}
