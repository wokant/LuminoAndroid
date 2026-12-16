package com.wokant.luminostudy.features.student.tasks.presentation

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

interface StudentTaskWriteStore {
    fun contains(key: StudentWriteKey): Boolean
    fun claim(key: StudentWriteKey): Boolean
    fun remove(key: StudentWriteKey)
}

// Only a one-way key and a pending flag are stored. Academic text is never persisted.
@Singleton
class PreferencesStudentTaskWriteStore @Inject constructor(@ApplicationContext context: Context) : StudentTaskWriteStore {
    private val preferences = context.getSharedPreferences("student_task_pending_writes", Context.MODE_PRIVATE)

    private fun digest(key: StudentWriteKey): String {
        val parts = listOf(key.user, key.school, key.year, key.task)
        val encoded = parts.joinToString("") { "${it.length}:${it}" }.toByteArray(Charsets.UTF_8)
        return MessageDigest.getInstance("SHA-256").digest(encoded).joinToString("") { "%02x".format(it) }
    }

    @Synchronized override fun contains(key: StudentWriteKey) = preferences.contains(digest(key))
    @Synchronized override fun claim(key: StudentWriteKey): Boolean {
        val id = digest(key)
        if (preferences.contains(id)) return false
        check(preferences.edit().putBoolean(id, true).commit())
        return true
    }
    @Synchronized override fun remove(key: StudentWriteKey) {
        check(preferences.edit().remove(digest(key)).commit())
    }
}

@dagger.Module
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
abstract class StudentTaskWriteStoreModule {
    @dagger.Binds abstract fun bindStore(store: PreferencesStudentTaskWriteStore): StudentTaskWriteStore
}
