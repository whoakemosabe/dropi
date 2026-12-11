package app.dropi.work

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.dropi.Prefs
import app.dropi.data.Foods
import app.dropi.data.Label
import app.dropi.data.Meal
import app.dropi.data.MealAi
import app.dropi.data.MealItem
import app.dropi.data.MealTags
import app.dropi.data.Usual
import app.dropi.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The meal being worked out, app-wide: a photo, words or a label go in, a breakdown comes out.
 * It lives outside any screen, so closing the meal screen doesn't stop the work; if it finishes
 * while the screen is closed, a notification brings the person back to check it.
 */
object MealWork {
    sealed interface Status {
        /**
         * [what]: shown, in the app's language; [en]: the same in English, for problem reports.
         * [found]: the foods named so far, shown while the rest is worked out.
         */
        data class Working(val what: String, val found: List<String> = emptyList(), val en: String = what) : Status {
            /** "Found so far: Rice, Egg", or null before anything is named. */
            val foundText: String? get() = if (found.isEmpty()) null else tr("Found so far: {0}", found.joinToString(", ") { Foods.display(it) })
        }
        data object Ready : Status
        data class Failed(val message: String) : Status
        /** A label was read (or couldn't be, [read] false: the numbers are typed); how much was eaten is still needed. */
        data class NeedsGrams(
            val per100: Label.Per100, val read: Boolean = true, val why: String? = null, val text: List<String> = emptyList(),
            /** The packet's barcode, so the numbers checked or typed are kept for next time. */
            val code: String? = null,
            /** Where the numbers came from: "label", "off" (Open Food Facts), "saved" (scanned before) or "barcode" (nothing found). */
            val source: String = "label",
            /** The packet's own serving in grams, as the first guess for how much was eaten. */
            val portion: Double? = null,
        ) : Status
        /** Waiting for the person to say what they ate. */
        data object Words : Status
    }

    data class Draft(
        val id: Long,
        val status: Status,
        val meal: Meal? = null,
        /** The photo it came from, while it's being looked at. */
        val photo: Uri? = null,
        /** The logged meal being changed, or null for a new one. */
        val forMeal: app.dropi.data.MealEntry? = null,
        /** When it was eaten: when the photo, words or label came in, unless changed. */
        val started: Long = System.currentTimeMillis(),
        /** Breakfast, lunch…; null: picked from the time. */
        val name: String? = null,
        /** The reading it starts from, when the person chose one. */
        val before: Long? = null,
        /** Which meal this is (kept through changes), so late results never land on another one. */
        val session: Long = 0,
        /** A packet scanned before, filled in at its usual amount: its barcode (to change that amount). */
        val packet: String? = null,
        /** The foods already in the meal while one more packet is scanned into it (Scan another). */
        val base: Meal? = null,
    )

    var draft by mutableStateOf<Draft?>(null)
        private set

    /** Dropi is on screen (set as it comes and goes); when it isn't, a finished meal is a notification. */
    @Volatile var visible = true

    /** The meal screen is showing. */
    var open by mutableStateOf(false)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var counter = 0L

    /** Background work that keeps going when the person leaves the app (see [MealService]). */
    private fun job(ctx: Context, block: suspend () -> Unit) {
        MealService.hold(ctx)
        scope.launch {
            try { block() } finally { MealService.release(ctx) }
        }
    }

    private fun start(status: Status, meal: Meal? = null, photo: Uri? = null): Long {
        val id = ++counter
        draft = Draft(id, status, meal, photo, session = id)
        open = true
        return id
    }

    /** Only the newest piece of work may land. */
    private fun land(id: Long, d: Draft) {
        val now = draft
        // The time it started and the meal being changed carry over.
        if (now?.id != id) return
        val kept = d.copy(started = now.started, forMeal = d.forMeal ?: now.forMeal, name = d.name ?: now.name, before = d.before ?: now.before, session = now.session, base = d.base ?: now.base)
        // A packet scanned into a meal: once it's worked out, it joins the foods already there.
        draft = if (kept.status is Status.Ready && kept.meal != null && kept.base != null) kept.copy(meal = join(kept.base, kept.meal), base = null, packet = null) else kept
    }

