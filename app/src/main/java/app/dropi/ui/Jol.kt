package app.dropi.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dropi.L
import app.dropi.tr
import java.time.LocalDate
import java.time.Month
import kotlin.math.sin

/*
 * Jól, the Christmas theme (canvas "Dropi — Jól theme"): pine-black, frost and candle gold, plus
 * extras that can each be turned off in Settings: snowfall, the Yule Lad of the night, the streak
 * as Advent candles, and trees and candy canes by the bottom bar. Red appears only in the small
 * candy canes, kept away from the readings, because red-pink means low in Dropi.
 */

object Jol {
    /** The 13 Yule Lads in the order they come to town, from the night before 12 December. */
    data class Lad(val name: String, val english: String)

    val lads = listOf(
        Lad("Stekkjastaur", "Sheep-Cote Clod"),
        Lad("Giljagaur", "Gully Gawk"),
        Lad("Stúfur", "Stubby"),
        Lad("Þvörusleikir", "Spoon-Licker"),
        Lad("Pottaskefill", "Pot-Scraper"),
        Lad("Askasleikir", "Bowl-Licker"),
        Lad("Hurðaskellir", "Door-Slammer"),
        Lad("Skyrgámur", "Skyr-Gobbler"),
        Lad("Bjúgnakrækir", "Sausage-Swiper"),
        Lad("Gluggagægir", "Window-Peeper"),
        Lad("Gáttaþefur", "Doorway-Sniffer"),
        Lad("Ketkrókur", "Meat-Hook"),
        Lad("Kertasníkir", "Candle-Stealer"),
    )

    /** The lad who comes tonight (the night before his day), as (number 1–13, lad); null outside 11–23 December. */
    fun tonight(date: LocalDate): Pair<Int, Lad>? {
        if (date.month != Month.DECEMBER || date.dayOfMonth !in 11..23) return null
        val n = date.dayOfMonth - 10
        return n to lads[n - 1]
    }

    /** Days that get a star in Trends: Þorláksmessa, 24–26 and 31 December, 1 January. */
    fun holiday(date: LocalDate): Boolean =
        (date.month == Month.DECEMBER && date.dayOfMonth in setOf(23, 24, 25, 26, 31)) ||
            (date.month == Month.JANUARY && date.dayOfMonth == 1)

    /** When the Christmas foods show in My foods without the Jól theme: December to Þrettándinn. */
    fun season(date: LocalDate): Boolean =
        date.month == Month.DECEMBER || (date.month == Month.JANUARY && date.dayOfMonth <= 6)

    /**
     * Christmas foods, with carbs for one usual portion. These are estimates (Icelandic recipes
     * and pack labels vary), so the sheet says so; the person changes the amount when they log.
     */
    data class Food(val name: String, val english: String, val portion: String, val carbs: Double, val sugars: Double?)

    val foods = listOf(
        Food("hangikjöt", "Smoked lamb", "150 g", 1.0, 1.0),
        Food("uppstúfur", "White sauce", "100 g", 9.0, 5.0),
        Food("brúnaðar kartöflur", "Caramel potatoes", "150 g", 35.0, 12.0),
        Food("laufabrauð", "Leaf bread", "1 piece", 9.0, 0.5),
        Food("rauðkál", "Pickled red cabbage", "50 g", 6.0, 5.0),
        Food("rjúpa", "Ptarmigan", "150 g", 0.0, 0.0),
        Food("möndlugrautur", "Rice pudding", "200 g", 40.0, 14.0),
        Food("sörur", "Almond cookie", "1 cookie", 8.0, 6.0),
        Food("smákökur", "Christmas cookie", "1 cookie", 9.0, 5.0),
        Food("jólaöl", "Malt and appelsín", "330 ml", 36.0, 34.0),
        Food("konfekt", "Chocolates", "3 pieces", 18.0, 16.0),
    )

    /** Snow and other motion stay still in battery saver and when the phone turns animations off. */
    fun calm(context: Context): Boolean {
        val pm = context.getSystemService(PowerManager::class.java)
        val scale = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        return pm?.isPowerSaveMode == true || scale == 0f
    }

    val Gold = Color(0xFFE7B85C)
    val Frost = Color(0xFFEAF0F2)
    val Pine = Color(0xFF17302A)
    val Wreath = Color(0xFF2F5A47)
    val CaneRed = Color(0xFFD9485F)
}

/** The home screen icon: one launcher alias per icon in the manifest, exactly one enabled. */
object AppIcons {
    val ids = listOf("classic", "flake", "hat", "tree", "cane")
    private val aliases = mapOf(
        "classic" to "app.dropi.IconClassic",
        "flake" to "app.dropi.IconFlake",
        "hat" to "app.dropi.IconHat",
        "tree" to "app.dropi.IconTree",
        "cane" to "app.dropi.IconCane",
    )

