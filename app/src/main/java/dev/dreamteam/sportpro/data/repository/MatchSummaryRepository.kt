package dev.dreamteam.sportpro.data.repository

import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.RequestOptions
import com.google.firebase.ai.type.thinkingConfig
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import dev.dreamteam.sportpro.data.model.DraftResult
import dev.dreamteam.sportpro.data.model.MatchEventRecord
import dev.dreamteam.sportpro.data.model.MatchSummaries
import dev.dreamteam.sportpro.data.model.MatchSummary
import dev.dreamteam.sportpro.data.model.SummaryStatus

/** US-23: quien redacta la narración. Interfaz para poder usar un generador falso en las pruebas. */
interface SummaryGenerator {
    val modelName: String
    suspend fun generate(prompt: String): String
}

/**
 * US-23 #5: Firebase AI Logic con la Gemini Developer API (GenerativeBackend.googleAI()), que funciona en
 * el plan Spark. La clave de Gemini la guarda Firebase: no está en el código ni en el APK.
 */
class FirebaseSummaryGenerator(private val candidates: List<String> = MODEL_CANDIDATES) : SummaryGenerator {
    /** Modelo en uso: el primero de la lista que no fue rechazado como "no disponible". */
    override var modelName: String = candidates.first()
        private set

    /**
     * Sin "thinking" (thinkingBudget = 0): con él, gemini-3.5-flash tardaba ~78 s y gastaba los tokens en
     * pensar; sin él, ~5 s. 600 tokens alcanzan para 150-250 palabras. Cada intento espera como máximo 60 s.
     */
    private fun model(name: String) = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
        modelName = name,
        generationConfig = generationConfig {
            temperature = 0.3f
            maxOutputTokens = MAX_OUTPUT_TOKENS
            thinkingConfig = thinkingConfig { thinkingBudget = 0 }
        },
        requestOptions = RequestOptions(timeoutInMillis = TIMEOUT_MILLIS)
    )

    override suspend fun generate(prompt: String): String {
        val start = candidates.indexOf(modelName).coerceAtLeast(0)
        var last: Exception? = null
        for (name in candidates.drop(start)) {
            try {
                val text = generateWithRetry(name, prompt)
                modelName = name
                return text
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val kind = MatchSummaries.aiError(e)
                // Detalle técnico solo en el log (adb logcat -s SportProAI); la pantalla muestra un mensaje por tipo.
                android.util.Log.e(TAG, "Fallo de Firebase AI Logic ($kind) con $name", e)
                last = e
                // Solo se pasa al siguiente modelo si este no está disponible; un timeout no se reintenta.
                if (kind != MatchSummaries.AiError.MODEL) throw e
            }
        }
        throw last ?: IllegalStateException("Sin modelos de IA configurados")
    }

    /** Si el modelo está saturado (503 "high demand"), un solo reintento a los 3 s; cada intento con su límite de 60 s. */
    private suspend fun generateWithRetry(name: String, prompt: String): String = try {
        model(name).generateContent(prompt).text.orEmpty()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        if (MatchSummaries.aiError(e) != MatchSummaries.AiError.BUSY) throw e
        android.util.Log.w(TAG, "Modelo $name saturado; se reintenta una vez", e)
        kotlinx.coroutines.delay(BUSY_RETRY_MILLIS)
        model(name).generateContent(prompt).text.orEmpty()
    }

    companion object {
        const val BUSY_RETRY_MILLIS = 3_000L
        /**
         * Candidatos de la familia Gemini Flash (Gemini Developer API, nivel gratuito), del más rápido al de
         * respaldo. Probados el 2026-11-28 sin thinking: gemini-3.5-flash ~5 s; gemini-3.8-flash más de 120 s.
         * gemini-2.5-flash ya no está disponible para proyectos nuevos y gemini-3-flash no existe.
         * Si un modelo se retira, se usa el siguiente.
         */
        val MODEL_CANDIDATES = listOf("gemini-3.5-flash", "gemini-3.8-flash", "gemini-flash-latest")
        const val MAX_OUTPUT_TOKENS = 600
        const val TIMEOUT_MILLIS = 60_000L
        const val TAG = "SportProAI"
    }
}

/** Arma el prompt y pide el borrador. Sin eventos válidos no llama a la IA (US-23 #4). */
class MatchSummaryService(private val generator: SummaryGenerator) {
    suspend fun draft(events: List<MatchEventRecord>, ownName: String, opponent: String): DraftResult {
        val prompt = MatchSummaries.prompt(events, ownName, opponent) ?: return DraftResult.NoValidEvents
        return try {
            val text = MatchSummaries.cleanDraft(generator.generate(prompt))
            if (text.isBlank()) DraftResult.Failure("La IA devolvió un texto vacío. Inténtalo de nuevo.")
            else DraftResult.Success(text, generator.modelName)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            DraftResult.Failure(MatchSummaries.aiErrorMessage(e))
        }
    }
}

