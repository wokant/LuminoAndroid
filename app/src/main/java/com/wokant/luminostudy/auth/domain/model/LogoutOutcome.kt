package com.wokant.luminostudy.auth.domain.model

/** Distinguishes completed remote revocation from durable local sign-out and preserved sessions. */
enum class LogoutOutcome {
    REMOTE_REVOCATION_CONFIRMED,
    LOCAL_LOGOUT_REVOCATION_PENDING,
    SESSION_PRESERVED_REVOCATION_NOT_QUEUED,
    LOCAL_LOGOUT_REMOTE_REVOCATION_UNAVAILABLE,
    NO_ACTIVE_SESSION
}
