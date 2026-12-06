package dev.benyamin.lethe.data.settings

import kotlinx.coroutines.flow.Flow

interface OnboardingRepository {

    val onboardingCompleted: Flow<Boolean>

    suspend fun completeOnboarding()
}
