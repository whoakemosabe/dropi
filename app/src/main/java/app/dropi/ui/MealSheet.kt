package app.dropi.ui

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.window.DialogProperties
import app.dropi.R
import app.dropi.tr
import app.dropi.trn
import app.dropi.data.Foods
import app.dropi.data.Glucose
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.drawText
import app.dropi.data.Meal
import app.dropi.data.MealHistory
import app.dropi.data.MealItem
import app.dropi.data.Rise
import app.dropi.work.Ai
import app.dropi.work.MealWork

/**
 * What you ate: the meal broken into foods, each with its portion, carbs and sugars and how it
 * went last time; where meals like it usually take the person; and ways to fix it by tapping,
 * typing or saying the change. Everything comes from the phone and the person's own log.
 */
@Composable
fun MealSheet(state: AppState) {
    val d = MealWork.draft
    if (!MealWork.open || d == null) return
    // The packet screen's buttons, set by it, shown in the pinned bar.
    val packetBar = remember { PacketBar() }
    SlideSheet(onDismiss = { MealWork.open = false }) { close ->
        val footer: (@Composable () -> Unit)? = when (d.status) {
            is MealWork.Status.Ready -> ({ MealSaveBar(state, d) { close() } })
            is MealWork.Status.NeedsGrams, is MealWork.Status.Words -> ({ PacketSaveBar(packetBar) })
            is MealWork.Status.Failed -> ({
                FooterButtons {
                    PrimaryButton(tr("Say what you ate"), Modifier.fillMaxWidth(), icon = R.drawable.lc_mic) { MealWork.words() }
                    GhostButton(tr("Add the foods myself"), Modifier.fillMaxWidth()) { MealWork.manual() }
                }
            })
            else -> null
        }
        StickySheetBody(tr("Meal"), close, footer = footer) { MealBody(state, d, packetBar) { close() } }
    }
}

/** What a screen's pinned buttons say and do (the packet and words screens set them as they change). */
private class PacketBar {
    var text by mutableStateOf("")
    var ready by mutableStateOf(false)
    var icon by mutableStateOf<Int?>(R.drawable.lc_check)
    var save: () -> Unit = {}
    /** Quieter buttons under it: on to the meal screen ("Add other foods"), or none. */
    var more by mutableStateOf<(() -> Unit)?>(null)
    /** "Scan another": this packet goes into the meal and the camera opens for the next one. */
    var another by mutableStateOf<(() -> Unit)?>(null)
}

@Composable
private fun PacketSaveBar(bar: PacketBar) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PrimaryButton(bar.text, Modifier.fillMaxWidth(), icon = bar.icon, enabled = bar.ready) { bar.save() }
        val more = bar.more
        val another = bar.another
        if (more != null || another != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            another?.let { a -> GhostButton(tr("Scan another"), Modifier.weight(1f), color = C.AccentText) { if (bar.ready) a() } }
            more?.let { m -> GhostButton(tr("Add other foods"), Modifier.weight(1f), color = C.AccentText) { if (bar.ready) m() } }
        }
    }
}

/**
 * The foods already in the meal while another packet is scanned into it, as one line
 * ("In this meal: Skyr, Oat biscuits · 38 g carbs"), with a way back to the meal without this one.
 */
@Composable
private fun SoFar(base: Meal?, skip: Boolean) {
    if (base == null || base.items.isEmpty()) return
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Corner.M)).background(C.Card).border(1.dp, C.Border, RoundedCornerShape(Corner.M))
            .padding(start = 14.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ic(R.drawable.lc_utensils, C.AccentText, 16.dp)
        Spacer(Modifier.width(10.dp))
        Text(
            tr("In this meal: {0} · {1} g carbs", base.items.joinToString(", ") { Foods.display(it.name) }, app.dropi.data.Grams.text(base.carbs)),
            style = inter(13.sp, color = C.TextSecondary).copy(lineHeight = 18.sp),
            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
        )
        if (skip) Text(
            tr("Skip this one"),
            style = inter(13.sp, FontWeight.SemiBold, C.AccentText),
            modifier = Modifier.heightIn(min = 44.dp).semantics { role = Role.Button }.tap { MealWork.skipPacket() }.padding(start = 10.dp, end = 6.dp, top = 13.dp),
        )
    }
}

/** The speech-to-text screen Android provides (on the phone where it can be), or null without one. */
@Composable
private fun rememberVoice(onText: (String) -> Unit): (() -> Unit)? {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(onText)
        }
    }
    val available = remember { android.speech.SpeechRecognizer.isRecognitionAvailable(context) }
    if (!available) return null
    return {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, tr("Say what you ate"))
        try { launcher.launch(i) } catch (e: android.content.ActivityNotFoundException) { }
    }
}

@Composable
private fun ColumnScope.MealBody(state: AppState, d: MealWork.Draft, packetBar: PacketBar, close: () -> Unit) {
    val context = LocalContext.current
    when (val s = d.status) {
        is MealWork.Status.Words -> WordsInput(
            hint = tr("For example: two slices of toast with jam and a small glass of orange juice"),
            button = tr("Add these foods"),
            bar = packetBar,
        ) { MealWork.fromWords(context, it) }

        is MealWork.Status.Working -> Column(
            Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        ) {
            SoFar(d.base, skip = false)
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp), color = C.AccentText, strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text(Ai.warmUp ?: s.what, style = inter(17.sp, FontWeight.SemiBold), modifier = Modifier.weight(1f))
            }
            // Foods appear as they're named, before the rest is worked out: a receipt filling in.
            if (s.found.isNotEmpty()) {
                Text(
                    tr("Found so far: {0}", s.found.joinToString(", ") { Foods.display(it) }),
                    style = mono(13.sp, color = C.TextSecondary).copy(lineHeight = 19.sp),
                    modifier = Modifier.fillMaxWidth().ruleTop().padding(vertical = 10.dp),
                )
            }
            Text(
                tr("You can close this. Dropi lets you know when it's done."),
                style = inter(13.sp, color = C.TextMuted).copy(lineHeight = 18.sp),
                modifier = Modifier.fillMaxWidth().ruleTop().padding(top = 10.dp),
            )
        }

        is MealWork.Status.Failed -> {
            Text(s.message, style = inter(15.sp, color = C.TextSecondary).copy(lineHeight = 22.sp))
        }

        is MealWork.Status.NeedsGrams -> LabelGrams(state, d, close, packetBar, s.per100, s.read, s.why, s.text, s.code, s.source, s.portion)

        is MealWork.Status.Ready -> Breakdown(state, d.meal ?: Meal(emptyList()), d, close)
    }
}

/** A box for the meal in words, with a big microphone. */
@Composable
private fun WordsInput(hint: String, button: String, bar: PacketBar, onDone: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val voice = rememberVoice { said -> text = said; onDone(said) }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Corner.M))
            .border(1.dp, C.AccentText.copy(alpha = 0.5f), RoundedCornerShape(Corner.M))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f).heightIn(min = 72.dp)) {
            if (text.isEmpty()) Text(hint, style = inter(17.sp, color = C.TextMuted).copy(lineHeight = 23.sp))
            BasicTextField(
                value = text,
                onValueChange = { text = it.take(300) },
                textStyle = inter(17.sp, FontWeight.Medium, C.Text).copy(lineHeight = 24.sp),
                cursorBrush = SolidColor(C.AccentText),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (text.isNotBlank()) onDone(text) }),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = tr("What you ate") },
            )
        }
        if (voice != null) {
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(C.Accent)
                    .semantics { role = Role.Button; contentDescription = tr("Say it") }
                    .tap { voice() },
                contentAlignment = Alignment.Center,
            ) { Ic(R.drawable.lc_mic, C.OnAccent, 26.dp) }
        }
    }
    SheetHint(
        if (voice != null) tr("Tap the microphone and say it, or type it. Speech is turned into text by your phone.")
        else tr("Type it, or use your keyboard's microphone.")
    )
    // The button sits in the pinned bar, over the keyboard.
    androidx.compose.runtime.SideEffect {
        bar.text = button
        bar.ready = text.isNotBlank()
        bar.icon = null
        bar.save = { if (text.isNotBlank()) onDone(text) }
        bar.more = null
        bar.another = null
    }
}

