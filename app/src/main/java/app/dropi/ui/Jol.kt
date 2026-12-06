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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.graphics.drawscope.scale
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
    /**
     * The 13 Yule Lads in the order they come to town, one each night from 11 December, and go
     * home again, one a day from 25 December to Þrettándinn. [icon] is a 24-unit line drawing of
     * the thing he's after. [trait] is read through tr(), so it follows the app's language.
     */
    data class Lad(val name: String, val english: String, private val traitEn: String, val icon: String) {
        val trait: String get() = tr(traitEn)
    }

    val lads = listOf(
        Lad("Stekkjastaur", "Sheep-Cote Clod", "Stiff peg legs. Chases the sheep in their pens.", "M4 20V9M10 20V9M16 20V9M20 20V9M2 12h20M2 17h20"),
        Lad("Giljagaur", "Gully Gawk", "Hides in gullies, then skims the foam off the milk.", "M6 9h12l-1.5 11h-9zM6 9c1-2 3-2 4 0 1-2 3-2 4 0 1-2 3-2 4 0"),
        Lad("Stúfur", "Stubby", "The short one. Steals pans to eat the burnt bits.", "M3.5 12a5.5 5.5 0 0 0 11 0zM14.5 12h6.5"),
        Lad("Þvörusleikir", "Spoon-Licker", "Licks the wooden spoons clean.", "M12 3c2.5 0 3.5 2.5 3.5 4.5S14 11 12 11s-3.5-1.5-3.5-3.5S9.5 3 12 3zM12 11v10"),
        Lad("Pottaskefill", "Pot-Scraper", "Scrapes the leftovers from the pots.", "M4 10h16v5a5 5 0 0 1-5 5H9a5 5 0 0 1-5-5zM2 10h20M9 6.5c0-2 6-2 6 0"),
        Lad("Askasleikir", "Bowl-Licker", "Hides under the bed and licks the bowls.", "M3 11h18a9 9 0 0 1-18 0zM7 11a5 4 0 0 1 10 0M10 5h4"),
        Lad("Hurðaskellir", "Door-Slammer", "Slams the doors all night long.", "M6 21V3h12v18M3 21h18M14.5 12h0.5"),
        Lad("Skyrgámur", "Skyr-Gobbler", "Eats every tub of skyr he finds.", "M5 9h14l-1.5 11h-11zM4 9h16M15.5 3l-3 8"),
        Lad("Bjúgnakrækir", "Sausage-Swiper", "Climbs the rafters to steal the sausages.", "M4 15c4 5 13 4 16-7M5.5 11c3 3 8.5 2 10.5-5M4 15l1.5-4M20 8l-4-2"),
        Lad("Gluggagægir", "Window-Peeper", "Peeps in the windows for things to take.", "M4 4h16v16H4zM12 4v16M4 12h16"),
        Lad("Gáttaþefur", "Doorway-Sniffer", "A big nose for laufabrauð.", "M12 3a9 9 0 1 0 0.01 0M8 9l4 3 4-3M8 15l4-3 4 3"),
        Lad("Ketkrókur", "Meat-Hook", "Hooks the hangikjöt down the chimney.", "M12 3v10a4 4 0 1 1-4-4"),
        Lad("Kertasníkir", "Candle-Stealer", "Follows the children to steal their candles.", "M10 10h4v11h-4zM12 3c1.6 2 1.6 4 0 5-1.6-1-1.6-3 0-5z"),
    )

    /** Where the season is on [date], for the note on Today. */
    sealed interface Season
    /** 1–10 December: the first comes in [nights] nights. */
    data class Before(val nights: Int) : Season
    /** 11–23 December: lad number [n] comes tonight. */
    data class Tonight(val n: Int) : Season
    /** 24 December: all 13 are in town. */
    data object Eve : Season
    /** 25 December – 6 January: lad number [n] goes home today. */
    data class Leaving(val n: Int) : Season

    fun season(date: LocalDate): Season? = when {
        date.month == Month.DECEMBER && date.dayOfMonth <= 10 -> Before(11 - date.dayOfMonth)
        date.month == Month.DECEMBER && date.dayOfMonth <= 23 -> Tonight(date.dayOfMonth - 10)
        date.month == Month.DECEMBER && date.dayOfMonth == 24 -> Eve
        date.month == Month.DECEMBER -> Leaving(date.dayOfMonth - 24)
        date.month == Month.JANUARY && date.dayOfMonth <= 6 -> Leaving(date.dayOfMonth + 7)
        else -> null
    }

    /** How many are in town on [date] (counting only those already arrived). */
    fun inTown(date: LocalDate): Int = when (val s = season(date)) {
        is Before, null -> 0
        is Tonight -> s.n - 1
        Eve -> 13
        is Leaving -> 13 - s.n
    }

    /** The lad who comes tonight (the night before his day), as (number 1–13, lad); null outside 11–23 December. */
    fun tonight(date: LocalDate): Pair<Int, Lad>? = (season(date) as? Tonight)?.let { it.n to lads[it.n - 1] }

    /** Days that get a star in Trends: Þorláksmessa, 24–26 and 31 December, 1 January. */
    fun holiday(date: LocalDate): Boolean =
        (date.month == Month.DECEMBER && date.dayOfMonth in setOf(23, 24, 25, 26, 31)) ||
            (date.month == Month.JANUARY && date.dayOfMonth == 1)

    /** When the Christmas foods show in My foods without the Jól theme: December to Þrettándinn. */
    fun foodSeason(date: LocalDate): Boolean =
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