    /** [more] added to the end of [meal]. */
    private fun join(meal: Meal, more: Meal) = meal.copy(items = meal.items + more.items, rich = meal.rich || more.rich)

    /** An unsaved meal that a packet could be scanned into, or null. */
    fun pending(): Draft? {
        val d = draft ?: return null
        val foods = when (d.status) {
            is Status.Ready -> d.meal?.items
            else -> d.base?.items
        }
        if (foods.isNullOrEmpty()) return null
        // A logged meal opened just to look at it isn't waiting for anything.
        if (d.forMeal != null && d.meal == d.forMeal.meal) return null
        return d
    }

    /**
     * Before the camera opens for one more packet: the meal so far, kept on the phone, so it isn't
     * lost if Android closes Dropi while the camera is open. Not for a logged meal being changed.
     */
    fun keepForCamera(context: Context) {
        val d = draft
        val m = d?.let { if (it.status is Status.Ready) it.meal else it.base }?.takeIf { it.items.isNotEmpty() }
        Prefs(context).packetMeal = if (d == null || m == null || d.forMeal != null) null else org.json.JSONObject()
            .put("meal", m.toJson()).put("started", d.started).put("name", d.name ?: "").put("before", d.before ?: -1L)
            .put("at", System.currentTimeMillis()).toString()
    }

    /** The meal kept by [keepForCamera], when Dropi was closed meanwhile (at most an hour ago). */
    private fun keptForCamera(ctx: Context): Draft? {
        val s = Prefs(ctx).packetMeal ?: return null
        return try {
            val o = org.json.JSONObject(s)
            if (System.currentTimeMillis() - o.getLong("at") > 3_600_000L) return null
            val m = Meal.fromJson(o.getString("meal"))?.takeIf { it.items.isNotEmpty() } ?: return null
            val id = ++counter
            Draft(id, Status.Ready, m, started = o.getLong("started"), name = o.optString("name").ifBlank { null },
                before = o.optLong("before", -1L).takeIf { it >= 0 }, session = id)
        } catch (e: Exception) { null }
    }

    /** Back from the packet being scanned to the meal it was being added to. */
    fun skipPacket() {
        val d = draft ?: return
        val base = d.base ?: return
        draft = d.copy(id = ++counter, status = Status.Ready, meal = base, base = null, packet = null)
    }

    fun usual(context: Context): Map<String, Usual> = Prefs(context).usualFoods

    /** Remembers [item] at its portion as the person's own amount for that food. */
    fun remember(context: Context, item: MealItem) {
        val p = Prefs(context)
        val per = if (item.qty > 0) 1.0 / item.qty else 1.0
        fun s(v: Double?) = v?.let { app.dropi.data.Grams.round(it * per) }
        p.usualFoods = p.usualFoods + (item.key to Usual(item.portion, app.dropi.data.Grams.round(item.carbs * per), s(item.sugars), s(item.protein), s(item.fat), s(item.fibre)))
    }

    /**
     * The person changed the carbs of a food the AI guessed (photo or words): remember by how much,
     * per portion, so the next guess for that food comes closer. Ignored for their usual amounts,
     * labels and barcodes (those are real numbers), and for wild ratios (a different food typed).
     */
    fun correct(context: Context, meal: Meal, old: MealItem, new: MealItem) {
        if (meal.source != "photo" && meal.source != "words") return
        if (old.usual || old.carbs <= 0.5 || new.carbs == old.carbs) return
        if (app.dropi.data.Foods.key(old.name) != app.dropi.data.Foods.key(new.name)) return
        val ratio = (new.carbs / new.qty.coerceAtLeast(0.1)) / (old.carbs / old.qty.coerceAtLeast(0.1))
        if (ratio !in 0.25..4.0) return
        val p = Prefs(context)
        val k = app.dropi.data.Foods.key(old.name)
        p.carbFixes = p.carbFixes + (k to (p.carbFixes[k].orEmpty() + ratio).takeLast(5))
    }