/**
 * After a label photo or a packet scan: what it is, the label's numbers in one line (boxes to type
 * them when they couldn't be read, or on Edit), how much was eaten, and what that comes to, with
 * the likely peak. Saves the meal from here; "Add more to this meal" goes on to the meal screen.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun LabelGrams(
    state: AppState, d: MealWork.Draft, close: () -> Unit, bar: PacketBar,
    found: app.dropi.data.Label.Per100, read: Boolean, why: String? = null, seen: List<String> = emptyList(),
    code: String? = null, source: String = "label", portion: Double? = null,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val view = LocalView.current
    val unit = state.unit
    val fmtT = remember(state.zone) { Fmt(context, state.zone) }
    fun fmt(v: Double?) = v?.let { Glucose.formatNumber(Math.round(it * 10) / 10.0) }.orEmpty()
    // US labels give their numbers per serving; European ones per 100 g.
    val us = found.us
    val per = if (us) tr("per serving") else tr("per 100 g")
    // Keyed to what was read: scanning the label after a barcode wasn't found fills the boxes
    // afresh instead of keeping the empty ones from before.
    var name by remember(found) { mutableStateOf(found.name) }
    var carbs by remember(found) { mutableStateOf(fmt(found.carbs)) }
    var sugars by remember(found) { mutableStateOf(fmt(found.sugars)) }
    var fibre by remember(found) { mutableStateOf(fmt(found.fibre)) }
    var protein by remember(found) { mutableStateOf(fmt(found.protein)) }
    var fat by remember(found) { mutableStateOf(fmt(found.fat)) }
    var serving by remember(found) { mutableStateOf(fmt(found.serving)) }
    // The boxes show when something needs typing (or on Edit); otherwise the numbers are one line.
    var editNums by remember(found) { mutableStateOf(!read || found.carbs == null || us) }
    val saved = remember { MealWork.usual(context) }
    // A scanned packet is on by default: it's usually something bought again, and then it's one tap.
    var keep by remember(found) { mutableStateOf(Foods.normalize(found.name).let { it.isNotEmpty() && (it in saved || code != null) }) }
    val packetG = portion?.let { Math.round(it).toInt() }?.takeIf { !us && it in 5..2000 }
    // The amount set last time for this packet comes first.
    val lastG = remember(code) { code?.let { app.dropi.work.Barcodes.gramsFor(context, it) } }
    var grams by remember { mutableStateOf(lastG ?: found.serving?.let { Math.round(it).toInt() }?.takeIf { us } ?: packetG ?: 100) }
    fun num(t: String) = t.replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.0..(if (us) 400.0 else 100.0) }

    // Where the numbers came from, said only when it's worth saying.
    val note = when {
        source == "barcode" -> why ?: tr("Type the numbers from the label's \"{0}\" column.", per)
        !read -> why ?: tr("Couldn't read the numbers clearly. Type them from the label's \"{0}\" column, or take the photo again straight on.", per)
        else -> null
    }
    SoFar(d.base, skip = true)
    if (note != null) Text(note, style = inter(15.sp, FontWeight.SemiBold).copy(lineHeight = 22.sp))

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FieldLabel(tr("What is it?"))
        FieldBox(name, tr("What is it? (e.g. granola)"), label = tr("What is it?"), onChange = { name = it.take(40) })
    }

    // ---- The label's numbers ----
    val c = num(carbs)
    if (!editNums && c != null) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Corner.M)).border(1.dp, C.Border, RoundedCornerShape(Corner.M)).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Ic(R.drawable.lc_check, C.InRange, 16.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    when (source) {
                        "off" -> tr("From Open Food Facts, {0}", per)
                        "saved" -> tr("As you checked them before, {0}", per)
                        else -> tr("Read from the label, {0}", per)
                    },
                    style = inter(14.sp, FontWeight.SemiBold),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    tr("Edit"),
                    style = inter(14.sp, FontWeight.SemiBold, C.AccentText),
                    modifier = Modifier.heightIn(min = 44.dp).semantics { role = Role.Button }.tap { editNums = true }.padding(start = 12.dp, top = 12.dp),
                )
            }
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                listOf(tr("carbs") to carbs, tr("sugars") to sugars, tr("fibre") to fibre, tr("protein") to protein, tr("fat") to fat).forEach { (label, v) ->
                    Column(Modifier.weight(1f)) {
                        Text(v.ifBlank { "–" }, style = mono(13.sp, FontWeight.Medium, C.Text))
                        Text(label, style = mono(11.sp, color = C.TextMuted))
                    }
                }
            }
            if (source == "off") Text(tr("Check they match the packet's \"{0}\" column.", per), style = inter(13.sp, color = C.TextMuted))
        }
    } else {
        RuleHeader(per)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldLabel(tr("Carbs {0}", per))
                FieldBox(carbs, tr("e.g. 60,5"), numeric = true, label = tr("Carbs {0}", per)) { carbs = it.take(5) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldLabel(tr("Sugars {0}", per))
                FieldBox(sugars, tr("optional"), numeric = true, label = tr("Sugars {0}, optional", per)) { sugars = it.take(5) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldLabel(tr("Fibre"))
                FieldBox(fibre, tr("optional"), numeric = true, label = tr("Fibre {0}, optional", per)) { fibre = it.take(5) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldLabel(tr("Protein"))
                FieldBox(protein, tr("optional"), numeric = true, label = tr("Protein {0}, optional", per)) { protein = it.take(5) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldLabel(tr("Fat"))
                FieldBox(fat, tr("optional"), numeric = true, label = tr("Fat {0}, optional", per)) { fat = it.take(5) }
            }
        }
        if (us) {
            Text(
                tr("This looks like a US label: its numbers are per serving, and its carbs include fibre (Dropi takes the fibre off, as European labels already do). Check the serving size below."),
                style = inter(13.sp, color = C.TextSecondary).copy(lineHeight = 19.sp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldLabel(tr("Serving size on the label (g)"))
                FieldBox(serving, tr("e.g. 40"), numeric = true, label = tr("Serving size in grams")) { serving = it.take(5) }
            }
        }
    }

    // ---- How much ----
    Text(tr("How much did you eat?"), style = inter(17.sp, FontWeight.SemiBold), modifier = Modifier.padding(top = 4.dp))
    val servingG = serving.replace(',', '.').toDoubleOrNull()?.takeIf { it in 1.0..2000.0 }
    val half = packetG?.let { it / 2 }?.takeIf { it >= 5 }
    val options = when {
        us && servingG != null -> listOf(1.0, 1.5, 2.0).map { Math.round(servingG * it).toInt() }.distinct()
        // The packet's serving and half of it first, then plain amounts.
        packetG != null -> (listOfNotNull(packetG, half) + listOf(100, 50)).distinct().take(4)
        else -> listOf(25, 50, 100, 150)
    }.let { o -> if (lastG != null && lastG !in o) (listOf(lastG) + o).take(4) else o }
    fun label(g: Int) = when {
        us && servingG != null -> "${app.dropi.data.Meal.qtyText(g / servingG)} (${g} g)"
        g == packetG -> tr("1 serving · {0} g", g)
        g == half -> tr("½ serving · {0} g", g)
        g == lastG -> tr("Last time · {0} g", g)
        else -> "$g g"
    }
    val wide = options.any { it == packetG || it == half || it == lastG } || (us && servingG != null)
    ChoiceGrid(
        options.map { Choice(label(it)) },
        options.indexOf(grams).takeIf { it >= 0 }, columns = if (wide) 2 else options.size, compact = true,
    ) { grams = options[it] }
    NumberRow(tr("Or set the grams"), grams, step = 5, max = 2000) { grams = it }
    if (code != null) Text(
        tr("Dropi keeps this amount for this packet. Next time you scan it, the meal is filled in at {0} g, ready to save.", grams),
        style = inter(13.sp, color = C.TextMuted).copy(lineHeight = 19.sp),
    )

    // ---- What that comes to ----
    val raw = found.copy(carbs = c, sugars = num(sugars), fibre = num(fibre), protein = num(protein), fat = num(fat), serving = servingG)
    // Per 100 g from here on (a US label's per-serving numbers are converted by its serving size).
    val checked = raw.toPer100()
    val ready = c != null && (!us || servingG != null)
    val key = Foods.normalize(name)
    val eaten = if (ready) app.dropi.data.Label.item(key, grams, checked) else null
    val f = MealFacts(state, d)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Corner.M)).background(C.Card).border(1.dp, C.Border, RoundedCornerShape(Corner.M))
            .padding(14.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (eaten == null) {
            Text(
                if (c == null) tr("Type the carbs {0} to work it out.", per) else tr("Type the serving size to work it out."),
                style = inter(15.sp, FontWeight.SemiBold),
            )
        } else {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(app.dropi.data.Grams.text(eaten.carbs), style = numeral(40.sp))
                Spacer(Modifier.width(8.dp))
                Text(tr("g carbs in {0} g", grams), style = inter(15.sp, color = C.TextSecondary), modifier = Modifier.padding(bottom = 6.dp))
            }
            Text(
                listOfNotNull(
                    eaten.sugars?.let { tr("{0} sugars", app.dropi.data.Grams.text(it)) },
                    eaten.fibre?.let { tr("{0} fibre", app.dropi.data.Grams.text(it)) },
                    eaten.protein?.let { tr("{0} protein", app.dropi.data.Grams.text(it)) },
                    eaten.fat?.let { tr("{0} fat", app.dropi.data.Grams.text(it)) },
                ).joinToString(" · "),
                style = mono(12.sp, color = C.TextSecondary),
            )
            // The likely peak, as on the meal screen: this screen saves the meal itself.
            val one = Meal(listOf(eaten), (eaten.fat ?: 0.0) >= 25 || (eaten.protein ?: 0.0) >= 40, "label")
            // Scanned into a meal: the peak is the whole meal's.
            val meal = d.base?.let { b -> b.copy(items = b.items + eaten, rich = b.rich || one.rich) } ?: one
            val start = f.start
            val est = remember(start?.mmol, key, grams, d.base) { start?.let { MealHistory.estimate(it.mmol, meal.foods, state.measured) } }
            val perGram = remember(state.measured, state.meals, f.name) { app.dropi.data.Learning.perGramFor(state.measured, state.meals, f.name) }
            val curve = app.dropi.data.MealCurve.predict(meal, perGram, est, state.learning.peakMin)
            if (curve != null) {
                Row(Modifier.fillMaxWidth().ruleTop().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    val s0 = start?.mmol
                    if (s0 != null) RangeSquare(C.status(Glucose.status(s0 + curve.rise, app.dropi.data.MealTag.AFTER_MEAL, state.targets)))
                    if (s0 != null) Spacer(Modifier.width(8.dp))
                    Text(
                        if (s0 != null) tr("Likely about {0}, around {1} after eating", Glucose.format(s0 + curve.rise, unit), app.dropi.data.MealCurve.duration(curve.peakMin))
                        else tr("Likely a rise of {0}, around {1} after eating", Foods.delta(curve.rise, unit), app.dropi.data.MealCurve.duration(curve.peakMin)),
                        style = inter(14.sp),
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(if (d.base != null) tr("For the whole meal. An estimate, not advice.") else tr("An estimate, not advice."), style = inter(12.sp, color = C.TextMuted))
            }
        }
    }
    if (eaten != null && key.length >= 2) RememberRow(key, key in saved, eaten, keep) { keep = it }

    // Small ways back: another photo, what the camera read, the barcode.
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
        var show by remember { mutableStateOf(false) }
        // Taken again into the same meal, when this packet is being added to one.
        val again = if (d.base != null) "packet-add" else "packet"
        if (!read && source == "barcode") LabelLink(tr("Scan the label"), C.AccentText) { Launch.mealAction.value = again }
        else LabelLink(tr("Take the photo again")) { Launch.mealAction.value = again }
        LabelLink(tr("Pick from photos")) { Launch.mealAction.value = "$again-pick" }
        if (seen.isNotEmpty()) LabelLink(if (show) tr("Hide what Dropi read") else tr("What Dropi read")) { show = !show }
        if (code != null) Text(
            if (source == "off") tr("Barcode {0} · data from Open Food Facts (ODbL)", code) else tr("Barcode {0}", code),
            style = mono(12.sp, color = C.TextMuted), modifier = Modifier.padding(top = 14.dp),
        )
        if (show) {
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(
                    seen.joinToString("\n"),
                    style = mono(12.sp, color = C.TextSecondary).copy(lineHeight = 18.sp),
                    modifier = Modifier.fillMaxWidth().card(RoundedCornerShape(Corner.S)).padding(12.dp),
                )
            }
        }
    }

    // ---- Save here, or carry on to the meal screen ----
    fun commit() {
        if (keep && eaten != null && key.length >= 2) MealWork.remember(context, eaten)
        MealWork.labelGrams(context, key, grams, checked, code, packetG?.toDouble(), usual = keep)
    }
    // The pinned bar under the sheet shows these, always in view.
    val saveText = saveMealText(f.name) + " · " + fmtT.time(f.ateAt)
    androidx.compose.runtime.SideEffect {
        bar.text = saveText
        bar.ready = ready
        bar.save = {
            commit()
            MealWork.draft?.meal?.let { m ->
                Haptics.confirm(view)
                state.saveMeal(m, f.ateAt, f.name, d.before, f.old?.id ?: 0)
                MealWork.discard()
                close()
            }
        }
        bar.icon = R.drawable.lc_check
        bar.more = { commit() }
        bar.another = {
            commit()
            Launch.mealAction.value = "packet-add"
        }
    }
}

/** A small text link under the label screen. */
@Composable
private fun LabelLink(text: String, color: androidx.compose.ui.graphics.Color = C.TextSecondary, onClick: () -> Unit) {
    Text(
        text, style = inter(13.sp, FontWeight.SemiBold, color),
        modifier = Modifier.heightIn(min = 44.dp).semantics { role = Role.Button }.tap(onClick = onClick).padding(top = 12.dp),
    )
}

