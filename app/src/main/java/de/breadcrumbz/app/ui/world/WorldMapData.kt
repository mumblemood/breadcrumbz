package de.breadcrumbz.app.ui.world

import android.content.Context
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import de.breadcrumbz.app.domain.util.Country
import de.breadcrumbz.app.domain.util.CountryArea
import de.breadcrumbz.app.domain.util.CountryFinder
import de.breadcrumbz.app.domain.util.LinePoint
import de.breadcrumbz.app.domain.util.VisitedCountry
import de.breadcrumbz.app.domain.util.WorldProjection
import de.breadcrumbz.app.domain.util.curvesThrough
import de.breadcrumbz.app.domain.util.readCountries
import de.breadcrumbz.app.domain.util.thinLine
import de.breadcrumbz.app.domain.util.unwrapped
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.pow

/** Alle Formen liegen fertig berechnet auf einer Welt dieser Breite. */
internal const val WORLD = 1_000f

/** Eine Landfläche, fertig zum Zeichnen. */
internal class AreaShape(val code: String, val bounds: Rect, val path: Path)

/** Länderumrisse: grob für die ganze Welt, fein beim Heranzoomen. */
internal class WorldShapes(
    val finder: CountryFinder,
    val coarse: List<AreaShape>,
    val fine: List<AreaShape>,
) {
    /** Größte Fläche je Land – bei Frankreich also ohne Überseegebiete. */
    val mainAreas: Map<String, AreaShape> = fine.groupBy { it.code }
        .mapValues { (_, areas) -> areas.maxBy { it.bounds.width * it.bounds.height } }

    companion object {
        /** Dauert einen Moment – nicht im Haupt-Thread aufrufen. */
        fun load(context: Context): WorldShapes {
            fun read(name: String) =
                readCountries(context.assets.open("world/$name").use { it.readBytes() })
            val fine = read("countries_fine.bin")
            return WorldShapes(
                finder = CountryFinder(fine),
                coarse = shapes(read("countries_coarse.bin")),
                fine = shapes(fine),
            )
        }

        private fun shapes(countries: List<Country>): List<AreaShape> =
            countries.flatMap { country -> country.areas.map { shape(country.code, it) } }

        private fun shape(code: String, area: CountryArea): AreaShape {
            val path = Path().apply { fillType = PathFillType.EvenOdd }
            area.rings.forEach { ring ->
                for (index in ring.longitudes.indices) {
                    val x = (WorldProjection.x(ring.longitudes[index] / 1_000.0) * WORLD).toFloat()
                    val y = (WorldProjection.y(ring.latitudes[index] / 1_000.0) * WORLD).toFloat()
                    if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
            }
            return AreaShape(code, path.getBounds(), path)
        }
    }
}

/** Die Linie einer Reise; die Rundung richtet sich nach der Zoomstufe. */
internal class RouteShape(points: List<Pair<Double, Double>>) {
    private val line = unwrapped(points.map { WorldProjection.x(it.second) })
        .zip(points) { x, (latitude, _) ->
            LinePoint((x * WORLD).toFloat(), (WorldProjection.y(latitude) * WORLD).toFloat())
        }
    val bounds = Rect(
        left = line.minOf { it.x },
        top = line.minOf { it.y },
        right = line.maxOf { it.x },
        bottom = line.maxOf { it.y },
    )
    private var step = Int.MIN_VALUE
    private var path = Path()

    /** [zoom]: Pixel je Einheit der Welt, [gap]: Mindestabstand der Punkte in Pixeln. */
    fun path(zoom: Float, gap: Float): Path {
        val wanted = floor(log2(zoom) * 2).toInt()
        if (wanted != step) {
            step = wanted
            path = Path().apply {
                val thin = thinLine(line, minGap = gap / 2f.pow(wanted / 2f))
                moveTo(thin.first().x, thin.first().y)
                curvesThrough(thin).forEach { (control1, control2, end) ->
                    cubicTo(control1.x, control1.y, control2.x, control2.y, end.x, end.y)
                }
            }
        }
        return path
    }
}

/** Alles, was die Weltkarte über die eigenen Reisen zeigt. */
internal class Travels(
    val routes: List<RouteShape>,
    val countries: List<VisitedCountry>,
    val trips: Int,
    val kilometers: Double,
) {
    val byCode = countries.associateBy { it.country.code }
}
