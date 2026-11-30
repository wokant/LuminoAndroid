package com.wokant.luminostudy.auth.data.security

import android.content.Context
import com.wokant.luminostudy.auth.domain.MobileContextStore
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Persists a preference only. The app always validates it against a fresh /auth/me response. */
@Singleton
class PreferencesMobileContextStore @Inject constructor(
    @ApplicationContext context: Context
) : MobileContextStore {
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    @Synchronized
    override fun read(userId: String): MobileContext? {
        if (preferences.getString(USER_ID, null) != userId) return null
        val schoolId = preferences.getString(SCHOOL_ID, null)?.takeIf(String::isNotBlank) ?: return null
        val role = preferences.getString(ROLE, null)?.let { value ->
            MobileRole.entries.firstOrNull { it.name == value }
        } ?: return null
        return MobileContext(schoolId, role)
    }

    @Synchronized
    override fun write(userId: String, context: MobileContext) {
        check(
            preferences.edit()
                .putString(USER_ID, userId)
                .putString(SCHOOL_ID, context.schoolId)
                .putString(ROLE, context.role.name)
                .commit()
        )
    }

    @Synchronized
    override fun clear() {
        preferences.edit().clear().commit()
    }

    private companion object {
        const val PREFERENCES = "lumino_mobile_context"
        const val USER_ID = "user_id"
        const val SCHOOL_ID = "school_id"
        const val ROLE = "role"
    }
}