/** The meal's time, name and starting reading, worked out from the draft. */
private class MealFacts(state: AppState, d: MealWork.Draft) {
    val old = d.forMeal
    val ateAt = d.started
    val name = d.name ?: app.dropi.data.MealEntry.nameFor(d.started, state.zone)
    val auto = state.startFor(ateAt)
    val start = d.before?.let { id -> state.readings.firstOrNull { it.id == id } } ?: auto
    val last = if (start == null) state.lastReadingBefore(ateAt)?.takeIf { ateAt - it.at < 12 * 3_600_000L } else null
}

/** The pinned Save button under the meal screen. */
@Composable
private fun MealSaveBar(state: AppState, d: MealWork.Draft, close: () -> Unit) {
    val view = LocalView.current
    val meal = d.meal ?: Meal(emptyList())
    val f = MealFacts(state, d)
    // A food still being looked up would be saved as 0 g: wait for it.
    val waiting = meal.items.any { it.key in MealWork.filling }
    PrimaryButton(
        when {
            meal.items.isEmpty() -> tr("Add a food first")
            waiting -> tr("Waiting for a food's numbers…")
            f.old != null -> tr("Save changes")
            else -> saveMealText(f.name)
        },
        Modifier.fillMaxWidth(),
        icon = R.drawable.lc_check,
        enabled = meal.items.isNotEmpty() && !waiting,
    ) {
        Haptics.confirm(view)
        state.saveMeal(meal, f.ateAt, f.name, d.before, f.old?.id ?: 0)
        MealWork.discard()
        close()
    }
}

