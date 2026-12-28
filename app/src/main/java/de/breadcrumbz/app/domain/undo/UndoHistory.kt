package de.breadcrumbz.app.domain.undo

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext

/** Was der Knopf gerade anbieten kann; null = nichts. */
data class UndoState(val undoLabel: String? = null, val redoLabel: String? = null)

/** Eine Handlung des Nutzers mit allen Zeilen, die sie geändert hat. */
class UndoStep internal constructor(
    val label: String,
    internal val mergeKey: String?,
    internal var action: UndoAction,
    internal var lastChangeAt: Long,
) {
    private val rows = LinkedHashMap<RowRef, RowChange>()

    val changes: List<RowChange> get() = rows.values.toList()

    internal val isEmpty: Boolean get() = rows.isEmpty()

    /** Mehrere Änderungen derselben Zeile zählen als eine: erster Stand → letzter Stand. */
    internal fun add(change: RowChange) {
        val merged = rows[change.ref]?.copy(after = change.after) ?: change
        if (merged.isEmpty) rows.remove(change.ref) else rows[change.ref] = merged
    }

    internal fun forget(ref: RowRef) {
        rows.remove(ref)
    }
}

/** Kennzeichnet in einer Coroutine, zu welcher Handlung ihre Änderungen gehören. */
class UndoAction internal constructor(
    internal val label: String,
    internal val mergeKey: String?,
) : AbstractCoroutineContextElement(UndoAction) {
    companion object Key : CoroutineContext.Key<UndoAction>
}

/**
 * Die letzten Handlungen in einer Reise. Lebt nur, solange die App läuft.
 *
 * Ein Schritt steht ab seiner ersten Änderung im Verlauf und wächst mit, bis
 * die Handlung fertig ist (z. B. wenn der Ortsname erst später eintrifft).
 */
class UndoHistory(
    private val maxSteps: Int = 50,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val undoSteps = ArrayDeque<UndoStep>()
    private val redoSteps = ArrayDeque<UndoStep>()
    private val _state = MutableStateFlow(UndoState())
    val state: StateFlow<UndoState> = _state.asStateFlow()

    /**
     * Alles, was [block] an der Reise ändert, ist zusammen ein Schritt. Ruft
     * eine Handlung eine andere auf, bleibt es ein gemeinsamer Schritt, außer
     * bei [separate]. Kurz aufeinander folgende Schritte mit gleichem
     * [mergeKey] (Tippen in einem Text) werden zusammengefasst.
     */
    suspend fun <T> record(
        label: String,
        mergeKey: String? = null,
        separate: Boolean = false,
        block: suspend () -> T,
    ): T {
        if (!separate && coroutineContext[UndoAction] != null) return block()
        return withContext(UndoAction(label, mergeKey)) { block() }
    }

    @Synchronized
    internal fun note(action: UndoAction, changes: List<RowChange>) {
        val real = changes.filterNot { it.isEmpty }
        if (real.isEmpty()) return
        val time = now()
        val step = undoSteps.lastOrNull { it.action === action }
            ?: undoSteps.lastOrNull()?.takeIf {
                action.mergeKey != null && it.mergeKey == action.mergeKey &&
                    redoSteps.isEmpty() && time - it.lastChangeAt <= MERGE_WITHIN_MS
            }?.also { it.action = action }
            ?: UndoStep(action.label, action.mergeKey, action, time).also { undoSteps.addLast(it) }
        real.forEach(step::add)
        step.lastChangeAt = time
        redoSteps.clear()
        undoSteps.removeAll { it.isEmpty }
        while (undoSteps.size > maxSteps) undoSteps.removeFirst()
        publish()
    }

    /** Zeile, die von selbst wieder verschwunden ist (leerer neuer Eintrag). */
    @Synchronized
    fun forget(ref: RowRef) {
        listOf(undoSteps, redoSteps).forEach { steps ->
            steps.forEach { it.forget(ref) }
            steps.removeAll { it.isEmpty }
        }
        publish()
    }

    /** Nimmt den letzten Schritt zurück. null = es gab nichts zurückzunehmen. */
    suspend fun undo(rows: TripRows): UndoStep? = move(undoSteps, redoSteps) { step ->
        rows.apply(step.changes.map { it.reversed() })
    }

    /** Stellt den zuletzt zurückgenommenen Schritt wieder her. */
    suspend fun redo(rows: TripRows): UndoStep? = move(redoSteps, undoSteps) { step ->
        rows.apply(step.changes)
    }

    private suspend fun move(
        from: ArrayDeque<UndoStep>,
        to: ArrayDeque<UndoStep>,
        apply: suspend (UndoStep) -> Boolean,
    ): UndoStep? {
        while (true) {
            val step = synchronized(this) { from.removeLastOrNull().also { publish() } } ?: return null
            val changed = try {
                apply(step)
            } catch (error: Throwable) {
                // Nichts wurde geändert: Der Schritt bleibt verfügbar.
                synchronized(this) {
                    from.addLast(step)
                    publish()
                }
                throw error
            }
            // Ein Schritt ohne Wirkung wird übersprungen, sonst täte der Knopf nichts.
            if (!changed) continue
            synchronized(this) {
                to.addLast(step)
                publish()
            }
            return step
        }
    }

    private fun publish() {
        _state.value = UndoState(undoSteps.lastOrNull()?.label, redoSteps.lastOrNull()?.label)
    }

    private companion object {
        const val MERGE_WITHIN_MS = 60_000L
    }
}
