package com.englishwei.app

import android.app.Application
import android.content.Context
import com.englishwei.app.data.*
import com.englishwei.app.image.Photos
import kotlinx.coroutines.*
import javax.inject.Inject
import javax.inject.Provider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.components.SingletonComponent

@HiltAndroidApp
class EnglishWei : Application() {
    @Inject lateinit var sync: Provider<PracticeSync>
    @Inject lateinit var profiles: LocalProfiles

    override fun onCreate() {
        super.onCreate()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { sync.get().apply { schedule(); cleanup() } }
        }
    }
}

val Context.learningFiles get() = (applicationContext as EnglishWei).profiles.current().directory

@Module
@InstallIn(SingletonComponent::class)
object Services {
    @Provides fun profile(profiles: LocalProfiles) = profiles.current()
    @Provides fun photos(profile: LearningProfile): Photos = profile.photos
    @Provides fun store(profile: LearningProfile): Store = profile.db.store()
    @Provides fun training(profile: LearningProfile) = Training(profile.db, profile.binding)
    @Provides fun videos(profile: LearningProfile) = Videos(profile.db, profile.binding)
}