    /** Puts a saved food back exactly as it was (Undo after removing it). */
    fun keep(context: Context, key: String, u: Usual) {
        val p = Prefs(context)
        p.usualFoods = p.usualFoods + (key to u)
    }

    fun forget(context: Context, food: String) {
        val p = Prefs(context)
        p.usualFoods = p.usualFoods - food
    }

    /** Whole meals saved by name, oldest first. */
    fun savedMeals(context: Context): Map<String, Meal> = Prefs(context).savedMeals

    /**
     * Keeps [meal] as one of the person's meals under [name] (replacing one of that name). The
     * occasion's own tags (a walk after, ill…) and the photo are left behind; the foods are kept.
     */
    fun saveMeal(context: Context, name: String, meal: Meal) {
        val p = Prefs(context)
        val keep = meal.copy(tags = emptyList(), source = "typed")
        p.savedMeals = (p.savedMeals - name) + (name to keep)
    }

    fun forgetMeal(context: Context, name: String) {
        val p = Prefs(context)
        p.savedMeals = p.savedMeals - name
    }

    /** The saved meal with exactly these foods (same names and amounts), if there is one. */
    fun savedNameFor(context: Context, meal: Meal): String? {
        if (meal.items.size < 2) return null
        fun sig(m: Meal) = m.items.map { it.key + "|" + it.portion }.sorted()
        val s = sig(meal)
        return Prefs(context).savedMeals.entries.lastOrNull { sig(it.value) == s }?.key
    }

