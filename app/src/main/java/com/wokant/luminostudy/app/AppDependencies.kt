package com.wokant.luminostudy.app

import com.wokant.luminostudy.auth.data.MockAuthRepository
import com.wokant.luminostudy.auth.domain.DemoSignIn
import com.wokant.luminostudy.auth.presentation.LoginViewModel

class AppDependencies {
    fun createLoginViewModel() = LoginViewModel(DemoSignIn(MockAuthRepository()))
}