/**
 * The meal screen: its name and time at the top, the meal as a receipt (each food with a dotted
 * leader to its carbs, a torn line, the totals), the likely peak, and everything else folded
 * under "More". Save is pinned below.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Breakdown(state: AppState, meal: Meal, d: MealWork.Draft, close: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val unit = state.unit
    val fmt = remember(state.zone) { Fmt(context, state.zone) }
    val scores = remember(state.foodScores) { state.foodScores.associateBy { it.food } }
    var editing by remember { mutableStateOf<Int?>(null) }
    var adding by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var why by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(meal.tags.isNotEmpty()) }
    // Carbs and the likely rise up front; sugars, fibre, protein and fat one tap away.
    var savingMeal by remember { mutableStateOf(false) }
    // The food just taken off the meal (and where it was), for its Undo line.
    var removed by remember { mutableStateOf<Pair<Int, MealItem>?>(null) }
    val usual = remember(meal) { MealWork.usual(context) }
    val f = MealFacts(state, d)
    val start = f.start

    // ---- What to do, then the name and time as plain buttons ----
    Text(
        if (f.old != null) tr("Change what you need, then save.") else tr("Check the foods, then save."),
        style = inter(16.sp, FontWeight.SemiBold, C.AccentText),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        EditBox(mealNameShown(f.name), tr("{0}. Change the meal's name or time", mealNameShown(f.name)), Modifier.weight(1f)) { picking = true }
        EditBox(tr("Ate {0}", fmt.time(f.ateAt)), tr("Ate at {0}. Change it", fmt.time(f.ateAt))) { picking = true }
    }
    if (picking) MealWhenDialog(f.ateAt, f.name, fmt, state.zone) { picking = false }

    // ---- The meal as a receipt: each food and its carbs, a torn line, then the totals ----
    RuleHeader(tr("What you ate"), if (meal.items.isEmpty()) null else trn(meal.items.size, "{0} food", "{0} foods"))
    // A packet scanned before, filled in at the usual amount: say so, with a way to change it.
    if (d.packet != null && meal.items.size == 1) {
        Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                tr("A packet you've logged before, at your usual {0}. Tap the food to change it just this time.", app.dropi.data.Portions.shown(meal.items[0].portion)),
                style = inter(13.sp, color = C.TextSecondary).copy(lineHeight = 19.sp),
            )
            MonoLink(tr("Change your usual amount")) { MealWork.changePacketAmount(context) }
        }
    }
    // A photo can't show how much was on the plate: one quick question instead of a silent guess.
    if (meal.source == "photo" && meal.items.any { !it.usual } && f.old == null) PortionPick(meal)
    // Foods whose guesses were scaled from the person's earlier corrections, said once.
    val fixes = remember(meal.source) { app.dropi.Prefs(context).carbFixes }
    val fixed = if (meal.source == "photo" || meal.source == "words") meal.items.filter { !it.usual && app.dropi.data.MealAi.fixFor(it.name, fixes) != null } else emptyList()
    if (fixed.isNotEmpty()) {
        Text(
            tr("Carbs for {0} adjusted to how you've corrected it before.", fixed.joinToString(", ") { Foods.display(it.name).lowercase(app.dropi.L.locale) }),
            style = mono(12.sp, color = C.TextMuted).copy(lineHeight = 17.sp),
            modifier = Modifier.padding(bottom = 8.dp),
        )
    }
    val paper = C.Card
    val edge = C.Border.copy(alpha = 0.7f)
    Column(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val s = 1.dp.toPx()
                val corner = CornerRadius(3.dp.toPx())
                drawRoundRect(paper, cornerRadius = corner)
                drawRoundRect(edge, topLeft = Offset(s / 2, s / 2), size = Size(size.width - s, size.height - s), cornerRadius = corner, style = Stroke(s))
            }
            .padding(top = 6.dp, bottom = 14.dp),
    ) {
        meal.items.forEachIndexed { i, item -> FoodRow(item, scores[item.key], false) { editing = i } }
        removed?.let { (at, item) ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    tr("{0} taken off", Foods.display(item.name)),
                    style = inter(14.sp, color = C.TextMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                MonoLink(tr("Undo")) {
                    Haptics.tap(view)
                    val items = meal.items.toMutableList().apply { add(at.coerceIn(0, size), item) }
                    MealWork.update(meal.copy(items = items))
                    removed = null
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .semantics(mergeDescendants = true) { role = Role.Button }
                    .tap { adding = true }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Ic(R.drawable.lc_plus, C.AccentText, 16.dp)
                Spacer(Modifier.width(8.dp))
                Text(tr("Add a food"), style = inter(15.sp, FontWeight.SemiBold, C.AccentText))
            }
            // A packet scanned straight into this meal.
            Row(
                Modifier
                    .heightIn(min = 48.dp)
                    .semantics(mergeDescendants = true) { role = Role.Button }
                    .tap { Launch.mealAction.value = "packet-add" }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Ic(R.drawable.lc_scan_barcode, C.AccentText, 16.dp)
                Spacer(Modifier.width(8.dp))
                Text(tr("Scan a packet"), style = inter(15.sp, FontWeight.SemiBold, C.AccentText))
            }
        }
        MealTear(Modifier.padding(top = 2.dp))

        // ---- Totals ----
        Column(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(app.dropi.data.Grams.text(meal.carbs), style = numeral(44.sp))
                Spacer(Modifier.width(8.dp))
                Text(tr("g carbs in total"), style = inter(15.sp, color = C.TextSecondary), modifier = Modifier.padding(bottom = 6.dp).weight(1f))
            }
            // Sugars, fibre, protein and fat always in view, four across.
            Row(Modifier.fillMaxWidth().padding(end = 8.dp)) {
                listOf(tr("sugars") to meal.sugars, tr("fibre") to meal.fibre, tr("protein") to meal.protein, tr("fat") to meal.fat).forEach { (label, v) ->
                    Column(Modifier.weight(1f)) {
                        Text(v?.let { tr("{0} g", app.dropi.data.Grams.text(it)) } ?: "–", style = mono(13.sp, FontWeight.Medium, C.Text))
                        Text(label, style = mono(12.sp, color = C.TextMuted))
                    }
                }
            }
            val gapMin = app.dropi.data.Schedule.gapFor(app.dropi.data.MealEntry(at = 0, name = "", meal = meal), state.afterMealMinutes)
            val badges = listOfNotNull(
                meal.speed?.let { it.word to C.AccentText },
                if (meal.hasSugaryDrink) tr("Sugary drink") to C.High else null,
                when {
                    meal.slowDigesting -> tr("Fatty meal: check at {0}", app.dropi.data.MealCurve.duration(gapMin)) to C.High
                    meal.someFatProtein -> tr("Some fat and protein: check at {0}", app.dropi.data.MealCurve.duration(gapMin)) to C.TextSecondary
                    else -> null
                },
            )
            if (badges.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    badges.forEach { (text, color) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RangeSquare(color)
                            Spacer(Modifier.width(6.dp))
                            Text(text, style = mono(12.sp, FontWeight.Medium, C.TextSecondary))
                        }
                    }
                }
            }
        }
    }

    // ---- Likely peak ----
    // All from the meals measured once in AppState, leaving this meal out of its own estimate.
    val othersMeasured = remember(state.measured, f.old?.id) { state.measured.filter { it.entryId != f.old?.id } }
    val est = remember(start?.mmol, meal.foods, othersMeasured) { start?.let { MealHistory.estimate(it.mmol, meal.foods, othersMeasured) } }
    // Breakfast, lunch and dinner each learn their own factor once there are enough of them.
    val perGram = remember(othersMeasured, state.meals, f.name) { app.dropi.data.Learning.perGramFor(othersMeasured, state.meals, f.name) }
    val learnt = state.learning
    val curve = remember(meal, perGram, est, learnt.peakMin) { app.dropi.data.MealCurve.predict(meal, perGram, est, learnt.peakMin) }
    val actual = f.old?.let { o -> state.measuredById[o.id]?.after }.orEmpty()
    RuleHeader(
        if (curve != null && start == null) tr("Likely rise") else tr("Likely peak"),
        if (curve != null && start != null) tr("From your {0} reading, {1}", fmt.time(start.at), Glucose.format(start.mmol, unit)) else null,
    )
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (start == null) {
            Text(
                if (f.last != null) tr("No reading just before this meal. Your last one was at {0} ({1}).", fmt.time(f.last.at), Glucose.format(f.last.mmol, unit))
                else tr("No reading before this meal. Take one before you eat to see where it's likely to take you."),
                style = inter(15.sp, color = C.TextSecondary).copy(lineHeight = 20.sp),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (f.last != null) Chip(tr("Count my {0} reading", fmt.time(f.last.at)), icon = R.drawable.lc_check, selected = true) { MealWork.setBefore(f.last.id) }
                // Only while the reading would still count as "before" (up to 15 min after eating).
                if (f.ateAt > System.currentTimeMillis() - 15 * 60_000L) {
                    Chip(tr("Take one now"), icon = R.drawable.lc_plus, selected = f.last == null) {
                        if (meal.items.isEmpty()) return@Chip
                        state.saveMeal(meal, f.ateAt, f.name, null, f.old?.id ?: 0)
                        MealWork.discard()
                        close()
                        state.startNew(app.dropi.data.MealTag.BEFORE_MEAL)
                    }
                }
            }
        }
        if (curve != null) {
            val s0 = start?.mmol
            FlowRow(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    tr("about {0}", if (s0 != null) Glucose.format(s0 + curve.rise, unit) else Foods.delta(curve.rise, unit)),
                    style = numeral(36.sp, if (s0 != null) C.status(Glucose.status(s0 + curve.rise, app.dropi.data.MealTag.AFTER_MEAL, state.targets)) else C.Text),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    tr("around {0} after eating", app.dropi.data.MealCurve.duration(curve.peakMin)),
                    style = mono(13.sp, color = C.TextSecondary),
                    modifier = Modifier.padding(bottom = 8.dp).align(Alignment.Bottom),
                )
            }
            // A range from how far off past guesses were: narrower as Dropi learns.
            // The range (narrower as Dropi learns) and when it's back down, on one line.
            val range = learnt.spread?.let { sp ->
                val lo = (if (s0 != null) s0 + curve.rise else curve.rise) - sp
                val hi = (if (s0 != null) s0 + curve.rise else curve.rise) + sp
                if (s0 != null) tr("likely {0} to {1}", Glucose.format(lo.coerceAtLeast(s0), unit), Glucose.format(hi, unit))
                else tr("likely a rise of {0} to {1}", Foods.delta(lo.coerceAtLeast(0.0), unit), Foods.delta(hi, unit))
            }
            Text(
                listOfNotNull(range, tr("back near the start by {0}", app.dropi.data.MealCurve.duration(curve.backMin))).joinToString(" · "),
                style = mono(13.sp, FontWeight.Medium, C.TextSecondary),
            )
            ExpectedCurve(curve, s0, actual, unit)
            val outcome = actual.filter { it.first in 30..240 }.maxByOrNull { it.second }
            if (outcome != null && s0 != null) {
                // Expected vs actual: what Dropi guessed from the meals before this one.
                val expected = f.old?.let { learnt.hindcast(it.id)?.expected } ?: (s0 + curve.rise)
                val got = s0 + outcome.second
                Column(Modifier.fillMaxWidth().ruleTop().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        tr("How it went: peaked {0} at {1}.", Glucose.format(got, unit), app.dropi.data.MealCurve.duration(outcome.first)),
                        style = inter(15.sp, FontWeight.SemiBold),
                    )
                    Text(
                        if (kotlin.math.abs(got - expected) <= app.dropi.data.Learning.CLOSE) tr("Dropi expected {0}: close. This meal is now part of what it learns from.", Glucose.format(expected, unit))
                        else tr("Dropi expected {0}, so it was off by {1}. This meal is now part of what it learns from.", Glucose.format(expected, unit), Foods.delta(kotlin.math.abs(got - expected), unit).removePrefix("+")),
                        style = inter(13.sp, color = C.TextSecondary).copy(lineHeight = 18.sp),
                    )
                }
            }
            Row(Modifier.fillMaxWidth().ruleTop(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (curve.personal) tr("From your past meals. Not advice.") else tr("From this meal's numbers. Not advice."),
                    style = inter(13.sp, color = C.TextMuted).copy(lineHeight = 17.sp),
                    modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                )
                Text(
                    caps(if (why) tr("Hide") else tr("Why?")),
                    style = mono(12.sp, FontWeight.Medium, C.AccentText, 0.06f),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(Corner.S))
                        .semantics { role = Role.Button }
                        .tap { why = !why }
                        .padding(horizontal = 8.dp),
                )
            }
            if (why) {
                // What shaped the estimate, one reason a line, like the items on a receipt.
                Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    // What a walk after usually does for this person, learnt from their steps.
                    app.dropi.data.Learning.walkEffect(state.measured, state.steps)?.takeIf { it.first < 0 }?.let { (d, _) ->
                        Text(tr("A walk after eating usually takes about {0} off your rise.", Foods.delta(-d, unit).removePrefix("+")), style = inter(13.sp, color = C.TextSecondary).copy(lineHeight = 19.sp))
                    }
                    if (curve.reasons.isNotEmpty()) {
                        Text(tr("Shaped by: {0}.", curve.reasons.joinToString(", ")), style = inter(13.sp, color = C.TextSecondary).copy(lineHeight = 19.sp))
                    }
                    Text(tr("Carbs, sugars, protein, fat and how fast carbs hit are estimates to check against labels and your usual amounts. Dropi doesn't suggest doses."), style = inter(13.sp, color = C.TextMuted).copy(lineHeight = 19.sp))
                    if (!curve.personal) {
                        Text(tr("It learns your own pattern after a few meals with readings before and after."), style = inter(13.sp, color = C.TextMuted).copy(lineHeight = 19.sp))
                    }
                }
            }
        } else if (start != null) {
            Text(tr("Starts from your {0} reading ({1}). Add the foods to see the likely peak.", fmt.time(start.at), Glucose.format(start.mmol, unit)), style = inter(15.sp, color = C.TextSecondary))
        }
    }

    // ---- More, folded ----
    if (meal.items.isNotEmpty()) {
        Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .ruleTop()
                    .semantics(mergeDescendants = true) { role = Role.Button; stateDescription = if (more) tr("Expanded") else tr("Collapsed") }
                    .tap { more = !more }
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Anything else?"), style = inter(15.sp, FontWeight.SemiBold))
                    Text(tr("A walk after, veggies first, fatty meal, say a change"), style = inter(13.sp, color = C.TextMuted))
                }
                Spacer(Modifier.width(12.dp))
                FoldChevron(more, C.TextSecondary)
            }
            Fold(more) {
                Column(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FieldLabel(tr("Anything else with it?"))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        app.dropi.data.MealTags.ALL.forEach { t ->
                            val on = t.key in meal.tags
                            Chip(t.label, selected = on) {
                                Haptics.tap(view)
                                MealWork.update(meal.copy(tags = if (on) meal.tags - t.key else meal.tags + t.key))
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).ruleTop().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(tr("Fatty or creamy meal"), style = inter(15.sp, FontWeight.SemiBold))
                            Text(tr("Fatty or creamy: the rise comes later, so the after-eating check waits 3 h."), style = inter(13.sp, color = C.TextSecondary).copy(lineHeight = 17.sp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = meal.rich,
                            onCheckedChange = { Haptics.toggle(view, it); MealWork.update(meal.copy(rich = it)) },
                            colors = dropiSwitchColors(),
                            modifier = Modifier.semantics { contentDescription = tr("Fatty or creamy meal, check at 3 hours") },
                        )
                    }
                    if (Ai.usable) {
                        Column(Modifier.fillMaxWidth().ruleTop().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            FieldLabel(tr("Not quite right? Say the change"))
                            ChangeBox { MealWork.change(context, it) }
                            if (MealWork.failedChange) Text(tr("Couldn't apply that. Tap the food to change it instead."), style = inter(13.sp, color = C.High))
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(C.Border.copy(alpha = 0.55f)))
        }
    }

    // Keep the whole meal as one of my meals (two foods or more), and start again or delete.
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (meal.items.size >= 2) {
            val savedAs = remember(meal, savingMeal) { MealWork.savedNameFor(context, meal) }
            Row(
                Modifier.weight(1f).heightIn(min = 48.dp).semantics(mergeDescendants = true) { role = Role.Button }.tap { savingMeal = true },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Ic(R.drawable.lc_bookmark, if (savedAs != null) C.TextSecondary else C.AccentText, 16.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (savedAs != null) tr("Saved as {0}", savedAs) else tr("Save as one of my meals"),
                    style = inter(14.sp, FontWeight.SemiBold, if (savedAs != null) C.TextSecondary else C.AccentText),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else Spacer(Modifier.weight(1f))
        if (f.old != null) {
            Text(
                tr("Delete this meal"),
                style = inter(14.sp, FontWeight.SemiBold, C.Low),
                modifier = Modifier.heightIn(min = 48.dp).semantics { role = Role.Button }.tap {
                    state.deleteMeal(f.old); MealWork.discard(); close()
                }.padding(start = 12.dp, top = 14.dp),
            )
        } else {
            Text(
                tr("Start again"),
                style = inter(14.sp, FontWeight.SemiBold, C.TextSecondary),
                modifier = Modifier.heightIn(min = 48.dp).semantics { role = Role.Button }.tap {
                    MealWork.discard(); close()
                    if (meal.items.isNotEmpty()) state.offerUndo(tr("Meal cleared")) { MealWork.restore(d) }
                }.padding(start = 12.dp, top = 14.dp),
            )
        }
    }

    val open = editing
    if (open != null && open in meal.items.indices) {
        FoodEditDialog(meal.items[open], score = scores[meal.items[open].key], unit = unit,
            saved = usual.keys,
            onDismiss = { editing = null },
            onRemove = {
                removed = open to meal.items[open]
                MealWork.update(meal.copy(items = meal.items.filterIndexed { k, _ -> k != open }))
                editing = null
            },
        ) { item, remember ->
            val old = meal.items[open]
            // A changed guess teaches the next one (photo and words meals; not when renamed).
            MealWork.correct(context, meal, old, item)
            // Remember: saves (or updates) "my <name>". Off, under the same name: forgets it.
            // Renamed and off: the old saved food is left as it was.
            if (remember) MealWork.remember(context, item)
            else if (item.key == old.key && old.key in usual) MealWork.forget(context, old.key)
            MealWork.update(meal.copy(items = meal.items.mapIndexed { k, it -> if (k == open) item.copy(usual = remember) else it }))
            editing = null
        }
    }
    if (savingMeal) {
        SaveMealDialog(meal, onDismiss = { savingMeal = false }) { name ->
            MealWork.saveMeal(context, name, meal)
            Haptics.confirm(view)
            savingMeal = false
        }
    }
    if (adding) {
        val recentFoods = remember(state.meals) { Foods.recent(state.meals, 30) }
        AddFoodDialog(usual, recentFoods, onDismiss = { adding = false }) { item, known, keep ->
            if (keep && known) MealWork.remember(context, item)
            MealWork.update(meal.copy(items = meal.items + item.copy(usual = item.usual || (keep && known))))
            // Added before its numbers came back: they land on the meal when ready.
            if (!known) MealWork.fillIn(context, item)
            adding = false
        }
    }
}

/** A value that opens its picker when tapped: a box with a pencil, so it's plainly a button. */
@Composable
private fun EditBox(text: String, spoken: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Corner.M)
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(C.Card)
            .border(1.dp, C.Border, shape)
            .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = spoken }
            .tap(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = inter(16.sp, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Spacer(Modifier.width(10.dp))
        Ic(R.drawable.lc_pencil, C.TextMuted, 14.dp)
    }
}