    /** A photo of a plate. */
    fun fromPhoto(context: Context, uri: Uri) {
        val ctx = context.applicationContext
        Alerts.cancelMeal(ctx)
        val id = start(Status.Working(tr("Looking at your plate…"), en = "Looking at your plate…"), photo = uri)
        job(ctx) {
            val meal = try {
                Ai.mealFromPhoto(ctx, uri) { foods ->
                    // Each food as it's named, on the main thread with the screen.
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        val d = draft
                        if (d?.id == id && d.status is Status.Working) draft = d.copy(status = (d.status as Status.Working).copy(found = foods))
                    }
                }
            } catch (e: Throwable) { null }
            // Only our own copy of the photo is deleted, and only this job's.
            if (uri.authority == "${ctx.packageName}.files") try { File(File(ctx.cacheDir, "scans"), uri.lastPathSegment ?: "").takeIf { it.isFile }?.delete() } catch (e: Exception) { }
            finish(ctx, id, meal, tr("Couldn't make out the meal. Say what you ate instead, or add the foods yourself."))
        }
    }

    /** "Say what you ate", before anything has been said. */
    fun words() {
        start(Status.Words)
    }

    /** A meal said or typed in words. */
    fun fromWords(context: Context, text: String) {
        if (text.isBlank()) return
        val ctx = context.applicationContext
        val id = start(Status.Working(tr("Working out your meal…"), en = "Working out your meal…"))
        job(ctx) {
            val meal = try { Ai.mealFromWords(ctx, MealAi.words(text), "words") } catch (e: Throwable) { null }
                ?.let { m -> m.copy(tags = (m.tags + MealTags.fromWords(text)).distinct()) }
            finish(ctx, id, meal, tr("Couldn't work that out. Try naming each food, like \"2 slices of toast and jam\"."))
        }
    }

    /** "Make the juice a small glass": the change applied to the meal on screen. */
    fun change(context: Context, text: String) {
        val current = draft?.meal ?: return fromWords(context, text)
        if (text.isBlank()) return
        val ctx = context.applicationContext
        val id = ++counter
        draft = draft!!.copy(id = id, status = Status.Working(tr("Changing it…"), en = "Changing it…"), meal = current)
        job(ctx) {
            val meal = try { Ai.mealFromWords(ctx, MealAi.change(current, text), current.source) } catch (e: Throwable) { null }
                ?.let { m -> m.copy(tags = (current.tags + m.tags + MealTags.fromWords(text)).distinct()) }
            if (meal == null) land(id, Draft(id, Status.Ready, current, forMeal = draft?.forMeal, started = draft?.started ?: System.currentTimeMillis()).also { failedChange = true })
            else finish(ctx, id, meal.copy(rich = meal.rich || current.rich), "")
        }
    }

    /** Foods added by hand whose numbers are being looked up. */
    var filling by mutableStateOf(setOf<String>())
        private set

    /**
     * A food added by hand with no numbers: they come from the built-in basics (eggs, bacon,
     * bread…) straight away, else the on-device model works them out from its name and portion.
     */
    fun fillIn(context: Context, item: MealItem) {
        if (item.carbs > 0 || item.protein != null || item.fat != null) return
        val session = draft?.session
        fun put(found: MealItem) {
            val d = draft ?: return
            if (d.session != session) return // a different meal by now
            val m = d.meal ?: return
            val portion = if (item.portion == "1 portion") found.portion else item.portion
            val filled = item.copy(
                portion = portion, carbs = found.carbs, sugars = found.sugars, fibre = found.fibre,
                protein = found.protein, fat = found.fat, gi = found.gi, drink = found.drink || item.drink,
            ).let { if (item.qty != 1.0) it.copy(qty = 1.0).withQty(item.qty) else it }
            draft = d.copy(meal = m.copy(items = m.items.map { if (it.key == item.key && it.carbs == 0.0 && it.protein == null) filled else it }))
        }
        val basic = app.dropi.data.Basics.find(item.name)
        // A portion that isn't the basic's own ("3 slices" of bacon) goes to the model when it can.
        if (basic != null && (item.portion == "1 portion" || item.portion == basic.portion || !Ai.usable)) { put(basic); return }
        val portion = item.portion.takeIf { it != "1 portion" }
        cached(context, item.name, portion)?.let { put(it); return }
        if (!Ai.usable) return
        val ctx = context.applicationContext
        filling = filling + item.key
        // Foods added within a moment of each other go to the model as one question.
        pending += PendingFill(item, portion, basic, ::put)
        if (pending.size == 1) android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ flushFills(ctx) }, 600)
    }

    private class PendingFill(val item: MealItem, val portion: String?, val basic: MealItem?, val put: (MealItem) -> Unit)
    private val pending = ArrayList<PendingFill>()

    private fun flushFills(ctx: Context) {
        val batch = pending.toList()
        pending.clear()
        if (batch.isEmpty()) return
        job(ctx) {
            val found: List<MealItem?> = if (batch.size == 1) {
                val b = batch[0]
                listOf(try { lookup(ctx, b.item.name, b.portion) } catch (e: Throwable) { null })
            } else {
                // One meal question for all of them, matched back by name (or order).
                val words = batch.joinToString("; ") { "${it.portion ?: "1 normal portion"} of ${it.item.name}" }
                val items = try { Ai.mealFromWords(ctx, MealAi.words(words), "typed")?.items.orEmpty() } catch (e: Throwable) { emptyList() }
                batch.mapIndexed { i, b ->
                    (items.firstOrNull { it.key == b.item.key } ?: items.getOrNull(i)?.takeIf { items.size == batch.size })
                        ?.also { rememberAnswer(ctx, b.item.name, b.portion, it) }
                }
            }
            // Back on the main thread, where the screen changes the draft too.
            withContext(Dispatchers.Main) {
                batch.forEachIndexed { i, b ->
                    (found[i] ?: b.basic)?.let { b.put(it) }
                    filling = filling - b.item.key
                }
            }
        }
    }

    /** True for a moment after a change in words didn't work (the meal stays as it was). */
    var failedChange by mutableStateOf(false)

    /** A photo of a nutrition label: exact numbers, then how much was eaten. */
    fun fromLabel(context: Context, uri: Uri) {
        val ctx = context.applicationContext
        val id = start(Status.Working(tr("Reading the label…"), en = "Reading the label…"))
        job(ctx) { labelFlow(ctx, id, uri, "label.jpg") }
    }

    /**
     * Scan a packet: one photo, whichever side. A barcode on it is looked up first (a packet seen
     * before goes straight to the meal); no barcode, or one Open Food Facts doesn't know, and the
     * same photo is read as a label, kept for that barcode.
     */
    fun fromPacket(context: Context, uri: Uri, add: Boolean = false) {
        val ctx = context.applicationContext
        // Android may have closed Dropi while the camera was open: the meal kept for it comes back.
        val into = if (add) draft ?: keptForCamera(ctx) else null
        Prefs(ctx).packetMeal = null
        val id = if (into != null) {
            // Scan another: the meal so far waits in [Draft.base] while this packet is worked out.
            val base = if (into.status is Status.Ready) into.meal else into.base
            val next = ++counter
            draft = into.copy(id = next, status = Status.Working(tr("Reading the packet…"), en = "Reading the packet…"), meal = null, photo = null, packet = null, base = base?.takeIf { it.items.isNotEmpty() })
            open = true
            next
        } else start(Status.Working(tr("Reading the packet…"), en = "Reading the packet…"))
        job(ctx) {
            val code = try { Barcodes.read(ctx, uri) } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                null
            }
            if (code == null) {
                labelFlow(ctx, id, uri, "packet.jpg")
                return@job
            }
            land(id, Draft(id, Status.Working(tr("Looking up the packet…"), en = "Looking up the packet…")))
            val found = Barcodes.lookup(ctx, code)
            knownPacket(ctx, found)?.let { (meal, c) ->
                forgetShot(ctx, "packet.jpg")
                land(id, Draft(id, Status.Ready, meal, packet = c))
                return@job
            }
            if (found is Barcodes.Result.Ok) {
                forgetShot(ctx, "packet.jpg")
                land(id, Draft(id, Status.NeedsGrams(found.found.per100, code = code, source = if (found.saved) "saved" else "off", portion = found.found.serving)))
                return@job
            }
            // Not listed (or offline): read the photo as a label; what's found is kept for this barcode.
            Diag.log(ctx, "Packet: barcode $code ${if (found is Barcodes.Result.Offline) "couldn't be looked up" else "isn't in Open Food Facts"}, reading the label")
            missing = code; missingAt = System.currentTimeMillis()
            land(id, Draft(id, Status.Working(tr("Reading the label…"), en = "Reading the label…")))
            labelFlow(ctx, id, uri, "packet.jpg",
                whyIfNothing = if (found is Barcodes.Result.Offline) tr("Couldn't reach Open Food Facts, and the label wasn't on this photo. Take a photo of the nutrition table, or type the numbers.")
                    else tr("This packet isn't in Open Food Facts yet. Take a photo of its nutrition table, or type the numbers. Dropi keeps them for next time."))
        }
    }

    /** Reads a label photo into the grams step (shared by Scan a label and Scan a packet). */
    private suspend fun labelFlow(ctx: Context, id: Long, uri: Uri, shot: String, whyIfNothing: String? = null) {
        val lines = Scan.lines(ctx, uri)
        val found = Label.read(lines)
        // The on-device model reads the same text when the table didn't parse cleanly, and
        // fills in what's missing (sugars, fibre, the product's name).
        val ai = if (lines.isNotEmpty() && Ai.usable && (found?.carbs == null || found.sugars == null || found.fibre == null || found.protein == null || found.fat == null)) {
            // A US label is read per serving (with its serving size), the same as the parser reads it.
            try { Ai.readLabel(ctx, Label.prompt(lines.joinToString("\n"), us = Label.isUs(lines))) { Label.parseAi(it) } } catch (e: Throwable) { null }
        } else null
        val p = when {
            found?.carbs != null -> found.copy(
                sugars = found.sugars ?: ai?.sugars, fibre = found.fibre ?: ai?.fibre, name = ai?.name.orEmpty(),
                protein = found.protein ?: ai?.protein, fat = found.fat ?: ai?.fat,
                serving = found.serving ?: ai?.serving,
            )
            ai?.carbs != null -> ai.copy(us = Label.isUs(lines))
            else -> null
        }
        val why = whyIfNothing ?: if (lines.isEmpty()) Scan.problem else tr("Found text, but no carbs or sugars in it.")
        val whyEn = if (lines.isEmpty()) Scan.problemEn else "Found text, but no carbs or sugars in it."
        // What was read and from where, and the camera's text when something's missing, so a
        // problem report shows exactly what the label gave.
        if (p != null) {
            fun mark(v: Double?, mine: Double?) = when { mine != null -> "read"; v != null -> "AI"; else -> "–" }
            Diag.log(ctx, "Label: carbs ${mark(p.carbs, found?.carbs)}, sugars ${mark(p.sugars, found?.sugars)}, fibre ${mark(p.fibre, found?.fibre)}, " +
                "protein ${mark(p.protein, found?.protein)}, fat ${mark(p.fat, found?.fat)}; AI ${if (ai != null) "answered" else if (Ai.usable) "not needed or no answer" else "not ready"}")
            if (p.fibre == null || p.protein == null || p.fat == null) Diag.log(ctx, "Label text: " + Scan.lastText.take(30).joinToString(" | ").take(900))
        }
        if (p == null) Diag.log(ctx, "Label: nothing usable (${whyEn ?: "?"}; ${Scan.lastText.size} lines read; AI ${if (ai != null) "answered" else if (Ai.usable) "had no answer" else "not ready"})")
        else if (found?.carbs == null) Diag.log(ctx, "Label: the parser missed it, the AI read it (${Scan.lastText.size} lines)")
        val seen = Scan.lastText
        // The label of a packet whose barcode wasn't found: what's read here is kept for that barcode.
        val code = missing?.takeIf { System.currentTimeMillis() - missingAt < 15 * 60_000L }
        if (p == null && lines.isNotEmpty()) {
            // The table couldn't be read, but the photo may show the barcode.
            val bc = try { Barcodes.read(ctx, uri) } catch (e: Throwable) { null }
            val r = bc?.let { Barcodes.lookup(ctx, it) }
            knownPacket(ctx, r)?.let { (meal, c) ->
                forgetShot(ctx, shot)
                land(id, Draft(id, Status.Ready, meal, packet = c))
                return
            }
            if (r is Barcodes.Result.Ok) {
                forgetShot(ctx, shot)
                land(id, Draft(id, Status.NeedsGrams(r.found.per100, text = seen, code = r.code, source = if (r.saved) "saved" else "off", portion = r.found.serving)))
                return
            }
        }
        forgetShot(ctx, shot)
        land(id, Draft(id, if (p != null) Status.NeedsGrams(p, text = seen, code = code) else Status.NeedsGrams(Label.Per100(null, null, null, us = Label.isUs(lines)), read = false, why = why, text = seen, code = code)))
    }

    /** A label or barcode photo is deleted once it's been read. */
    private fun forgetShot(ctx: Context, name: String) { try { Scan.shotFile(ctx, name).delete() } catch (e: Exception) { } }

    /** A barcode that Open Food Facts didn't know, so a label scanned next can be kept for it. */
    @Volatile private var missing: String? = null
    @Volatile private var missingAt = 0L

    /**
     * Scan a barcode: the number is read on the phone and looked up in Open Food Facts (only the
     * number is sent). Packets seen before come from the phone. Not found: type the numbers or
     * scan the label, and they're kept for that barcode.
     */
    fun fromBarcode(context: Context, uri: Uri) {
        val ctx = context.applicationContext
        val id = start(Status.Working(tr("Reading the barcode…"), en = "Reading the barcode…"))
        job(ctx) {
            val code = try { Barcodes.read(ctx, uri) } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Diag.log(ctx, "Barcode: reading failed (${e.javaClass.simpleName}: ${e.message?.take(160)})")
                null
            }
            forgetShot(ctx, "barcode.jpg")
            if (code == null) {
                if (!Barcodes.unreadable) Diag.log(ctx, "Barcode: none found on the photo")
                land(id, Draft(id, Status.NeedsGrams(
                    Label.Per100(null, null, null), read = false, source = "barcode",
                    why = if (Barcodes.unreadable) tr("Couldn't open the photo the camera took. Try again, and if it keeps happening, send a problem report from More.")
                        else tr("No barcode found on the photo. Take it again closer, with the stripes filling most of the frame, or scan the label instead."),
                )))
                return@job
            }
            land(id, Draft(id, Status.Working(tr("Looking up the packet…"), en = "Looking up the packet…")))
            val blank = Label.Per100(null, null, null)
            val found = Barcodes.lookup(ctx, code)
            // Scanned and logged before: straight to the meal at the usual amount.
            knownPacket(ctx, found)?.let { (meal, c) ->
                land(id, Draft(id, Status.Ready, meal, packet = c))
                return@job
            }
            land(id, Draft(id, when (val r = found) {
                is Barcodes.Result.Ok -> Status.NeedsGrams(r.found.per100, code = code, source = if (r.saved) "saved" else "off", portion = r.found.serving)
                is Barcodes.Result.NotListed -> {
                    missing = code; missingAt = System.currentTimeMillis()
                    Diag.log(ctx, "Barcode: $code isn't in Open Food Facts")
                    Status.NeedsGrams(blank, read = false, code = code, source = "barcode",
                        why = tr("This packet isn't in Open Food Facts yet. Type the numbers from its label, or scan the label. Dropi keeps them for next time."))
                }
                is Barcodes.Result.Offline -> {
                    missing = code; missingAt = System.currentTimeMillis()
                    Status.NeedsGrams(blank, read = false, code = code, source = "barcode",
                        why = tr("Couldn't reach Open Food Facts. Check the internet connection and try again, or type the numbers from the label."))
                }
                Barcodes.Result.NoBarcode -> Status.NeedsGrams(blank, read = false, source = "barcode", why = tr("No barcode found on the photo."))
            }))
        }
    }

    /** How much of the labelled food was eaten, with the per-100 g numbers as checked or typed. */
    fun labelGrams(context: Context, name: String, grams: Int, p: Label.Per100, code: String? = null, portion: Double? = null, usual: Boolean = false) {
        val d = draft ?: return
        // A packet's numbers, as checked or typed, are kept for its barcode, with the amount
        // eaten: next time the scan goes straight to the meal at that amount.
        if (code != null && p.carbs != null) {
            Barcodes.remember(context, code, app.dropi.data.Packet.Found(p.copy(carbs = p.netCarbs, us = false, serving = null, name = name), portion))
            Barcodes.rememberGrams(context, code, grams)
            if (missing == code) missing = null
        }
        val item = Label.item(name, grams, p).copy(usual = usual)
        val one = Meal(listOf(item), richFor(item), "label")
        draft = d.copy(status = Status.Ready, meal = d.base?.let { join(it, one) } ?: one, base = null)
    }

    private fun richFor(item: MealItem) = (item.fat ?: 0.0) >= 25 || (item.protein ?: 0.0) >= 40

    /**
     * A packet scanned and logged before, with a name and an amount: the meal, filled in at that
     * amount, so a known packet is scan → Save. Null when it still needs the grams step.
     */
    private fun knownPacket(ctx: Context, r: Barcodes.Result?): Pair<Meal, String>? {
        if (r !is Barcodes.Result.Ok || !r.saved) return null
        val p = r.found.per100
        if (p.carbs == null || p.name.isBlank()) return null
        val g = Barcodes.gramsFor(ctx, r.code) ?: return null
        val item = Label.item(p.name, g, p)
        return Meal(listOf(item), richFor(item), "label") to r.code
    }

    /** "Change your usual amount" on a known packet: back to the grams step, numbers as kept. */
    fun changePacketAmount(context: Context) {
        val d = draft ?: return
        val code = d.packet ?: return
        val f = Barcodes.saved(context, code) ?: return
        draft = d.copy(status = Status.NeedsGrams(f.per100, code = code, source = "saved", portion = f.serving), meal = null, packet = null)
    }

    /** A meal logged before, again. */
    fun again(meal: Meal) {
        start(Status.Ready, meal.copy(source = "typed"))
    }

    /** An empty meal to fill in by hand. */
    fun manual() {
        start(Status.Ready, Meal(emptyList(), false, "typed"))
    }

    /** A new meal starting with one of the person's saved foods, at its saved amount. */
    fun withSaved(key: String, u: Usual) {
        val item = MealItem(key, u.portion, carbs = u.carbs, sugars = u.sugars, fibre = u.fibre, protein = u.protein, fat = u.fat, usual = true)
        start(Status.Ready, Meal(listOf(item), false, "typed"))
    }

    /** A logged meal, opened for changes. */
    fun edit(entry: app.dropi.data.MealEntry) {
        val id = ++counter
        draft = Draft(id, Status.Ready, entry.meal, forMeal = entry, started = entry.at, name = entry.name, before = entry.before, session = id)
        open = true
    }

    /** When it was eaten; a new time drops a chosen start reading. */
    fun setWhen(at: Long) { draft = draft?.copy(started = at, before = null) }
    fun setName(name: String) { draft = draft?.copy(name = name) }
    fun setBefore(readingId: Long?) { draft = draft?.copy(before = readingId) }

    /** Works out one food's numbers from its name and portion (the add-a-food preview). */
    suspend fun lookup(context: Context, name: String, portion: String?): MealItem? {
        cached(context, name, portion)?.let { return it }
        if (!Ai.usable) return null
        val found = try { Ai.food(context.applicationContext, name, portion) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { null }
        if (found != null) rememberAnswer(context, name, portion, found)
        return found
    }

    // ---- Answers kept, so a food looked up once is instant the next time ----

    private fun cacheKey(name: String, portion: String?) = Foods.normalize(name) + "|" + (portion?.trim()?.lowercase().orEmpty())

    /** A food the AI worked out before, at the same amount. */
    fun cached(context: Context, name: String, portion: String?): MealItem? =
        Prefs(context).foodCache[cacheKey(name, portion)]?.copy(name = Foods.normalize(name))

    private fun rememberAnswer(context: Context, name: String, portion: String?, item: MealItem) {
        val p = Prefs(context)
        p.foodCache = p.foodCache + (cacheKey(name, portion) to item)
    }

    /** The person changed the meal on screen. */
    fun update(meal: Meal) {
        val d = draft ?: return
        draft = d.copy(meal = meal, status = Status.Ready)
        failedChange = false
    }

    fun discard() {
        draft = null
        open = false
    }

    /** Puts back a meal that was thrown away (Undo), unless another one has started since. */
    fun restore(d: Draft) {
        if (draft != null) return
        draft = d
        open = true
    }

    private fun finish(ctx: Context, id: Long, meal: Meal?, failed: String) {
        if (draft?.id != id) return
        if (meal == null) {
            Diag.log(ctx, "Meal: couldn't be worked out (${draft?.status?.let { (it as? Status.Working)?.en } ?: "?"}, AI ${if (Ai.usable) Ai.name else "not ready"})")
            land(id, Draft(id, Status.Failed(failed)))
            if (!open || !visible) Alerts.postMealFailed(ctx)
            return
        }
        val withUsual = MealAi.applyFixes(MealAi.applyUsual(meal, usual(ctx)), Prefs(ctx).carbFixes)
        land(id, Draft(id, Status.Ready, withUsual, forMeal = draft?.forMeal, started = draft?.started ?: System.currentTimeMillis()))
        // Worked out while the screen was closed: a notification to come back and check it.
        if (!open || !visible) Alerts.postMealReady(ctx, app.dropi.data.Grams.text(withUsual.carbs), withUsual.foods, null)
    }
}
