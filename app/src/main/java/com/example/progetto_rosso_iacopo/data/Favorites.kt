package com.example.progetto_rosso_iacopo.data
import androidx.lifecycle.MutableLiveData
import com.example.progetto_rosso_iacopo.data.model.WorkoutRoutine
import com.example.progetto_rosso_iacopo.utils.FetchResult
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.example.progetto_rosso_iacopo.utils.fetch
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await

class Favorites(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private fun favoritesCollection(): CollectionReference? {
        val uid = auth.currentUser?.uid ?: return null
        return db.collection("users").document(uid).collection("favorites")
    }

    private fun requireFavorites(): CollectionReference =
        favoritesCollection() ?: throw IllegalStateException("Utente non autenticato")

    fun observeFavorites(): Flow<List<String>> {
        val col = favoritesCollection() ?: return flowOf(emptyList())
        return callbackFlow {
            val reg = col.addSnapshotListener { snap, err ->
                if (err != null) { close(err); return@addSnapshotListener }
                trySend(snap?.documents?.map { it.id }.orEmpty())
            }
            awaitClose { reg.remove() }
        }
    }

    suspend fun getFavoriteIds(): Set<String> =
        requireFavorites().get().await().documents.map { it.id }.toSet()

    suspend fun setFavorite(workoutRoutineId: String, isFavorite: Boolean) {
        val ref = requireFavorites().document(workoutRoutineId)
        if (isFavorite) {
            ref.set(mapOf("savedAt" to FieldValue.serverTimestamp())).await()
        } else {
            ref.delete().await()
        }
    }

    suspend fun getFavoriteCount(workoutRoutineId: String): Long {
        return db.collectionGroup("favorites")
            .whereEqualTo(FieldPath.documentId(), workoutRoutineId)
            .count()
            .get(AggregateSource.SERVER)
            .await()
            .count
    }

    suspend fun toggleFavorite(workoutRoutineId: String) {
        val ref = requireFavorites().document(workoutRoutineId)
        if (ref.get().await().exists()) {
            ref.delete().await()
        } else {
            ref.set(mapOf("savedAt" to FieldValue.serverTimestamp())).await()
        }
    }
}