/**
 * Save the whole meal under a name the person picks ("My breakfast"). The name starts as the
 * foods themselves; an existing name is replaced, and the dialog says so before it happens.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SaveMealDialog(meal: Meal, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val context = LocalContext.current
    val existing = remember { MealWork.savedMeals(context).keys }
    val suggested = remember {
        MealWork.savedNameFor(context, meal) ?: meal.items.take(3).joinToString(", ") { Foods.display(it.name) }.take(40)
    }
    var name by remember { mutableStateOf(suggested) }
    val clean = name.trim()
    FoodDialogFrame(tr("Save as one of my meals"), onDismiss, footer = {
        PrimaryButton(if (clean in existing) tr("Replace {0}", clean) else tr("Save {0}", clean), Modifier.fillMaxWidth(), enabled = clean.isNotEmpty()) { onSave(clean) }
    }) {
        Text(
            tr("All {0} foods at these amounts, {1} g carbs. Log it again with one tap from + or More › My foods.", meal.items.size, app.dropi.data.Grams.text(meal.carbs)),
            style = inter(13.sp, color = C.TextSecondary).copy(lineHeight = 19.sp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FieldLabel(tr("Name"))
            FieldBox(name, suggested, label = tr("Name")) { name = it.take(40) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(tr("My breakfast"), tr("My lunch"), tr("My dinner"), tr("My snack")).forEach { n ->
                    Chip(n, selected = clean == n) { name = n }
                }
            }
            if (clean in existing) Text(tr("Replaces your saved {0}.", clean), style = inter(13.sp, color = C.High))
        }
    }
}

/** The meal's name and when it was eaten: wrapping chips, never a sideways scroll. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun MealWhenDialog(ateAt: Long, name: String, fmt: Fmt, zone: java.time.ZoneId, onDone: () -> Unit) {
    var pickingTime by remember { mutableStateOf(false) }
    val now = remember { System.currentTimeMillis() }
    val minsAgo = ((now - ateAt) / 60_000L).toInt()
    val presets = listOf(0 to tr("Now"), 15 to tr("{0} min ago", 15), 30 to tr("{0} min ago", 30), 60 to tr("{0} h ago", 1))
    val onPreset = presets.firstOrNull { kotlin.math.abs(it.first - minsAgo) <= 2 }
    SubSheet(tr("Which meal?"), onDone, footer = { PrimaryButton(tr("Done"), Modifier.fillMaxWidth()) { onDone() } }) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // Names are saved in English; only how they look is translated.
            app.dropi.data.MealEntry.NAMES.forEach { n -> Chip(mealNameShown(n), selected = n == name) { MealWork.setName(n) } }
        }
        Text(
            tr("Ate at {0}", fmt.time(ateAt)),
            style = heading(20.sp),
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp).ruleTop().padding(top = 12.dp).semantics { heading() },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            presets.forEach { (m, label) -> Chip(label, selected = onPreset?.first == m) { MealWork.setWhen(now - m * 60_000L) } }
            Chip(if (onPreset == null) fmt.time(ateAt) else tr("Other time"), icon = R.drawable.lc_clock, selected = onPreset == null) { pickingTime = true }
        }
    }
    if (pickingTime) WhenPicker(ateAt, zone, onDismiss = { pickingTime = false }) { t -> MealWork.setWhen(t); pickingTime = false }
}

/** One food on the receipt: its name, a dotted leader to its carbs, and a mono line of portion and what's in it. */
@Composable
private fun FoodRow(item: MealItem, score: Foods.Score?, nutrition: Boolean, onClick: () -> Unit) {
    val rise = score?.takeIf { it.ranked }?.let { Rise.of(it.rise) }
    val looking = item.key in MealWork.filling
    val g = { v: Double -> app.dropi.data.Grams.text(v) }
    val details = when {
        looking -> listOf(item.portionShown(), tr("looking up its numbers…"))
        else -> listOfNotNull(
            item.portionShown(),
            if (item.sugaryDrink) tr("sugary drink") else item.giValue?.takeIf { item.carbs > 0 }?.let { app.dropi.data.Gi.speed(it).word.lowercase() },
            item.protein?.takeIf { it > 0 && nutrition }?.let { tr("{0} g protein", g(it)) },
            item.fat?.takeIf { it > 0 && nutrition }?.let { tr("{0} g fat", g(it)) },
            rise?.let { tr("{0} last time", it.word.lowercase()) },
        )
    }
    val spoken = buildString {
        append(tr("{0}, {1} grams of carbs, {2}", Foods.display(item.name), g(item.carbs), details.joinToString(", ")))
        if (item.usual) append(tr(", your usual amount"))
    }
    // A line of the receipt: "Toast ······ 28 g", then the amount and what's in it in mono.
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val dots = C.Border
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = spoken }
            .tap(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(Modifier.fillMaxWidth()) {
            Text(
                Foods.display(item.name),
                style = inter(15.sp, FontWeight.SemiBold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { layout = it },
                modifier = Modifier
                    .weight(1f)
                    .alignBy(LastBaseline)
                    .drawBehind {
                        // The dotted leader, from the end of the name to the grams.
                        val l = layout ?: return@drawBehind
                        val last = l.lineCount - 1
                        if (last < 0) return@drawBehind
                        val from = l.getLineRight(last) + 8.dp.toPx()
                        val to = size.width - 8.dp.toPx()
                        if (to - from < 4.dp.toPx()) return@drawBehind
                        val y = l.getLineBottom(last) - 6.dp.toPx()
                        drawLine(
                            dots, Offset(from, y), Offset(to, y), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.01f, 4.dp.toPx())),
                        )
                    },
            )
            Text(
                if (looking) "…" else tr("{0} g", g(item.carbs)),
                style = mono(14.sp, FontWeight.SemiBold, C.Text),
                maxLines = 1,
                modifier = Modifier.alignBy(LastBaseline),
            )
            // Tap to change: said by the arrow, not by a hint.
            Ic(R.drawable.lc_chevron_right, C.TextMuted, 16.dp, modifier = Modifier.padding(start = 6.dp).align(Alignment.CenterVertically))
        }
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            if (rise != null) {
                RangeSquare(riseColor(rise))
                Spacer(Modifier.width(6.dp))
            }
            // One of My foods: the same bookmark as on the + panel.
            if (item.usual) {
                Ic(R.drawable.lc_bookmark, C.AccentText, 12.dp, contentDescription = null)
                Spacer(Modifier.width(6.dp))
            }
            Text(
                details.joinToString(" · "),
                style = mono(12.sp, color = if (looking) C.AccentText else C.TextMuted).copy(lineHeight = 16.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

/** A dashed tear across the meal's receipt, above its totals. */
@Composable
private fun MealTear(modifier: Modifier = Modifier) {
    val dash = C.Border
    androidx.compose.foundation.Canvas(modifier.fillMaxWidth().height(14.dp)) {
        val y = size.height / 2
        drawLine(
            dash, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())),
        )
    }
}

/** "sugars ········ 12 g": a receipt line in mono with a dotted leader between. */
@Composable
private fun LeaderLine(label: String, value: String) {
    val dots = C.Border
    Row(
        Modifier.fillMaxWidth().heightIn(min = 24.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = mono(13.sp, color = C.TextSecondary), maxLines = 1)
        androidx.compose.foundation.Canvas(Modifier.weight(1f).height(8.dp).padding(horizontal = 8.dp)) {
            val y = size.height - 1.dp.toPx()
            drawLine(
                dots, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.01f, 4.dp.toPx())),
            )
        }
        Text(value, style = mono(13.sp, FontWeight.SemiBold, C.Text), maxLines = 1)
    }
}

/** A field's small label, in mono capitals. */
@Composable
private fun FieldLabel(text: String, modifier: Modifier = Modifier) {
    Text(caps(text), style = mono(12.sp, FontWeight.Medium, C.TextSecondary, 0.06f), modifier = modifier)
}

