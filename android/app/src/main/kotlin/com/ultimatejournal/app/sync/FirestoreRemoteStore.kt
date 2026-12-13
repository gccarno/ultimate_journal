package com.ultimatejournal.app.sync

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await

/** [RemoteStore] over Cloud Firestore: `users/{uid}/{collection}/{id}`. */
class FirestoreRemoteStore(private val db: FirebaseFirestore) : RemoteStore {
    private fun coll(uid: String, collection: String) = db.collection("users").document(uid).collection(collection)

    override suspend fun pullSince(uid: String, collection: String, cursor: Cursor?): List<RemoteDoc> {
        var q: Query = coll(uid, collection)
        if (cursor != null) q = q.whereGreaterThanOrEqualTo("syncedAt", Timestamp(cursor.seconds, cursor.nanos))
        val snap = q.orderBy("syncedAt").get(Source.SERVER).await()
        return snap.documents.mapNotNull { d ->
            val ts = d.getTimestamp("syncedAt") ?: return@mapNotNull null
            RemoteDoc(d.id, d.data.orEmpty(), Cursor(ts.seconds, ts.nanoseconds))
        }
    }

    override suspend fun pushIfNewer(uid: String, collection: String, id: String, doc: Map<String, Any?>): PushOutcome {
        val ref = coll(uid, collection).document(id)
        val mine = doc["updatedAt"] as String
        return db.runTransaction { tx ->
            val snap = tx.get(ref)
            // A remote doc whose updatedAt is missing or not a String counts as older (the web does the same).
            val theirs = if (snap.exists()) snap.get("updatedAt") as? String else null
            when {
                theirs == null || theirs < mine -> {
                    tx.set(ref, doc + ("syncedAt" to FieldValue.serverTimestamp()))
                    PushOutcome.Written
                }
                theirs > mine -> PushOutcome.RemoteNewer(snap.data.orEmpty())
                else -> PushOutcome.Same
            }
        }.await()
    }
}
