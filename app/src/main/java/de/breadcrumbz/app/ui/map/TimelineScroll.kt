package de.breadcrumbz.app.ui.map

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import de.breadcrumbz.app.domain.util.fractionAt
import de.breadcrumbz.app.domain.util.nearestIndex
import de.breadcrumbz.app.domain.util.valueAt
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** So lange nach dem letzten Wischen führt noch die zl. */
private const val USER_LEAD_MS = 600L

/** Verbindung einer Zeitleiste mit Karte und Schieberegler (wie bei [AdventureTimeline]). */
internal class TimelineLink(
    val externalKey: String?,
    /** Neuer Wert erzwingt das Scrollen, auch wenn der Schlüssel gleich bleibt. */
    val externalSeq: Long,
    val externalOrigin: String?,
    val externalScroll: () -> ScrollSync?,
    val onScrollFraction: (Float, Boolean) -> Unit,
    val onCenterBetween: (String, String, Float) -> Unit,
    val onSettleKey: (String) -> Unit,
    val onCenterKeyChange: (String?) -> Unit,
)

/** Raststelle: Bei [x] steht dieses Stück genau in der Mitte des Bildschirms. */
internal class TimelineAnchor(
    /** Element der zl; mehrere Bilder eines Eintrags haben denselben Schlüssel. */
    val key: String,
    val x: Float,
    /** Platz in der Reihe aller Elemente, damit Karte und Regler gleichmäßig mitlaufen. */
    val position: Float,
    /** Fotos, die hier zu sehen sind. */
    val photoIds: List<String> = emptyList(),
    /** Pin, der zu diesem Element gehört. */
    val pinKey: String? = null,
)

/**
 * Scrollstand von Filmstreifen und Lupe. Nur eine Zahl statt einer riesigen
 * Fläche: Compose kann sehr breite Flächen (hunderte Bilder) nicht darstellen.
 * [value] nur beim Anordnen und Zeichnen lesen, nie im Aufbau, sonst ruckelt es.
 */
internal class TimelineScroll {
    var value by mutableFloatStateOf(0f)
        private set
    var max = 0f
        private set

    val state = ScrollableState { delta ->
        val old = value
        value = (old - delta).coerceIn(0f, max)
        old - value
    }

    fun limit(newMax: Float) {
        max = newMax.coerceAtLeast(0f)
        if (value > max) value = max
    }

    /** Neue Anordnung: springt ohne Scrollen, auf dem Bildschirm steht die Mitte still. */
    fun place(newValue: Float) {
        value = newValue.coerceIn(0f, max)
    }

    suspend fun jumpTo(target: Float) = state.scroll { scrollBy(value - target) }

    suspend fun glideTo(target: Float, spec: AnimationSpec<Float> = spring()) = state.scroll {
        animate(value, target, animationSpec = spec) { now, _ -> scrollBy(value - now) }
    }

    // Reine Merker, lösen kein Neuzeichnen aus.
    internal var touching = false
    private var quietUntil = 0L
    internal var lastUserAt = 0L
    /** Dieses Scrollen hat ein Finger begonnen (auch das Ausrollen danach). */
    internal var byFinger = false
    /** Seit dem letzten Einrasten gewischt? */
    internal var moved = false

    val userLeads: Boolean
        get() = touching || System.currentTimeMillis() - lastUserAt < USER_LEAD_MS
    val quiet: Boolean get() = System.currentTimeMillis() < quietUntil

    /** Kein Finger, sondern die App bewegt gleich die zl. */
    fun startOwnMove(millis: Long) {
        quietUntil = System.currentTimeMillis() + millis
        byFinger = false
    }
}

/** Wischen auf der ganzen Fläche; merkt sich nebenbei, ob ein Finger aufliegt. */
internal fun Modifier.timelineScroll(scroll: TimelineScroll): Modifier = this
    .pointerInput(scroll) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                scroll.touching = event.changes.any { it.pressed }
            }
        }
    }
    .scrollable(scroll.state, Orientation.Horizontal)

/**
 * Hält Zeitleiste, Karte und Schieberegler zusammen und lässt das nächste
 * Element in der Mitte einrasten. [anchors] ist nach x sortiert.
 */
