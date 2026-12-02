package com.wokant.luminostudy.di

import com.wokant.luminostudy.studentdashboard.data.StudentDashboardRemoteRepository
import com.wokant.luminostudy.studentdashboard.domain.LoadStudentDashboard
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class StudentDashboardBindings {
    @Binds
    @Singleton
    abstract fun repository(implementation: StudentDashboardRemoteRepository): StudentDashboardRepository
}

@Module
@InstallIn(SingletonComponent::class)
object StudentDashboardUseCaseModule {
    @Provides
    @Singleton
    fun loadStudentDashboard(repository: StudentDashboardRepository) = LoadStudentDashboard(repository)
}