    /** Switches the icon; the launcher can take a few seconds to show it. False if it couldn't. */
    fun set(context: Context, id: String): Boolean {
        val target = aliases[id] ?: return false
        val pm = context.packageManager
        return try {
            // Turn the new one on first, so there's never a moment with no icon at all.
            pm.setComponentEnabledSetting(ComponentName(context, target), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            for ((k, name) in aliases) if (k != id) {
                pm.setComponentEnabledSetting(ComponentName(context, name), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            }
            true
        } catch (e: Exception) {
            false
        }
    }
}

/** Slow snow over the page glow, behind everything you read. Still when [Jol.calm]. */
@Composable
fun Snowfall(modifier: Modifier) {
    val context = LocalContext.current
    if (remember { Jol.calm(context) }) return
    // x (share of width), start (share of height), size dp, speed (whole laps per cycle), sway.
    val flakes = remember {
        val r = java.util.Random(24)
        List(22) { floatArrayOf(r.nextFloat(), r.nextFloat(), 1.5f + r.nextFloat() * 2f, (1 + r.nextInt(3)).toFloat(), r.nextFloat() * 6.28f) }
    }
    val t by rememberInfiniteTransition(label = "snow").animateFloat(
        0f, 1f, infiniteRepeatable(tween(36_000, easing = LinearEasing), RepeatMode.Restart), label = "fall",
    )
    Canvas(modifier.clearAndSetSemantics {}) {
        for (f in flakes) {
            val y = ((f[1] + t * f[3]) % 1f) * size.height
            val x = f[0] * size.width + sin(t * 6.28f * f[3] + f[4]) * 10.dp.toPx()
            drawCircle(Jol.Frost.copy(alpha = 0.22f + f[2] / 12f), f[2].dp.toPx() / 2, Offset(x, y))
        }
    }
}

/** A dark row of pines along the bottom of the screen, just above the bar. */
@Composable
fun Treeline(modifier: Modifier) {
    Canvas(modifier.fillMaxWidth().height(64.dp).clearAndSetSemantics {}) {
        val base = size.height
        // x (share of width), height (dp)
        val trees = listOf(0.03f to 40f, 0.11f to 54f, 0.2f to 34f, 0.36f to 26f, 0.64f to 28f, 0.8f to 46f, 0.89f to 58f, 0.97f to 38f)
        for ((sx, hdp) in trees) {
            val x = sx * size.width
            val h = hdp.dp.toPx()
            val p = Path().apply {
                moveTo(x, base - h)
                lineTo(x + h * 0.38f, base - h * 0.45f); lineTo(x + h * 0.2f, base - h * 0.45f)
                lineTo(x + h * 0.45f, base); lineTo(x - h * 0.45f, base)
                lineTo(x - h * 0.2f, base - h * 0.45f); lineTo(x - h * 0.38f, base - h * 0.45f)
                close()
            }
            drawPath(p, Jol.Pine)
        }
        drawCircle(Jol.Gold.copy(alpha = 0.8f), 2.dp.toPx(), Offset(0.11f * size.width, base - 54.dp.toPx()))
        drawCircle(Jol.Gold.copy(alpha = 0.8f), 2.dp.toPx(), Offset(0.89f * size.width, base - 58.dp.toPx()))
    }
}

/**
 * Snow lying on the bar's shoulders either side of the cradle and, with [canes], a candy cane
 * standing in each drift. [edge] is how far down the canvas the bar's top edge is; [cradle] the
 * half-width of the cradle cut-out.
 */
@Composable
fun BarSnow(edge: Dp, cradle: Dp, canes: Boolean, modifier: Modifier) {
    Canvas(modifier.clearAndSetSemantics {}) {
        val y = edge.toPx()
        val cx = size.width / 2
        val c = cradle.toPx()
        val u = 1.dp.toPx()
        for (side in listOf(-1f, 1f)) {
            val inner = cx + side * (c - 2 * u)
            val outer = cx + side * (c + 62 * u)
            val p = Path().apply {
                moveTo(outer, y + u)
                quadraticTo(cx + side * (c + 50 * u), y - 6 * u, cx + side * (c + 38 * u), y - 2 * u)
                quadraticTo(cx + side * (c + 24 * u), y - 8 * u, cx + side * (c + 10 * u), y - 2 * u)
                quadraticTo(cx + side * (c + 2 * u), y, inner, y + 5 * u)
                lineTo(inner, y + 2 * u)
                lineTo(outer, y + 2 * u)
                close()
            }
            drawPath(p, Jol.Frost)
            if (canes) {
                val x = cx + side * (c + 30 * u)
                val hook = Path().apply {
                    moveTo(x, y)
                    lineTo(x, y - 18 * u)
                    // The hook curls outwards, away from the +.
                    arcTo(androidx.compose.ui.geometry.Rect(x - (if (side > 0) 0f else 8 * u), y - 22 * u, x + (if (side > 0) 8 * u else 0f), y - 14 * u), if (side > 0) 180f else 0f, if (side > 0) 180f else -180f, false)
                }
                drawPath(hook, Jol.Frost, style = Stroke(3.4f * u, cap = StrokeCap.Round))
                drawPath(hook, Jol.CaneRed, style = Stroke(3.4f * u, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.5f * u, 2.5f * u))))
            }
        }
    }
}