/**
 * The streak as Advent candles, in bundles like the tally: a tall candle for every five days and
 * a short one for each day over (31 days: six tall, one short). Past 50 days it's just the number.
 */
@Composable
fun AdventCandles(count: Int, modifier: Modifier = Modifier, max: Int = 50) {
    if (count > max || count < 1) return
    val tall = count / 5
    val short = count % 5
    val w = 8.dp
    val gap = 4.dp
    val n = tall + short
    Canvas(modifier.width(w * n + gap * (n - 1) + (if (tall > 0 && short > 0) 4.dp else 0.dp)).height(26.dp).clearAndSetSemantics {}) {
        val step = (w + gap).toPx()
        val cw = 5.dp.toPx()
        val flameH = 7.dp.toPx()
        var x0 = 0f
        for (i in 0 until n) {
            val isTall = i < tall
            if (i == tall && tall > 0) x0 += 4.dp.toPx()
            val cx = x0 + w.toPx() / 2
            val top = if (isTall) flameH + 1.dp.toPx() else size.height - 12.dp.toPx()
            drawRect(Jol.Frost, Offset(cx - cw / 2, top), androidx.compose.ui.geometry.Size(cw, size.height - top))
            drawOval(Jol.Gold, Offset(cx - 2.6.dp.toPx(), top - flameH - 1.dp.toPx()), androidx.compose.ui.geometry.Size(5.2.dp.toPx(), flameH))
            x0 += step
        }
    }
}

/** A Yule Lad's line drawing (24-unit path) in a square tile; the tile is lit for tonight's. */
@Composable
fun LadIcon(lad: Jol.Lad, lit: Boolean, ink: Color, size: Dp = 44.dp) {
    val path = remember(lad.icon) { androidx.compose.ui.graphics.vector.PathParser().parsePathString(lad.icon).toPath() }
    androidx.compose.foundation.layout.Box(
        Modifier.size(size)
            .ladTile(lit)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size * 0.55f)) {
            val k = this.size.width / 24f
            scale(k, k, pivot = Offset.Zero) {
                drawPath(path, ink, style = Stroke(1.8f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            }
        }
    }
}

private fun Modifier.ladTile(lit: Boolean): Modifier {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp)
    return this
        .clip(shape)
        .then(if (lit) Modifier.background(C.Accent) else Modifier)
        .border(1.dp, if (lit) Jol.Gold else C.Border, shape)
}

/** 13 short bars: gold for those in town, half gold for tonight's, dark for those to come. */
@Composable
private fun LadBars(inTown: Int, tonight: Int) {
    Row(Modifier.padding(top = 6.dp).clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (i in 1..13) {
            val c = when {
                i <= inTown -> Jol.Gold
                i == tonight -> Jol.Gold.copy(alpha = 0.45f)
                else -> C.Border
            }
            Canvas(Modifier.width(14.dp).height(4.dp)) { drawRoundRect(c, cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx())) }
        }
    }
}

