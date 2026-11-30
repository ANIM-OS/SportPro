package dev.dreamteam.sportpro.ui.callups

import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source

/**
 * Borrado en cascada de un partido: alineación (jugadores, posiciones, accesos de tutores y documento),
 * eventos con su historial (US-13/14),
 * respuestas de disponibilidad, convocatorias y, al final, el partido.
 * Lo usan "Cancelar partido" (US-09) y la eliminación de equipos (US-03).
 */
class MatchCleanup(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    fun deleteTeamMatches(teamId: String, done: () -> Unit, failed: (Exception) -> Unit) {
        firestore.collection("matchFixtures").whereEqualTo("teamId", teamId).get(Source.SERVER)
            .addOnSuccessListener { snapshot ->
                val matches = snapshot.documents
                fun next(index: Int) {
                    if (index == matches.size) done()
                    else deleteMatch(matches[index].reference, { next(index + 1) }, failed)
                }
                next(0)
            }.addOnFailureListener(failed)
    }

    fun deleteMatch(fixture: DocumentReference, done: () -> Unit, failed: (Exception) -> Unit) {
        val lineup = firestore.collection("matchLineups").document(fixture.id)
        fun deleteSelections() {
            val ownerId = auth.currentUser?.uid ?: return failed(IllegalStateException("La sesión terminó"))
            firestore.collection("matchCallupPlayers")
                .whereEqualTo("ownerId", ownerId).whereEqualTo("matchId", fixture.id).limit(100)
                .get(Source.SERVER).addOnSuccessListener { snapshot ->
                    if (snapshot.isEmpty) {
                        // Eventos y su historial (US-13/14, D2): solo existen en partidos ya iniciados, así que
                        // en la práctica solo los borra la eliminación del equipo (cancelar es solo para futuros).
                        dev.dreamteam.sportpro.data.repository.FirestoreMatchEventStore.deleteMatchEvents(firestore, fixture.id, {
                            // US-23/24: el resumen se borra antes que el partido (las reglas lo comprueban con él).
                            dev.dreamteam.sportpro.data.repository.MatchSummaryRepository.deleteForMatch(firestore, fixture.id, {
                                fixture.delete().addOnSuccessListener { done() }.addOnFailureListener(failed)
                            }, failed)
                        }, failed)
                    } else {
                        val responses = snapshot.documents.map { selection ->
                            firestore.collection("matchAvailability").document(selection.id).get(Source.SERVER)
                        }
                        Tasks.whenAllSuccess<DocumentSnapshot>(responses).addOnSuccessListener { responseDocs ->
                            val batch = firestore.batch()
                            responseDocs.filter { it.exists() }.forEach { batch.delete(it.reference) }
                            snapshot.documents.forEach { batch.delete(it.reference) }
                            batch.commit().addOnSuccessListener { deleteSelections() }.addOnFailureListener(failed)
                        }.addOnFailureListener(failed)
                    }
                }.addOnFailureListener(failed)
        }
        fun deleteLineup() {
            lineup.collection("players").limit(5).get(Source.SERVER).addOnSuccessListener { snapshot ->
                if (!snapshot.isEmpty) {
                    val batch = firestore.batch()
                    snapshot.documents.forEach { player ->
                        if (player.getString("kind") == "STARTER") {
                            player.getString("position")?.let { batch.delete(lineup.collection("slots").document(it)) }
                        }
                        batch.delete(player.reference)
                    }
                    batch.commit().addOnSuccessListener { deleteLineup() }.addOnFailureListener(failed)
                } else {
                    deleteLineupSlots(lineup, {
                        deleteLineupDocs(lineup.collection("guardians"), {
                            lineup.get(Source.SERVER).addOnSuccessListener { parent ->
                                if (parent.exists()) lineup.delete().addOnSuccessListener { deleteSelections() }.addOnFailureListener(failed)
                                else deleteSelections()
                            }.addOnFailureListener(failed)
                        }, failed)
                    }, failed)
                }
            }.addOnFailureListener(failed)
        }
        deleteLineup()
    }

    private fun deleteLineupSlots(lineup: DocumentReference, done: () -> Unit, failed: (Exception) -> Unit) =
        deleteLineupDocs(lineup.collection("slots"), done, failed)

    /** Borra de 10 en 10 una subcolección de la alineación (casillas sueltas o accesos de tutores, US-11). */
    private fun deleteLineupDocs(docs: CollectionReference, done: () -> Unit, failed: (Exception) -> Unit) {
        docs.limit(10).get(Source.SERVER).addOnSuccessListener { snapshot ->
            if (snapshot.isEmpty) done()
            else {
                val batch = firestore.batch()
                snapshot.documents.forEach { batch.delete(it.reference) }
                batch.commit().addOnSuccessListener { deleteLineupDocs(docs, done, failed) }.addOnFailureListener(failed)
            }
        }.addOnFailureListener(failed)
    }
}