/** A wreath of leaves and gold berries round the + (drawn behind it). */
@Composable
fun Wreath(modifier: Modifier) {
    Canvas(modifier.clearAndSetSemantics {}) {
        val r = size.minDimension / 2 - 3.dp.toPx()
        val c = Offset(size.width / 2, size.height / 2)
        drawCircle(Jol.Wreath, r, c, style = Stroke(5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 2.dp.toPx())), cap = StrokeCap.Round))
        for (a in listOf(-60.0, -48.0, -132.0, -120.0)) {
            val rad = Math.toRadians(a)
            drawCircle(Jol.Gold, 2.4.dp.toPx(), Offset(c.x + r * kotlin.math.cos(rad).toFloat(), c.y + r * kotlin.math.sin(rad).toFloat()))
        }
    }
}

/** The streak as Advent candles, one lit for each day in a row (up to 15, then just the number). */
@Composable
fun AdventCandles(count: Int, modifier: Modifier = Modifier, max: Int = 15) {
    if (count > max || count < 1) return
    val w = 10.dp
    val gap = 4.dp
    Canvas(modifier.width(w * count + gap * (count - 1)).height(24.dp).clearAndSetSemantics {}) {
        val step = (w + gap).toPx()
        val cw = 5.dp.toPx()
        for (i in 0 until count) {
            val cx = i * step + w.toPx() / 2
            drawRect(Jol.Frost, Offset(cx - cw / 2, 8.dp.toPx()), androidx.compose.ui.geometry.Size(cw, size.height - 8.dp.toPx()))
            drawOval(Jol.Gold, Offset(cx - 2.6.dp.toPx(), 0f), androidx.compose.ui.geometry.Size(5.2.dp.toPx(), 7.dp.toPx()))
        }
    }
}

/** Today, 11–23 December: which Yule Lad comes tonight. */
@Composable
fun YuleLadNote(date: LocalDate) {
    val (n, lad) = Jol.tonight(date) ?: return
    Row(
        Modifier.fillMaxWidth().ruleTop().padding(top = 12.dp, bottom = 4.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(36.dp).clearAndSetSemantics {}) {
            val c = Offset(size.width / 2, size.height / 2)
            drawCircle(Jol.Gold, size.minDimension / 2 - 1.dp.toPx(), c, style = Stroke(1.dp.toPx()))
            val u = size.width / 34f
            val hat = Path().apply { moveTo(11 * u, 23 * u); quadraticTo(17 * u, 6 * u, 23 * u, 23 * u); close() }
            drawPath(hat, Jol.Frost)
            drawCircle(Jol.Gold, 2 * u, Offset(17 * u, 9 * u))
            drawLine(Jol.Frost, Offset(10 * u, 24 * u), Offset(24 * u, 24 * u), 1.6f * u, StrokeCap.Round)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(caps(tr("Yule Lad · {0} of 13", n.toString())), style = mono(12.sp, FontWeight.Medium, Jol.Gold, 0.08f))
            Text(tr("{0} comes tonight", lad.name), style = inter(15.sp, FontWeight.SemiBold))
            Text(
                (if (L.icelandic) "" else "${lad.english}. ") + tr("Leave a shoe in the window."),
                style = inter(13.sp, color = C.TextMuted),
            )
        }
    }
}

/** The small gold star Trends puts on holiday days. */
@Composable
fun HolidayStar(modifier: Modifier = Modifier) {
    Canvas(modifier.size(10.dp).semantics { contentDescription = tr("Holiday") }) {
        val cx = size.width / 2; val cy = size.height / 2
        val ro = size.minDimension / 2; val ri = ro * 0.45f
        val p = Path()
        for (i in 0 until 10) {
            val a = Math.toRadians(-90.0 + i * 36.0)
            val r = if (i % 2 == 0) ro else ri
            val x = cx + r * kotlin.math.cos(a).toFloat(); val y = cy + r * kotlin.math.sin(a).toFloat()
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        drawPath(p, Jol.Gold)
    }
}