/** Today, 1 December to 6 January: the Yule Lads, with a link to all 13. */
@Composable
fun YuleLadNote(state: AppState, date: LocalDate) {
    val s = Jol.season(date) ?: return
    val lad: Jol.Lad
    val label: String
    val title: String
    val body: String
    var lit = false
    when (s) {
        is Jol.Before -> {
            lad = Jol.lads[0]
            label = tr("Yule Lads")
            title = if (s.nights == 1) tr("The first Yule Lad comes tomorrow night") else tr("The first Yule Lad comes in {0} nights", s.nights.toString())
            body = tr("Thirteen come, one each night from 11 December. Stekkjastaur is first.")
        }
        is Jol.Tonight -> {
            lad = Jol.lads[s.n - 1]; lit = true
            label = tr("Yule Lad · {0} of 13", s.n.toString())
            title = tr("{0} comes tonight", lad.name)
            body = (if (L.icelandic) "" else "${lad.english}. ") + lad.trait + " " + tr("Leave a shoe in the window.")
        }
        Jol.Eve -> {
            lad = Jol.lads[12]; lit = true
            label = tr("All 13 in town")
            title = tr("{0} came last night", lad.name)
            body = tr("Keep an eye on your candles. Gleðileg jól!")
        }
        is Jol.Leaving -> {
            lad = Jol.lads[s.n - 1]
            label = tr("Going home · {0} still in town", (13 - s.n).toString())
            title = tr("{0} heads home today", lad.name)
            body = if (s.n == 13) tr("The last one leaves on Þrettándinn. See you next year.") else tr("One leaves each day. The last goes on Þrettándinn, 6 January.")
        }
    }
    Row(
        Modifier.fillMaxWidth().ruleTop().padding(top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        LadIcon(lad, lit, if (lit) Jol.Gold else C.TextSecondary, 48.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(caps(label), style = mono(12.sp, FontWeight.Medium, if (lit) Jol.Gold else C.TextMuted, 0.08f))
                Text(title, style = inter(16.sp, FontWeight.SemiBold))
                Text(body, style = inter(13.sp, color = C.TextSecondary).copy(lineHeight = 18.sp))
            }
            val tonightN = (s as? Jol.Tonight)?.n ?: 0
            LadBars(Jol.inTown(date), tonightN)
            MonoLink(tr("See all 13"), Modifier.padding(top = 4.dp)) { state.yuleOpen = true }
        }
    }
}

/** More › The Yule Lads: all 13, when each comes, what he does, who's in town and who's tonight. */
@Composable
fun YuleLadsSheet(state: AppState) {
    if (!state.yuleOpen) return
    SlideSheet(onDismiss = { state.yuleOpen = false }) { close ->
        val today = remember { LocalDate.now(state.zone) }
        val inTown = Jol.inTown(today)
        val season = Jol.season(today)
        val tonight = (season as? Jol.Tonight)?.n ?: 0
        val leaving = season is Jol.Leaving
        StickySheetBody(tr("The Yule Lads"), close) {
            Text(
                tr("Thirteen come down from the mountains, one each night from 11 December, and go home one a day from 25 December. Leave a shoe in the window."),
                style = inter(14.sp, color = C.TextSecondary).copy(lineHeight = 20.sp),
            )
            Column(Modifier.fillMaxWidth()) {
                RuleHeader(tr("In town"), "$inTown / 13")
                Jol.lads.forEachIndexed { i, lad ->
                    val n = i + 1
                    val here = if (leaving) n > (season as Jol.Leaving).n else n <= inTown
                    val isTonight = n == tonight
                    val gone = leaving && !here
                    val dim = !(here || isTonight)
                    Row(
                        Modifier.fillMaxWidth().ruleTop(i > 0).padding(vertical = 10.dp)
                            .semantics(mergeDescendants = true) {},
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(n.toString(), style = mono(12.sp, color = C.TextMuted), modifier = Modifier.width(22.dp).padding(top = 12.dp))
                        LadIcon(lad, isTonight, if (here || isTonight) Jol.Gold else C.TextMuted, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(lad.name, style = inter(15.sp, FontWeight.SemiBold, if (dim) C.TextSecondary else C.Text))
                            if (!L.icelandic) Text(lad.english, style = inter(12.sp, color = C.TextMuted))
                            Text(lad.trait, style = inter(13.sp, color = if (dim) C.TextMuted else C.TextSecondary).copy(lineHeight = 18.sp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            val day = if (gone) tr("Left {0}", leaveDate(n)) else tr("{0} Dec", (n + 11).toString())
                            Text(day, style = mono(12.sp, color = C.TextMuted))
                            when {
                                isTonight -> Stamp(tr("Tonight"), Jol.Gold)
                                here -> Text(tr("In town"), style = mono(12.sp, color = Jol.Gold))
                            }
                        }
                    }
                }
            }
            SheetHint(tr("After Christmas they go home in the same order, one a day from 25 December. Kertasníkir is the last to leave, on Þrettándinn, 6 January."))
        }
    }
}

/** "25 Dec" … "6 Jan": the day lad [n] goes home. */
private fun leaveDate(n: Int): String = if (n <= 7) tr("{0} Dec", (n + 24).toString()) else tr("{0} Jan", (n - 7).toString())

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