/**
 * US-23/24: matchSummaries/{matchId}. Escrituras sin esperar al servidor: sin conexión se aplican en la
 * caché, el listener las marca como pendientes ("Pendiente de sincronizar") y se envían al reconectar.
 */
class MatchSummaryRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    private fun doc(matchId: String) = db.collection(COLLECTION).document(matchId)

    fun listen(matchId: String, onChange: (MatchSummary?) -> Unit, onError: (String) -> Unit): EventSubscription {
        val registration = doc(matchId).addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            if (error != null) onError("No se pudo cargar el resumen del partido.")
            else onChange(snapshot?.takeIf { it.exists() }?.let(::fromDoc))
        }
        return EventSubscription { registration.remove() }
    }

    /** Primer borrador (crea el documento) o uno nuevo mientras siga en DRAFT: aiDraft y text = texto de la IA. */
    fun saveDraft(existing: MatchSummary?, matchId: String, teamId: String, aiDraft: String, model: String, onError: (String) -> Unit) {
        val uid = auth.currentUser?.uid ?: return onError(SESSION_ERROR)
        val fields = mapOf(
            "aiDraft" to aiDraft, "text" to aiDraft, "model" to model,
            "generatedAt" to FieldValue.serverTimestamp(), "updatedBy" to uid, "updatedAt" to FieldValue.serverTimestamp()
        )
        val task = if (existing == null) doc(matchId).set(fields + mapOf("matchId" to matchId, "teamId" to teamId, "status" to SummaryStatus.DRAFT))
        else doc(matchId).update(fields)
        task.addOnFailureListener { onError(writeError(it)) }
    }

    /** US-24 #2: guarda el texto editado (solo en borrador). */
    fun saveText(matchId: String, text: String, onError: (String) -> Unit) {
        val uid = auth.currentUser?.uid ?: return onError(SESSION_ERROR)
        doc(matchId).update(mapOf("text" to text, "updatedBy" to uid, "updatedAt" to FieldValue.serverTimestamp()))
            .addOnFailureListener { onError(writeError(it)) }
    }

    /** US-24 #3: aprueba con el texto final; después ya no se puede editar. */
    fun approve(matchId: String, text: String, onError: (String) -> Unit) {
        val uid = auth.currentUser?.uid ?: return onError(SESSION_ERROR)
        doc(matchId).update(mapOf(
            "text" to text, "status" to SummaryStatus.APPROVED,
            "approvedBy" to uid, "approvedAt" to FieldValue.serverTimestamp(),
            "updatedBy" to uid, "updatedAt" to FieldValue.serverTimestamp()
        )).addOnFailureListener { onError(writeError(it)) }
    }

    private fun fromDoc(d: DocumentSnapshot) = MatchSummary(
        matchId = d.getString("matchId") ?: d.id,
        teamId = d.getString("teamId").orEmpty(),
        aiDraft = d.getString("aiDraft").orEmpty(),
        text = d.getString("text").orEmpty(),
        status = d.getString("status") ?: SummaryStatus.DRAFT,
        model = d.getString("model").orEmpty(),
        generatedAtMillis = d.getTimestamp("generatedAt")?.toDate()?.time,
        updatedBy = d.getString("updatedBy"),
        updatedAtMillis = d.getTimestamp("updatedAt")?.toDate()?.time,
        approvedBy = d.getString("approvedBy"),
        approvedAtMillis = d.getTimestamp("approvedAt")?.toDate()?.time,
        pending = d.metadata.hasPendingWrites()
    )

    private fun writeError(error: Exception): String =
        if ((error as? FirebaseFirestoreException)?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED)
            "No se pudo guardar: solo la entrenadora dueña aprobada edita el resumen y uno aprobado ya no cambia."
        else "No se pudo guardar el resumen. Inténtalo de nuevo."

    companion object {
        const val COLLECTION = "matchSummaries"
        private const val SESSION_ERROR = "Inicia sesión de nuevo"

        /**
         * Solo para la cascada al eliminar el equipo (US-03), antes de borrar el partido. Borrar un
         * resumen que no existe también está permitido a la dueña del partido.
         */
        fun deleteForMatch(db: FirebaseFirestore, matchId: String, done: () -> Unit, failed: (Exception) -> Unit) {
            db.collection(COLLECTION).document(matchId).delete().addOnSuccessListener { done() }.addOnFailureListener(failed)
        }
    }
}
