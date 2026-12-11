package app.dropi

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import app.dropi.data.GlucoseUnit
import app.dropi.data.OneOff
import app.dropi.data.Schedule
import app.dropi.data.Slot
import app.dropi.data.A1c
import app.dropi.data.LabA1c
import app.dropi.data.Targets

/** Settings and small bits of state. Readings live in the database, not here. */
class Prefs(context: Context) {
    private val p: SharedPreferences = context.applicationContext.getSharedPreferences("dropi", Context.MODE_PRIVATE)

    /** Readings are always stored in mmol/L; this is only how they're shown and typed. */
    var unit: GlucoseUnit
        get() = GlucoseUnit.fromKey(p.getString("unit", GlucoseUnit.MMOL.key))
        set(v) = p.edit { putString("unit", v.key) }

    /** "system", "dark", "light", "dracula" or "jol". */
    var theme: String
        get() = p.getString("theme", "system") ?: "system"
        set(v) = p.edit { putString("theme", v) }

    /** Jól theme extras, each on until turned off. */
    var jolSnow: Boolean
        get() = p.getBoolean("jol_snow", true)
        set(v) = p.edit { putBoolean("jol_snow", v) }
    var jolLad: Boolean
        get() = p.getBoolean("jol_lad", true)
        set(v) = p.edit { putBoolean("jol_lad", v) }
    var jolCandles: Boolean
        get() = p.getBoolean("jol_candles", true)
        set(v) = p.edit { putBoolean("jol_candles", v) }
    var jolTrees: Boolean
        get() = p.getBoolean("jol_trees", true)
        set(v) = p.edit { putBoolean("jol_trees", v) }

    /** The home screen icon: "classic", "flake", "hat", "tree" or "cane". */
    var appIcon: String
        get() = p.getString("app_icon", "classic") ?: "classic"
        set(v) = p.edit { putString("app_icon", v) }

    /** The first-run welcome (units and every permission) has been through. */
    var onboarded: Boolean
        get() = p.getBoolean("onboarded", false)
        set(v) = p.edit { putBoolean("onboarded", v) }

    var haptics: Boolean
        get() = p.getBoolean("haptics", true)
        set(v) = p.edit { putBoolean("haptics", v) }

    // ---- Targets (set with the care team; ADA defaults) ----

    var targets: Targets
        get() {
            val d = Targets()
            return Targets(
                beforeLow = p.getFloat("t_before_low", d.beforeLow.toFloat()).toDouble(),
                beforeHigh = p.getFloat("t_before_high", d.beforeHigh.toFloat()).toDouble(),
                afterHigh = p.getFloat("t_after_high", d.afterHigh.toFloat()).toDouble(),
            ).safe()
        }
        set(v) = p.edit {
            val t = v.safe()
            putFloat("t_before_low", t.beforeLow.toFloat())
            putFloat("t_before_high", t.beforeHigh.toFloat())
            putFloat("t_after_high", t.afterHigh.toFloat())
        }

    /** Lab A1C results, oldest first. */
    var labA1c: List<LabA1c>
        get() = A1c.fromJson(p.getString("lab_a1c", null))
        set(v) = p.edit { putString("lab_a1c", A1c.toJson(v.sortedBy { it.date }.takeLast(60))) }

    // ---- Planned checks and reminders ----

    /** The daily check times; the four defaults until they're edited. */
    var slots: List<Slot>
        get() = Schedule.slotsFromJson(p.getString("slots", null)) ?: Schedule.defaults()
        set(v) = p.edit { putString("slots", Schedule.slotsToJson(v)) }

    /** Notifications at the check times (off until switched on, which asks for permission). */
    var remindersOn: Boolean
        get() = p.getBoolean("reminders_on", false)
        set(v) = p.edit { putBoolean("reminders_on", v) }

    /** After a before-meal reading, a reminder for the after-meal check. */
    var afterMealOn: Boolean
        get() = p.getBoolean("after_meal_on", true)
        set(v) = p.edit { putBoolean("after_meal_on", v) }

    /** Minutes from the before-meal reading to the after-meal check (ADA: 1–2 h after starting). */
    var afterMealMinutes: Int
        get() = p.getInt("after_meal_minutes", 120)
        set(v) = p.edit { putInt("after_meal_minutes", v) }

    /** A try-it week: what's being tried ("walk", "veg_first"…) and since when; empty when none. */
    var experiment: String
        get() = p.getString("experiment", "") ?: ""
        set(v) = p.edit { putString("experiment", v) }
    var experimentStart: Long
        get() = p.getLong("experiment_start", 0L)
        set(v) = p.edit { putLong("experiment_start", v) }