@Composable
internal fun rememberTimelineScroll(anchors: List<TimelineAnchor>, link: TimelineLink): TimelineScroll {
    val scroll = remember { TimelineScroll() }
    val haptic = LocalHapticFeedback.current
    val live = rememberUpdatedState(link)
    val xs = remember(anchors) { anchors.map { it.x } }
    val positions = remember(anchors) { anchors.map { it.position } }

    // Ändert sich die Anordnung (Bilder geladen, Pins ausgeklappt), bleibt das
    // Element in der Mitte genau dort stehen.
    val laidOut = remember { arrayOf(anchors) }
    SideEffect {
        val old = laidOut[0]
        if (old === anchors) return@SideEffect
        laidOut[0] = anchors
        val oldValue = scroll.value
        val before = old.getOrNull(nearestIndex(old.map { it.x }, oldValue))
        scroll.limit(xs.lastOrNull() ?: 0f)
        if (before == null || oldValue == 0f) return@SideEffect
        val after = anchors.firstOrNull { it.key == before.key && it.photoIds == before.photoIds }
            ?: anchors.firstOrNull { it.key == before.key }
            ?: return@SideEffect
        if (abs(after.x - before.x) >= 1f) scroll.place(oldValue + after.x - before.x)
    }
    remember(scroll) { scroll.limit(xs.lastOrNull() ?: 0f) }

    val center by remember(anchors) {
        derivedStateOf { nearestIndex(xs, scroll.value) }
    }
    val centerAnchor = anchors.getOrNull(center)
    LaunchedEffect(centerAnchor?.key) { live.value.onCenterKeyChange(centerAnchor?.key) }
    // Ein leichtes Ticken bei jedem neuen Stück in der Mitte.
    LaunchedEffect(centerAnchor?.key, centerAnchor?.photoIds) {
        if (centerAnchor != null && scroll.state.isScrollInProgress && !scroll.quiet) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    val current = rememberUpdatedState(anchors)
    LaunchedEffect(scroll) {
        fun nearest() = current.value.let { all -> all.getOrNull(nearestIndex(all.map { it.x }, scroll.value)) }
        snapshotFlow { scroll.state.isScrollInProgress }.collect { scrolling ->
            if (scrolling || !scroll.moved) return@collect
            // Zwischen Loslassen und Ausrollen steht die zl einen Augenblick still.
            delay(60L)
            if (scroll.state.isScrollInProgress || scroll.touching) return@collect
            scroll.moved = false
            val target = nearest() ?: return@collect
            live.value.onSettleKey(target.key)
            if (abs(scroll.value - target.x) < 3f) return@collect
            // Eigene Aufgabe: Greift ein Finger dazwischen, bricht nur sie ab.
            launch {
                scroll.startOwnMove(520L)
                scroll.glideTo(
                    target.x,
                    spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
                )
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                // Wurden währenddessen Bilder geladen, liegt die Raststelle woanders.
                nearest()?.let { if (abs(scroll.value - it.x) >= 3f) scroll.jumpTo(it.x) }
            }
        }
    }

    LaunchedEffect(anchors) {
        snapshotFlow { scroll.value }.collect { value ->
            val inProgress = scroll.state.isScrollInProgress
            if (scroll.touching && inProgress) scroll.byFinger = true
            val fromUser = scroll.byFinger && inProgress
            if (fromUser) {
                scroll.lastUserAt = System.currentTimeMillis()
                scroll.moved = true
            }
            live.value.onScrollFraction(fractionAt(xs, positions, value), fromUser)
            if (!fromUser || anchors.isEmpty()) return@collect
            // Zwischen welchen Stücken liegt die Mitte? Danach fährt die Karte.
            val next = xs.indexOfFirst { it >= value }.let { if (it < 0) xs.lastIndex else it }
            val a = anchors[(next - 1).coerceAtLeast(0)]
            val b = anchors[next]
            // Bilder desselben Eintrags: Die Karte bleibt an seinem Ort.
            if (a.key == b.key) return@collect
            live.value.onCenterBetween(
                a.key, b.key, ((value - a.x) / (b.x - a.x).coerceAtLeast(1f)).coerceIn(0f, 1f),
            )
        }
    }

    LaunchedEffect(scroll) {
        snapshotFlow { live.value.externalScroll() }.collectLatest { sync ->
            if (sync == null || sync.origin == "timeline" || sync.origin == "focus") {
                return@collectLatest
            }
            // Die Karte bewegt sich, weil die zl sie zieht: nicht zurückschieben.
            if (sync.origin == "map" && scroll.userLeads) return@collectLatest
            val all = current.value
            val target = valueAt(all.map { it.x }, all.map { it.position }, sync.fraction)
            if (sync.origin == "bar") {
                scroll.startOwnMove(120L)
                scroll.jumpTo(target)
            } else if (sync.origin == "style") {
                // Ansicht gewechselt: gleich beim passenden Erlebnis stehen, nicht dazwischen.
                scroll.startOwnMove(120L)
                all.getOrNull(nearestIndex(all.map { it.x }, target))?.let { scroll.jumpTo(it.x) }
            } else if (abs(scroll.value - target) > 4f) {
                scroll.startOwnMove(320L)
                scroll.glideTo(target)
            }
        }
    }

    LaunchedEffect(link.externalKey, link.externalSeq, link.externalOrigin, anchors.isNotEmpty()) {
        val key = link.externalKey ?: return@LaunchedEffect
        val origin = link.externalOrigin
        if (origin == "timeline") return@LaunchedEffect
        if (origin != "focus" && origin != "jump" && scroll.userLeads) return@LaunchedEffect
        val photoId = key.takeIf { it.startsWith("entryphoto-") }?.removePrefix("entryphoto-")
        val target = anchors.firstOrNull {
            if (photoId != null) photoId in it.photoIds else it.key == key || it.pinKey == key
        } ?: return@LaunchedEffect
        if (origin == "jump") {
            scroll.startOwnMove(150L)
            scroll.jumpTo(target.x)
        } else if (abs(scroll.value - target.x) > 4f) {
            scroll.startOwnMove(420L)
            scroll.glideTo(target.x)
        }
    }
    return scroll
}
