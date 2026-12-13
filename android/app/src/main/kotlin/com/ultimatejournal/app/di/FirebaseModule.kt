package com.ultimatejournal.app.di

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import com.ultimatejournal.app.data.LocalStore
import com.ultimatejournal.app.sync.FirestoreRemoteStore
import com.ultimatejournal.app.sync.RemoteStore
import com.ultimatejournal.app.sync.SyncEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object FirebaseModule {
    @Provides @Singleton
    fun firestore(): FirebaseFirestore = FirebaseFirestore.getInstance().apply {
        firestoreSettings = FirebaseFirestoreSettings.Builder()
            .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
            .build()
    }

    @Provides @Singleton fun auth(): FirebaseAuth = FirebaseAuth.getInstance()

    @Provides @Singleton fun remoteStore(db: FirebaseFirestore): RemoteStore = FirestoreRemoteStore(db)

    @Provides @Singleton fun syncEngine(local: LocalStore, remote: RemoteStore): SyncEngine = SyncEngine(local, remote)
}
