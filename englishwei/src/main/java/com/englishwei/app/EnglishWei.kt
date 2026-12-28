package com.englishwei.app

import android.app.Application
import android.content.Context
import androidx.room.Room
import com.englishwei.app.data.EnglishDatabase
import com.englishwei.app.data.Store
import com.englishwei.app.data.VisionApi
import com.englishwei.app.data.ArkKeyStore
import com.englishwei.app.data.arkApi
import com.englishwei.app.data.PracticeSync
import kotlinx.coroutines.*
import javax.inject.Inject
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@HiltAndroidApp
class EnglishWei : Application() {
    @Inject lateinit var sync: PracticeSync
    override fun onCreate() {
        super.onCreate()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { sync.schedule(); sync.cleanup() }
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
object Services {
    @Provides @Singleton fun database(@ApplicationContext context: Context): EnglishDatabase =
        Room.databaseBuilder(context, EnglishDatabase::class.java, "englishwei.db").build()

    @Provides @Singleton fun store(database: EnglishDatabase): Store = database.store()

    @Provides @Singleton fun api(): VisionApi = arkApi()

    @Provides @Singleton fun keys(@ApplicationContext context: Context): ArkKeyStore =
        ArkKeyStore(context.noBackupFilesDir)
}