    /** Read steps and sleep from Health Connect for learnt patterns. */
    var activityOn: Boolean
        get() = p.getBoolean("activity_on", false)
        set(v) = p.edit { putBoolean("activity_on", v) }

    /** The peak time learnt from the sensor (minutes), or -1 while there isn't one. */
    var learntPeak: Int
        get() = p.getInt("learnt_peak", -1)
        set(v) = p.edit { putInt("learnt_peak", v) }

    /** After-eating checks follow the learnt peak time (on unless the person chose their set time). */
    var checkAtPeak: Boolean
        get() = p.getBoolean("check_at_peak", true)
        set(v) = p.edit { putBoolean("check_at_peak", v) }

    var oneOffs: List<OneOff>
        get() = Schedule.oneOffsFromJson(p.getString("one_offs", null))
        set(v) = p.edit { putString("one_offs", Schedule.oneOffsToJson(v.sortedBy { it.at }.takeLast(20))) }

    /** A Sunday-evening summary of the week. */
    var recapOn: Boolean
        get() = p.getBoolean("recap_on", true)
        set(v) = p.edit { putBoolean("recap_on", v) }

    /** The week (its Monday, "2026-10-19") the last recap was posted for. */
    var recapSentFor: String
        get() = p.getString("recap_sent_for", "") ?: ""
        set(v) = p.edit { putString("recap_sent_for", v) }

    /** Slot reminders already posted ("slotId@2026-10-23"), so each fires once a day. */
    var notifiedSlots: Set<String>
        get() = p.getStringSet("notified_slots", emptySet()) ?: emptySet()
        set(v) = p.edit { putStringSet("notified_slots", v.toSortedSet().toList().takeLast(40).toSet()) }

    // ---- Health Connect ----

    /** Two-way blood glucose sync with Health Connect (asks for permission when switched on). */
    var healthSync: Boolean
        get() = p.getBoolean("health_sync", false)
        set(v) = p.edit { putBoolean("health_sync", v) }

    var lastHealthSync: Long
        get() = p.getLong("last_health_sync", 0L)
        set(v) = p.edit { putLong("last_health_sync", v) }

    /** Imported readings deleted in Dropi, so a sync doesn't bring them back. */
    var ignoredSources: Set<String>
        get() = p.getStringSet("ignored_sources", emptySet()) ?: emptySet()
        set(v) = p.edit { putStringSet("ignored_sources", v.toSortedSet().toList().takeLast(2000).toSet()) }

    // ---- Live sensor (CGM) ----

    /** Live mode: sensor values from xDrip+, Juggluco or Health Connect drive the home screen. */
    var liveOn: Boolean
        get() = p.getBoolean("live_on", false)
        set(v) = p.edit { putBoolean("live_on", v) }

    /** The ongoing notification with the latest value and arrow (a Live Update on Android 16). */
    var liveNotify: Boolean
        get() = p.getBoolean("live_notify", true)
        set(v) = p.edit { putBoolean("live_notify", v) }

    /** A heads-up when the sensor trend points under 3.9 within 20 minutes. */
    var headsUpOn: Boolean
        get() = p.getBoolean("heads_up_on", true)
        set(v) = p.edit { putBoolean("heads_up_on", v) }

    var lastHeadsAt: Long
        get() = p.getLong("last_heads_at", 0L)
        set(v) = p.edit { putLong("last_heads_at", v) }

    var lastHeadsKind: String
        get() = p.getString("last_heads_kind", "") ?: ""
        set(v) = p.edit { putString("last_heads_kind", v) }

    // ---- Updates (same keys and meaning as F1 Pro) ----

    /** The newest version GitHub has, when it's newer than this one; "" when up to date. */
    var availableVersion: String
        get() = p.getString("available_version", "") ?: ""
        set(v) = p.edit { putString("available_version", v) }

    /** That version's highlights, one per line. */
    var availableNotes: String
        get() = p.getString("available_notes", "") ?: ""
        set(v) = p.edit { putString("available_notes", v) }

    /** How many releases it is ahead of this one. */
    var availableBehind: Int
        get() = p.getInt("available_behind", 1)
        set(v) = p.edit { putInt("available_behind", v) }

    var lastUpdateCheck: Long
        get() = p.getLong("last_update_check", 0L)
        set(v) = p.edit { putLong("last_update_check", v) }

    /** The version a notification was already posted for (one per version). */
    var notifiedVersion: String
        get() = p.getString("notified_version", "") ?: ""
        set(v) = p.edit { putString("notified_version", v) }

    // ---- Meals ----