/**
 * A meal's name as shown. Names are saved in English ("Breakfast"…), so only Dropi's own
 * defaults are translated; a name the person typed is shown as it is.
 */
private fun mealNameShown(name: String): String = when (name) {
    "Breakfast" -> tr("Breakfast")
    "Lunch" -> tr("Lunch")
    "Dinner" -> tr("Dinner")
    "Snack" -> tr("Snack")
    else -> name
}

/** "Save breakfast": a whole phrase per default name, so Icelandic can use the right case. */
private fun saveMealText(name: String): String = when (name) {
    "Breakfast" -> tr("Save breakfast")
    "Lunch" -> tr("Save lunch")
    "Dinner" -> tr("Save dinner")
    "Snack" -> tr("Save snack")
    else -> tr("Save {0}", name.lowercase())
}

@Composable
fun riseColor(r: Rise) = when (r) {
    Rise.GENTLE -> C.InRange
    Rise.MODERATE -> C.High
    Rise.BIG -> C.VeryHigh
}

/** "Make the juice a small glass": typed or said. */
@Composable
private fun ChangeBox(onSend: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val voice = rememberVoice { said -> onSend(said) }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(Corner.M))
            .border(1.dp, C.Border, RoundedCornerShape(Corner.M))
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f).padding(vertical = 12.dp)) {
            if (text.isEmpty()) Text(tr("e.g. I only ate half the rice"), style = inter(15.sp, color = C.TextMuted))
            BasicTextField(
                value = text,
                onValueChange = { text = it.take(200) },
                textStyle = inter(15.sp, color = C.Text),
                cursorBrush = SolidColor(C.AccentText),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (text.isNotBlank()) { onSend(text); text = "" } }),
                maxLines = 3,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = tr("Change to the meal") },
            )
        }
        val icon = if (text.isBlank() && voice != null) R.drawable.lc_mic else R.drawable.lc_send
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .semantics { role = Role.Button; contentDescription = if (icon == R.drawable.lc_mic) tr("Say the change") else tr("Apply the change") }
                .tap {
                    if (text.isNotBlank()) { onSend(text); text = "" } else voice?.invoke()
                },
            contentAlignment = Alignment.Center,
        ) { Ic(icon, C.AccentText, 20.dp) }
    }
}

/** A single-line box with a hint. */
@Composable
private fun FieldBox(value: String, hint: String, numeric: Boolean = false, label: String? = null, onDone: (() -> Unit)? = null, onChange: (String) -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(Corner.M))
            .border(1.dp, C.Border, RoundedCornerShape(Corner.M))
            .padding(horizontal = 16.dp, vertical = 16.dp),
    ) {
        if (value.isEmpty()) Text(hint, style = inter(15.sp, color = C.TextMuted))
        BasicTextField(
            value = value,
            onValueChange = onChange,
            textStyle = inter(15.sp, color = C.Text),
            cursorBrush = SolidColor(C.AccentText),
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { onDone?.invoke(); defaultKeyboardAction(ImeAction.Done) }),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label ?: hint },
        )
    }
}

/** − number + where the number itself can be tapped and typed. */
@Composable
private fun NumberRow(label: String, value: Int, step: Int, max: Int, unit: String = "g", onChange: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StepButton(R.drawable.lc_minus, tr("{0} less", step)) { onChange((value - step).coerceAtLeast(0)) }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
            BasicTextField(
                value = text,
                onValueChange = { v ->
                    val digits = v.filter(Char::isDigit).take(4)
                    text = digits
                    digits.toIntOrNull()?.let { onChange(it.coerceAtMost(max)) }
                },
                textStyle = numeral(40.sp).copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                cursorBrush = SolidColor(C.AccentText),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                modifier = Modifier.widthIn(min = 80.dp, max = 140.dp).semantics { contentDescription = tr("{0}, {1}. Edit to type a number", label, value) },
            )
            Text(unit, style = mono(15.sp, FontWeight.Medium, C.TextSecondary), modifier = Modifier.padding(bottom = 10.dp).clearAndSetSemantics {})
        }
        StepButton(R.drawable.lc_plus, tr("{0} more", step)) { onChange((value + step).coerceAtMost(max)) }
    }
}

@Composable
private fun StepButton(icon: Int, label: String, onClick: () -> Unit) {
    val view = LocalView.current
    Box(
        Modifier
            .size(52.dp)
            .clip(RoundedCornerShape(Corner.M))
            .border(1.dp, C.Border, RoundedCornerShape(Corner.M))
            .semantics { role = Role.Button; contentDescription = label }
            .tap { Haptics.tap(view); onClick() },
        contentAlignment = Alignment.Center,
    ) { Ic(icon, C.Text, 20.dp) }
}

/** A number of grams typed in a box: decimals with a comma or a point; empty means not known. */
@Composable
private fun DecimalBox(label: String, value: Double?, modifier: Modifier = Modifier, highlight: Boolean = false, onChange: (Double?) -> Unit) {
    var text by remember { mutableStateOf(value?.let { app.dropi.data.Grams.text(it).replace('.', ',') }.orEmpty()) }
    // Changed from outside (the amount chips): show the new value.
    LaunchedEffect(value) {
        if (app.dropi.data.Grams.parse(text) != value) text = value?.let { app.dropi.data.Grams.text(it).replace('.', ',') }.orEmpty()
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FieldLabel(label)
        BasicTextField(
            value = text,
            onValueChange = { v ->
                val cleaned = v.filter { it.isDigit() || it == ',' || it == '.' }
                val mark = cleaned.indexOfFirst { it == ',' || it == '.' }
                val t = if (mark < 0) cleaned.take(4)
                else cleaned.substring(0, mark).take(4) + cleaned[mark] + cleaned.substring(mark + 1).filter(Char::isDigit).take(1)
                text = t
                onChange(if (t.isEmpty()) null else app.dropi.data.Grams.parse(t)?.coerceAtMost(400.0))
            },
            textStyle = numeral(22.sp),
            cursorBrush = SolidColor(C.AccentText),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
            decorationBox = { inner ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clip(RoundedCornerShape(Corner.M))
                        .border(if (highlight) 1.5.dp else 1.dp, if (highlight) C.AccentText else C.Border, RoundedCornerShape(Corner.M))
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (text.isEmpty()) Text("–", style = numeral(22.sp, C.TextMuted))
                    inner()
                }
            },
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = tr("{0} in grams, {1}. Decimals allowed", label, value?.let { app.dropi.data.Grams.text(it) } ?: tr("not set"))
            },
        )
    }
}

