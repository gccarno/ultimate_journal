package com.ultimatejournal.app.auth

import android.app.Activity
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.ultimatejournal.app.sync.SyncEngine
import com.ultimatejournal.app.sync.SyncScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class SignedInUser(val uid: String, val email: String?)

@Singleton
class AuthRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val auth: FirebaseAuth,
    private val engine: SyncEngine,
    private val scheduler: SyncScheduler,
) {
    /** The OAuth web client id from google-services.json; null means cloud sync is not set up. */
    val webClientId: String? = context.resources
        .getIdentifier("default_web_client_id", "string", context.packageName)
        .takeIf { it != 0 }
        ?.let(context::getString)

    private val _user = MutableStateFlow(auth.currentUser?.toSignedIn())
    val user: StateFlow<SignedInUser?> = _user

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    init {
        auth.addAuthStateListener { _user.value = it.currentUser?.toSignedIn() }
    }

    private fun com.google.firebase.auth.FirebaseUser.toSignedIn() = SignedInUser(uid, email)

    suspend fun signIn(activity: Activity): Result<Unit> {
        val clientId = webClientId ?: return Result.failure(IllegalStateException("Cloud sync is not set up"))
        return try {
            val idToken = GoogleSignIn.idToken(activity, clientId)
            val result = auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
            val uid = result.user?.uid ?: error("Sign-in returned no user")
            engine.onSignedIn(uid)
            scheduler.now()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Signs out of Firebase and clears the credential state; local data is kept. */
    fun signOut() {
        auth.signOut()
        scope.launch {
            try {
                CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                // Best effort: the Firebase session is already gone.
            }
        }
    }
}
