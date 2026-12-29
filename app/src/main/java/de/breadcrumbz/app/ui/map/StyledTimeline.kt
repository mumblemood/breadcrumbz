package de.breadcrumbz.app.ui.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.TimelineItem
import de.breadcrumbz.app.domain.model.TimelineStyle
import de.breadcrumbz.app.domain.model.TransportMode
import de.breadcrumbz.app.domain.util.timelineStations
import de.breadcrumbz.app.domain.util.tripKilometers

/** Filmstreifen oder Lupe; die klassische zl ist [AdventureTimeline]. */
@Composable
internal fun StyledTimeline(
    style: TimelineStyle,
    items: List<TimelineItem>,
    allItems: List<TimelineItem>,
    stops: List<Stop>,
    photosByEntry: Map<String, List<String>>,
    entryBodies: Map<String, String>,
    photoBitmap: (String) -> ImageBitmap?,
    photoPath: (String) -> String?,
    segmentModes: Map<String, TransportMode>,
    segmentStyles: Map<String, TrackStyle>,
    defaultStyle: TrackStyle,
    transitLegs: Set<String>,
    pinHosts: Map<String, String>,
    openPinEntries: List<String>,
    actions: TimelineActions,
    link: TimelineLink,
    onCreatePin: (TimelineItem?, TimelineItem?, Float, Long?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val stations = remember(items, allItems, photosByEntry) {
        timelineStations(items, allItems, photosByEntry)
    }
    val content = remember(
        stations, stops, entryBodies, photoBitmap, photoPath, segmentModes, segmentStyles,
        defaultStyle, transitLegs, pinHosts, openPinEntries,
    ) {
        TimelineContent(
            stations = stations,
            stops = stops,
            stopTitles = stops.associate { it.id to it.title },
            entryBodies = entryBodies,
            photoBitmap = photoBitmap,
            photoPath = photoPath,
            segmentModes = segmentModes,
            segmentStyles = segmentStyles,
            defaultStyle = defaultStyle,
            transitLegs = transitLegs,
            pinHosts = pinHosts,
            openPinEntries = openPinEntries,
            totalKm = tripKilometers(stops, transitLegs),
            transitKm = allItems.sumOf { it.kilometers },
        )
    }
    when (style) {
        TimelineStyle.LUPE -> LensTimeline(content, actions, link, modifier)
        else -> FilmTimeline(content, actions, link, onCreatePin, modifier)
    }
}
