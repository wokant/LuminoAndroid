package com.wokant.luminostudy.network

object ApiBaseUrl {
    fun requireConfigured(configuredUrl: String?): String = configuredUrl?.takeIf(String::isNotBlank)
        ?: throw ApiFailure.NotConfigured
}
