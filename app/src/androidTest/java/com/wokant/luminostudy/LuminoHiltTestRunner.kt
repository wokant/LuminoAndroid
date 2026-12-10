package com.wokant.luminostudy

import android.app.Application
import android.os.Bundle
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner
import dagger.hilt.android.testing.HiltTestApplication

/** Installs Hilt's generated test component only in the androidTest target. */
class LuminoHiltTestRunner : AndroidJUnitRunner() {
    private var applicationMode: String? = null

    override fun onCreate(arguments: Bundle?) {
        applicationMode = arguments?.getString("applicationMode")
        super.onCreate(arguments)
    }

    override fun newApplication(
        classLoader: ClassLoader,
        appName: String,
        context: Context,
    ): Application = super.newApplication(
        classLoader,
        selectedApplicationName(applicationMode, appName),
        context,
    )

    companion object {
        internal fun selectedApplicationName(mode: String?, manifestApplicationName: String): String =
            if (mode == "production" || mode == "production-application") {
                manifestApplicationName
            } else {
                HiltTestApplication::class.java.name
            }
    }
}