    /**
     * How the person corrects the on-device AI's carb guesses, per food (see [app.dropi.data.Foods.key]):
     * the last five "what I typed ÷ what it guessed" ratios. Two or more, and future guesses for
     * that food are scaled by their middle value.
     */
    var carbFixes: Map<String, List<Double>>
        get() = try {
            val o = org.json.JSONObject(p.getString("carb_fixes", null) ?: "{}")
            o.keys().asSequence().associateWith { k ->
                val a = o.getJSONArray(k)
                (0 until a.length()).map { a.getDouble(it) }
            }
        } catch (e: Exception) { emptyMap() }
        set(v) = p.edit {
            val o = org.json.JSONObject()
            v.entries.take(200).forEach { (k, rs) -> o.put(k, org.json.JSONArray(rs.takeLast(5))) }
            putString("carb_fixes", o.toString())
        }

    /** The person's own amounts per food (food → portion and carbs), used before any guess. */
    var usualFoods: Map<String, app.dropi.data.Usual>
        get() = try {
            val o = org.json.JSONObject(p.getString("usual_foods", null) ?: "{}")
            o.keys().asSequence().associateWith { k ->
                val u = o.getJSONObject(k)
                fun n(k: String) = if (u.has(k)) u.optDouble(k).takeIf { !it.isNaN() } else null
                app.dropi.data.Usual(u.optString("portion", "1 portion"), u.optDouble("carbs", 0.0), n("sugars"), n("protein"), n("fat"), n("fibre"))
            }
        } catch (e: Exception) { emptyMap() }
        set(v) = p.edit {
            val o = org.json.JSONObject()
            v.entries.take(300).forEach { (k, u) ->
                o.put(k, org.json.JSONObject().put("portion", u.portion).put("carbs", u.carbs).apply {
                    u.sugars?.let { put("sugars", it) }
                    u.protein?.let { put("protein", it) }
                    u.fat?.let { put("fat", it) }
                    u.fibre?.let { put("fibre", it) }
                })
            }
            putString("usual_foods", o.toString())
        }

    /** The meal a packet is being scanned into, kept while the camera is open (Android may close Dropi then). */
    var packetMeal: String?
        get() = p.getString("packet_meal", null)
        set(v) = p.edit { if (v == null) remove("packet_meal") else putString("packet_meal", v) }

    /** Whole meals the person saved by name ("My breakfast" → its foods), newest last, at most 50. */
    var savedMeals: Map<String, app.dropi.data.Meal>
        get() = try {
            val o = org.json.JSONObject(p.getString("saved_meals", null) ?: "{}")
            val out = LinkedHashMap<String, app.dropi.data.Meal>()
            o.keys().forEach { k -> app.dropi.data.Meal.fromJson(o.getString(k))?.takeIf { it.items.isNotEmpty() }?.let { out[k] = it } }
            out
        } catch (e: Exception) { emptyMap() }
        set(v) = p.edit {
            val o = org.json.JSONObject()
            v.entries.toList().takeLast(50).forEach { (k, m) -> o.put(k, m.toJson()) }
            putString("saved_meals", o.toString())
        }

    /** Foods the on-device AI worked out ("name|amount" → its numbers), newest last, at most 400. */
    var foodCache: Map<String, app.dropi.data.MealItem>
        get() = try {
            val o = org.json.JSONObject(p.getString("food_cache", null) ?: "{}")
            val out = LinkedHashMap<String, app.dropi.data.MealItem>()
            o.keys().forEach { k -> app.dropi.data.Meal.fromJson(o.getString(k))?.items?.firstOrNull()?.let { out[k] = it } }
            out
        } catch (e: Exception) { emptyMap() }
        set(v) = p.edit {
            val o = org.json.JSONObject()
            v.entries.toList().takeLast(400).forEach { (k, item) -> o.put(k, app.dropi.data.Meal(listOf(item)).toJson()) }
            putString("food_cache", o.toString())
        }

    /** "Move bedtime to 23:10?" suggestions already turned down ("slotId@minute"). */
    var dismissedMoves: Set<String>
        get() = p.getStringSet("dismissed_moves", emptySet()) ?: emptySet()
        set(v) = p.edit { putStringSet("dismissed_moves", v.toList().takeLast(50).toSet()) }

    // ---- Backup ----

    /** When a backup file was last written (epoch ms); 0 = never. */
    var lastBackup: Long
        get() = p.getLong("last_backup", 0L)
        set(v) = p.edit { putLong("last_backup", v) }

    // ---- Developer (hidden; 7 taps on the version in Settings) ----

    var devUnlocked: Boolean
        get() = p.getBoolean("dev_unlocked", false)
        set(v) = p.edit { putBoolean("dev_unlocked", v) }

    /** Demo data on: the app shows the demo log (its own database file) instead of the real one. */
    var demo: Boolean
        get() = p.getBoolean("demo", false)
        set(v) = p.edit(commit = true) { putBoolean("demo", v) }
}
