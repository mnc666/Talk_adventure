package com.englishwei.app.data

import android.content.Context
import androidx.room.Room
import com.englishwei.app.image.Photos
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

class LearningProfile(val binding: String, val directory: File, val db: EnglishDatabase, val photos: Photos)

// The first tester keeps the pre-beta installation. Subsequent testers get separate databases,
// media directories and cleanup scopes. A worker always checks the binding it was enqueued with.
@Singleton
class LocalProfiles @Inject constructor(@ApplicationContext private val context: Context,
                                       val session: BetaApi) {
    private val opened = mutableMapOf<String, LearningProfile>()

    @Synchronized fun current(): LearningProfile {
        val session = this.session.access.value
        val id = session.profile
        val profile = opened.getOrPut(id) {
            val dir = if (id.isEmpty()) context.filesDir else File(context.filesDir, "profiles/$id")
            val name = if (id.isEmpty()) "englishwei.db" else "englishwei-$id.db"
            val db = Room.databaseBuilder(context, EnglishDatabase::class.java, name).build()
            LearningProfile(session.binding, dir, db, Photos(context, db.store(), dir))
        }
        return if (session.binding == profile.binding) profile
        else LearningProfile(session.binding, profile.directory, profile.db, profile.photos)
    }
}
