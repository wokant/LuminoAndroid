package com.wokant.luminostudy.features.student.tasks

import com.wokant.luminostudy.features.student.tasks.presentation.StudentTaskWriteStore
import com.wokant.luminostudy.features.student.tasks.presentation.StudentWriteKey

class MemoryStudentTaskWriteStore : StudentTaskWriteStore {
    private val keys = mutableSetOf<StudentWriteKey>()
    override fun contains(key: StudentWriteKey) = key in keys
    override fun claim(key: StudentWriteKey) = keys.add(key)
    override fun remove(key: StudentWriteKey) { keys.remove(key) }
}
