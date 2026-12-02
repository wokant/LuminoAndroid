package com.wokant.luminostudy.auth.domain

import com.wokant.luminostudy.auth.domain.model.MobileContext

/** Stores only the last navigation context; it is never used to authorize a request. */
interface MobileContextStore {
    fun read(userId: String): MobileContext?
    fun write(userId: String, context: MobileContext)
    fun clear()
}