/** Carbs, sugars, protein, fat and fibre in two columns of boxes. */
@Composable
private fun NumbersGrid(item: MealItem, onChange: (MealItem) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DecimalBox(tr("Carbs"), item.carbs, Modifier.weight(1f), highlight = true) { onChange(item.copy(carbs = it ?: 0.0)) }
            DecimalBox(tr("of which sugars"), item.sugars, Modifier.weight(1f)) { onChange(item.copy(sugars = it)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DecimalBox(tr("Protein"), item.protein, Modifier.weight(1f)) { onChange(item.copy(protein = it)) }
            DecimalBox(tr("Fat"), item.fat, Modifier.weight(1f)) { onChange(item.copy(fat = it)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DecimalBox(tr("Fibre"), item.fibre, Modifier.weight(1f)) { onChange(item.copy(fibre = it)) }
            Spacer(Modifier.weight(1f))
        }
    }
}

/** The five numbers for a food as one tidy row, for the add-a-food preview. */
@Composable
private fun NumbersPreview(item: MealItem?) {
    Row(Modifier.fillMaxWidth()) {
        listOf(tr("carbs") to item?.carbs, tr("sugars") to item?.sugars, tr("fibre") to item?.fibre, tr("protein") to item?.protein, tr("fat") to item?.fat).forEach { (label, v) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                if (item == null) Box(Modifier.padding(horizontal = 8.dp).fillMaxWidth().height(26.dp).clip(RoundedCornerShape(2.dp)).background(C.SurfaceLight))
                else Text(v?.let { app.dropi.data.Grams.text(it) } ?: "–", style = numeral(22.sp), maxLines = 1)
                // Inter here, not mono: five Icelandic words ("kolvetni") have to fit across a narrow dialog.
                Text(label, style = inter(13.sp, color = C.TextSecondary), maxLines = 1, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

/** A dialog laid over the meal screen, sliding content in a rounded card. */
@Composable
private fun FoodDialogFrame(
    title: String,
    onDismiss: () -> Unit,
    footer: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    // A full sheet over the meal, its buttons pinned at the bottom.
    SubSheet(title, onDismiss, footer = { FooterButtons(footer) }) { content() }
}

/**
 * Add a food: as the name is typed its numbers show underneath, from the person's usual amounts,
 * then Dropi's food list, then (after a short pause in typing) the on-device AI. Pick how much,
 * change the numbers if needed, and the button says exactly what will be added.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AddFoodDialog(
    usual: Map<String, app.dropi.data.Usual>,
    recent: List<String>,
    onDismiss: () -> Unit,
    onAdd: (MealItem, Boolean, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    var name by remember { mutableStateOf("") }
    val key = Foods.normalize(name)
    // The food at one portion, and where it came from.
    var base by remember { mutableStateOf<MealItem?>(null) }
    var from by remember { mutableStateOf("") }
    var looking by remember { mutableStateOf(false) }
    var qty by remember { mutableStateOf(1.0) }
    var other by remember { mutableStateOf(false) }
    var otherPortion by remember { mutableStateOf("") }
    var numbersOpen by remember { mutableStateOf(false) }
    var edited by remember { mutableStateOf<MealItem?>(null) }
    // Remember these numbers as "my <food>": on already when it's one the person has saved.
    var keep by remember(key) { mutableStateOf(key in usual) }
    // The big food list (USDA), to search and pick from. Only a pick uses it: it never fills a
    // food in by itself, so the usual order (My foods, last time, Dropi's list, the AI) is unchanged.
    var db by remember { mutableStateOf<List<app.dropi.data.FoodDb.Food>>(emptyList()) }
    LaunchedEffect(Unit) { db = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.dropi.data.FoodDb.load(context) } }
    var picked by remember(key) { mutableStateOf<app.dropi.data.FoodDb.Food?>(null) }

    // Get the model loading now, so it's ready by the time the name is typed.
    LaunchedEffect(Unit) { app.dropi.work.Ai.warm(context) }
    // Done on the keyboard asks straight away instead of waiting for a pause.
    var askNow by remember { mutableStateOf(0) }
    // A weight typed for a food known by weight ("100 g" → "150 g"): scaled at once, no new lookup.
    // A bare number counts in the food's own unit ("150" for a food listed per 100 g), so it follows as it's typed.
    val baseUnit = base?.let { app.dropi.data.gramsUnit(it.portion)?.second }
    val typedG = if (!other) null else app.dropi.data.gramsUnit(otherPortion)
        ?: otherPortion.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && baseUnit != null }?.let { it to baseUnit!! }
    val byWeight = base?.takeIf { b -> typedG != null && app.dropi.data.gramsUnit(b.portion)?.second == typedG.second }
    LaunchedEffect(key, if (other && byWeight == null) otherPortion else "", askNow) {
        // A different food or amount: numbers typed for the old one don't carry over.
        edited = null
        looking = false
        if (key.length < 2) { base = null; return@LaunchedEffect }
        if (byWeight != null) return@LaunchedEffect
        // A food picked from the list, with no other amount typed: its numbers stay.
        if (picked != null && !(other && otherPortion.isNotBlank())) return@LaunchedEffect
        // An amount that isn't in grams ("2 slices") for a picked food: looked up the usual way.
        picked = null
        val portion = otherPortion.trim().takeIf { other && it.isNotEmpty() }
        val u = usual[key]
        val basic = app.dropi.data.Basics.find(key)
        val known = MealWork.cached(context, key, portion)
        when {
            portion == null && u == null && known != null -> { base = known; from = tr("From last time") }
            portion != null && known != null -> { base = known; from = tr("From last time") }
            portion == null && u != null -> {
                base = MealItem(key, u.portion, carbs = u.carbs, sugars = u.sugars, protein = u.protein, fat = u.fat, fibre = u.fibre, usual = true); from = tr("From My foods")
            }
            portion == null && basic != null -> { base = basic.copy(name = key); from = tr("Found: {0}, from Dropi's food list", app.dropi.data.FoodNames.shown(basic.name)) }
            app.dropi.work.Ai.usable -> {
                base = null
                if (askNow == 0) kotlinx.coroutines.delay(700) // wait for a pause in typing
                looking = true
                val found = MealWork.lookup(context, key, portion)
                looking = false
                base = found?.copy(name = key, portion = portion ?: found.portion)
                from = if (found != null) tr("Dropi's best guess. Change it if you know better.") else ""
                if (found == null) numbersOpen = true
            }
            else -> { base = null; from = ""; numbersOpen = true }
        }
        if (portion == null) qty = 1.0
    }

    val preview = when {
        byWeight != null && typedG != null -> byWeight.copy(qty = 1.0).withGrams(typedG.first)
        else -> base?.let { b -> if (other) b.copy(qty = 1.0) else b.withQty(qty) }
    }
    // Numbers typed by hand follow a new weight too, scaled from what was typed.
    val current = edited?.let { e -> if (typedG != null && e.grams != null && byWeight != null) e.withGrams(typedG.first) else e }
        ?: preview ?: MealItem(key, otherPortion.trim().ifEmpty { "1 portion" }, carbs = 0.0)
    val known = edited != null || preview != null

    FoodDialogFrame(tr("Add a food"), onDismiss, footer = {
        PrimaryButton(
            when {
                key.length < 2 -> tr("Add")
                known -> tr("Add {0} · {1} g carbs", Foods.display(key), app.dropi.data.Grams.text(current.carbs))
                // Without the AI nothing would fill the carbs in later: never add a food as 0 g by accident.
                !app.dropi.work.Ai.usable -> tr("Type its carbs first")
                else -> tr("Add {0}", Foods.display(key))
            },
            Modifier.fillMaxWidth(),
            enabled = key.length >= 2 && (known || app.dropi.work.Ai.usable),
        ) { onAdd(current.copy(name = key), known, keep) }
    }) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FieldLabel(tr("What is it?"))
            FieldBox(name, tr("e.g. hard boiled egg"), label = tr("What is it?"), onDone = { askNow++ }) {
                // A new name after a pick: the picked food's amount doesn't carry over.
                if (picked != null && Foods.normalize(it) != key) { other = false; otherPortion = "" }
                name = it.take(40)
            }
        }
        // One tap: your saved foods first (most used first), then the foods you log most. While a
        // name is typed, only the ones that match it.
        val picks = remember(usual, recent, key) {
            val rank = recent.withIndex().associate { (i, f) -> f to i }
            val mine = usual.keys.sortedWith(compareBy<String> { rank[it] ?: Int.MAX_VALUE }.thenBy { it })
            val all = mine.map { it to true } + recent.filter { it !in usual }.map { it to false }
            all.filter { (f, _) -> key.length < 2 || (f != key && (f.startsWith(key) || f.contains(" $key") || f.contains(key))) }.take(10)
        }
        if (picks.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (key.length < 2) FieldLabel(if (usual.isNotEmpty()) tr("My foods and recent") else tr("Recent"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    picks.forEach { (f, mine) ->
                        Chip(Foods.display(f), icon = if (mine) R.drawable.lc_bookmark else null) {
                            Haptics.tap(view)
                            name = Foods.display(f)
                            askNow++
                        }
                    }
                }
            }
        }

        // The food list: matches for the name, one tap to use its numbers.
        val matches by androidx.compose.runtime.produceState(emptyList<app.dropi.data.FoodDb.Food>(), db, key, picked) {
            value = if (picked != null || key.length < 2 || db.isEmpty()) emptyList()
                else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { app.dropi.data.FoodDb.search(db, name) }
        }
        val pick = picked
        if (pick != null) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Corner.M)).background(C.Card).border(1.dp, C.Border, RoundedCornerShape(Corner.M))
                    .padding(start = 14.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Ic(R.drawable.lc_check, C.InRange, 16.dp)
                Spacer(Modifier.width(10.dp))
                Text(pick.name, style = inter(13.sp, color = C.TextSecondary).copy(lineHeight = 18.sp), modifier = Modifier.weight(1f).padding(vertical = 8.dp))
                Text(
                    tr("Change"),
                    style = inter(13.sp, FontWeight.SemiBold, C.AccentText),
                    modifier = Modifier.heightIn(min = 44.dp).semantics { role = Role.Button }.tap {
                        picked = null; base = null; other = false; otherPortion = ""; askNow++
                    }.padding(start = 10.dp, end = 6.dp, top = 13.dp),
                )
            }
        } else if (matches.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                FieldLabel(tr("From the food list"))
                matches.forEach { f ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).ruleTop()
                            .semantics(mergeDescendants = true) { role = Role.Button }
                            .tap {
                                Haptics.tap(view)
                                picked = f
                                edited = null
                                base = f.item(key)
                                from = tr("From the food list (USDA)")
                                qty = 1.0
                                // Its most common portion first, in grams; 100 g when it has none.
                                val first = f.portions.firstOrNull()
                                other = first != null
                                otherPortion = first?.let { "${it.second} g" } ?: ""
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(f.name, style = inter(14.sp).copy(lineHeight = 19.sp), maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(12.dp))
                        Text(tr("{0} g / 100 g", app.dropi.data.Grams.text(f.carbs)), style = mono(12.sp, color = C.TextMuted))
                    }
                }
                Text(tr("Carbs per 100 g, fibre taken off. Data: USDA FoodData Central."), style = inter(12.sp, color = C.TextMuted), modifier = Modifier.padding(top = 4.dp))
            }
        }

        if (key.length >= 2) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldLabel(tr("How much?"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val b = base
                    if (pick != null) {
                        // The picked food's own portions, in grams, then 100 g.
                        (pick.portions.take(3) + ("" to 100)).distinctBy { it.second }.forEach { (label, g) ->
                            Chip(if (label.isEmpty()) "$g g" else "$label · $g g", selected = (other && otherPortion == "$g g") || (!other && g == 100)) {
                                Haptics.tap(view); other = true; otherPortion = "$g g"; edited = null
                            }
                        }
                    } else if (b != null && !other) {
                        listOf(1.0, 2.0, 3.0).forEach { q ->
                            Chip(b.withQty(q).portionShown(), selected = qty == q) { Haptics.tap(view); qty = q; edited = null }
                        }
                    }
                    if (pick == null) Chip(tr("Other amount"), selected = other || b == null) { other = !other || b == null; edited = null }
                }
                if (pick != null) FieldBox(otherPortion, tr("Or type the grams, e.g. 150 g"), label = tr("How much"), onDone = { askNow++ }) { otherPortion = it.take(30); other = true }
                else if (other || base == null) FieldBox(otherPortion, tr("e.g. 150 g, 1 bowl, a handful"), label = tr("How much"), onDone = { askNow++ }) { otherPortion = it.take(30); other = true }
            }

            Column(
                Modifier.fillMaxWidth().ruleTop().padding(top = 14.dp)
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when {
                    looking -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = C.AccentText, strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(tr("Looking it up…"), style = inter(15.sp, FontWeight.SemiBold, C.TextSecondary))
                    }
                    edited != null -> FieldLabel(tr("Your numbers"))
                    preview != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Ic(R.drawable.lc_check, C.AccentText, 16.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(from, style = inter(13.sp, FontWeight.SemiBold, C.TextSecondary))
                    }
                    app.dropi.work.Ai.usable -> Text(tr("Looks it up when you stop typing."), style = inter(13.sp, color = C.TextSecondary))
                    else -> Text(tr("Not in Dropi's list. Type the numbers from the packet or your own amounts."), style = inter(13.sp, color = C.TextSecondary))
                }
                NumbersPreview(if (looking || !known) null else current)
                if (known) Text(tr("Grams for {0}.", current.portionShown()), style = mono(12.sp, color = C.TextMuted))
                if (looking) Text(tr("You can add it now; the numbers land on the meal when they're ready."), style = inter(13.sp, color = C.TextMuted))
                if (!numbersOpen) {
                    GhostButton(tr("Change the numbers"), color = C.AccentText) { numbersOpen = true }
                }
            }
            if (numbersOpen) NumbersGrid(current) { edited = it }
            if (known) RememberRow(key, key in usual, current, keep) { keep = it }
        }
    }
}

/** Change one food: how much, its five numbers (decimals welcome), and whether to remember it. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun FoodEditDialog(
    initial: MealItem,
    score: Foods.Score?,
    unit: app.dropi.data.GlucoseUnit,
    saved: Set<String>,
    onDismiss: () -> Unit,
    onRemove: () -> Unit,
    onDone: (MealItem, Boolean) -> Unit,
) {
    val view = LocalView.current
    // [basis]: the food as its numbers were last set (by the guess or by hand). Every amount change
    // is worked out from it, so going 150 → 40 → 150 g lands back on the same numbers, no drift.
    var basis by remember(initial) { mutableStateOf(initial) }
    var item by remember(initial) { mutableStateOf(initial) }
    // Its name: change it to save a separate food ("my lasagna") next to the one already saved.
    var name by remember(initial) { mutableStateOf(Foods.display(initial.name)) }
    val key = Foods.normalize(name).ifBlank { initial.key }
    var keep by remember(initial) { mutableStateOf(initial.key in saved || initial.usual) }
    FoodDialogFrame(Foods.display(key), onDismiss, footer = {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GhostButton(tr("Remove"), Modifier.weight(1f), color = C.Low) { onRemove() }
            PrimaryButton(tr("Done"), Modifier.weight(2f)) { onDone(item.copy(name = key), keep) }
        }
    }) {
        Text(item.portionShown(), style = mono(13.sp, FontWeight.Medium, C.TextSecondary))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(0.5, 1.0, 1.5, 2.0, 3.0).forEach { q ->
                Chip(basis.withQty(q).portionShown(), selected = item.portion == basis.portion && item.qty == q) {
                    Haptics.tap(view)
                    item = basis.withQty(q)
                }
            }
        }
        // A food weighed in grams (or ml): set the weight and every number follows, live.
        val g = item.grams
        if (g != null) {
            val unitWord = app.dropi.data.gramsUnit(item.portion)?.second ?: "g"
            NumberRow(if (unitWord == "ml") tr("Millilitres") else tr("Grams"), Math.round(g).toInt(), step = if (g >= 100) 10 else 5, max = 3000, unit = unitWord) { n ->
                if (n > 0) item = basis.withGrams(n.toDouble())
            }
        }
        Text(tr("How much of each, for what you ate. 0,8 and 0.8 both work."), style = inter(13.sp, color = C.TextMuted))
        // Typing a number sets the food's numbers at this amount; later amount changes scale from them.
        NumbersGrid(item) { item = it; basis = it }
        if (initial.carbs != item.carbs && initial.qty == item.qty && initial.portion == item.portion) {
            Text(tr("Guessed {0} g carbs. You changed it to {1} g.", app.dropi.data.Grams.text(initial.carbs), app.dropi.data.Grams.text(item.carbs)), style = inter(13.sp, color = C.TextMuted))
        }

        Column(Modifier.fillMaxWidth().ruleTop().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FieldLabel(tr("Name"))
            FieldBox(name, Foods.display(initial.name), label = tr("Name")) { name = it.take(40) }
            if (key != initial.key) Text(tr("Saved as a separate food. Your {0} stays as it was.", Foods.display(initial.name).lowercase(app.dropi.L.locale)), style = inter(13.sp, color = C.TextMuted))
        }
        RememberRow(key, key in saved, item, keep) { keep = it }

        if (score != null) {
            Column(
                Modifier.fillMaxWidth().ruleTop().padding(top = 12.dp).semantics(mergeDescendants = true) {},
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(tr("After {0}, last time", Foods.display(initial.name).lowercase()), style = inter(15.sp, FontWeight.SemiBold))
                if (!score.ranked) {
                    Text(tr("1 meal so far: {0} {1}. Two make a pattern.", Foods.delta(score.rise, unit), unit.label), style = mono(12.sp, color = C.TextMuted))
                } else {
                    val r = Rise.of(score.rise)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(Foods.delta(score.rise, unit), style = numeral(24.sp))
                        Spacer(Modifier.width(8.dp))
                        RangeSquare(riseColor(r))
                        Spacer(Modifier.width(6.dp))
                        Text(trn(score.meals, "{1}, {0} meal", "{1}, {0} meals", r.word), style = mono(12.sp, color = C.TextSecondary))
                    }
                }
            }
        }
    }
}

/**
 * The expected rise as a soft curve over the hours after eating, with the start as a baseline
 * and, for a logged meal, what actually happened as dots on top.
 */
@Composable
private fun ExpectedCurve(curve: app.dropi.data.MealCurve.Curve, start: Double?, actual: List<Pair<Int, Double>>, unit: app.dropi.data.GlucoseUnit) {
    // The shared chart style: the expected curve is the main (ink) line over a grey spread.
    val line = Chart.ink
    val fill = Chart.spreadMost
    val base = C.Border
    val dot = C.Text
    val muted = C.TextMuted
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val labelStyle = mono(12.sp, color = muted)
    val endMin = maxOf(curve.backMin + 30, actual.maxOfOrNull { it.first } ?: 0, 180).coerceAtMost(300)
    val top = maxOf(curve.rise, actual.maxOfOrNull { it.second } ?: 0.0, 1.0) * 1.15
    val bottom = minOf(0.0, actual.minOfOrNull { it.second } ?: 0.0) - 0.2
    androidx.compose.foundation.Canvas(
        Modifier
            .fillMaxWidth()
            .height(120.dp)
            .semantics {
                val d = Foods.delta(curve.rise, unit)
                val peak = app.dropi.data.MealCurve.duration(curve.peakMin)
                contentDescription =
                    if (actual.isNotEmpty()) tr("Expected curve: rises about {0} {1}, peaking around {2} after eating, with your actual readings shown as dots", d, unit.label, peak)
                    else tr("Expected curve: rises about {0} {1}, peaking around {2} after eating", d, unit.label, peak)
            },
    ) {
        val labelH = 18.dp.toPx()
        val w = size.width
        val h = size.height - labelH
        fun x(min: Double) = (min / endMin * w).toFloat()
        fun y(v: Double) = (h - (v - bottom) / (top - bottom) * h).toFloat()
        drawLine(base, androidx.compose.ui.geometry.Offset(0f, y(0.0)), androidx.compose.ui.geometry.Offset(w, y(0.0)), strokeWidth = 1.dp.toPx())
        val path = androidx.compose.ui.graphics.Path()
        val area = androidx.compose.ui.graphics.Path()
        area.moveTo(0f, y(0.0))
        var m = 0.0
        while (m <= endMin) {
            val px = x(m); val py = y(curve.at(m))
            if (m == 0.0) path.moveTo(px, py) else path.lineTo(px, py)
            area.lineTo(px, py)
            m += 3.0
        }
        area.lineTo(w, y(0.0)); area.close()
        drawPath(area, fill)
        drawPath(
            path, line,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                Chart.lineW.toPx(), cap = StrokeCap.Round,
                pathEffect = if (actual.isNotEmpty()) androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())) else null,
            ),
        )
        actual.filter { it.first in 0..endMin }.forEach { (mm, v) ->
            with(Chart) { readingDot(dot, androidx.compose.ui.geometry.Offset(x(mm.toDouble()), y(v)), C.Sheet) }
        }
        // Hour marks along the bottom.
        var hr = 0
        while (hr * 60 <= endMin) {
            val t = measurer.measure(if (hr == 0) tr("ate") else tr("{0} h", hr), labelStyle)
            val px = (x(hr * 60.0) - t.size.width / 2f).coerceIn(0f, w - t.size.width)
            drawText(t, topLeft = androidx.compose.ui.geometry.Offset(px, h + 2.dp.toPx()))
            hr++
        }
        if (start != null) {
            val t = measurer.measure(Glucose.format(start, unit), labelStyle)
            drawText(t, topLeft = androidx.compose.ui.geometry.Offset(w - t.size.width, y(0.0) - t.size.height - 1.dp.toPx()))
        }
    }
}


/**
 * "Portion: Smaller · As guessed · Bigger" over a photo meal: scales every guessed food (not the
 * person's usual amounts) by ¾ or 1⅓. Picking again re-scales from the last pick, never compounding.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PortionPick(meal: app.dropi.data.Meal) {
    val view = androidx.compose.ui.platform.LocalView.current
    var factor by remember { mutableStateOf(1.0) }
    val options = listOf(0.75 to tr("Smaller"), 1.0 to tr("About right"), 1.33 to tr("Bigger"))
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(tr("How big was the portion?"), style = inter(13.sp, FontWeight.SemiBold, C.TextSecondary))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (q, label) ->
                Chip(label, selected = factor == q) {
                    if (factor == q) return@Chip
                    Haptics.segment(view)
                    val r = q / factor
                    fun sc(v: Double?) = v?.let { app.dropi.data.Grams.round(it * r) }
                    MealWork.update(meal.copy(items = meal.items.map { i ->
                        if (i.usual) i else i.copy(carbs = app.dropi.data.Grams.round(i.carbs * r), sugars = sc(i.sugars), fibre = sc(i.fibre), protein = sc(i.protein), fat = sc(i.fat))
                    }))
                    factor = q
                }
            }
        }
    }
}


/**
 * "Remember as my lasagna" (or "Update my lasagna" when one is saved already): these numbers
 * become the person's own amount for that food, used before any guess next time.
 */
@Composable
private fun RememberRow(key: String, exists: Boolean, item: MealItem, keep: Boolean, onChange: (Boolean) -> Unit) {
    val view = LocalView.current
    val shown = Foods.display(key).lowercase(app.dropi.L.locale)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).ruleTop().padding(top = 12.dp)
            .toggleable(value = keep, role = Role.Switch) { Haptics.toggle(view, it); onChange(it) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(if (exists) tr("Update {0} in My foods", shown) else tr("Add {0} to My foods", shown), style = inter(15.sp, FontWeight.SemiBold))
            Text(
                if (exists && keep) tr("Replaces the one you saved: {0} g carbs for {1}", app.dropi.data.Grams.text(item.carbs / item.qty.coerceAtLeast(0.1)), app.dropi.data.Portions.shown(item.portion))
                else tr("Next time: {0} g carbs for {1}", app.dropi.data.Grams.text(item.carbs / item.qty.coerceAtLeast(0.1)), app.dropi.data.Portions.shown(item.portion)),
                style = mono(12.sp, color = C.TextMuted),
            )
        }
        Switch(checked = keep, onCheckedChange = null, colors = dropiSwitchColors())
    }
}
