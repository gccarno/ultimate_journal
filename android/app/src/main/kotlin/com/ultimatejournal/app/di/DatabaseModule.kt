package com.ultimatejournal.app.di

import android.content.Context
import androidx.room.Room
import com.ultimatejournal.app.data.JournalDao
import com.ultimatejournal.app.data.JournalDatabase
import com.ultimatejournal.app.data.LocalStore
import com.ultimatejournal.app.data.RoomLocalStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context): JournalDatabase =
        Room.databaseBuilder(context, JournalDatabase::class.java, JournalDatabase.NAME)
            .addMigrations(JournalDatabase.MIGRATION_1_2)
            .build()

    @Provides fun dao(db: JournalDatabase): JournalDao = db.dao()

    @Provides @Singleton fun localStore(store: RoomLocalStore): LocalStore = store

    @Provides @Singleton fun clock(): Clock = Clock.systemUTC()
}
