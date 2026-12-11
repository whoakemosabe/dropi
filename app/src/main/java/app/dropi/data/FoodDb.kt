package app.dropi.data

import android.content.Context
import java.util.Locale

/**
 * A large food list to search and pick from in "Add a food": USDA FoodData Central, SR Legacy
 * (public domain, CC0), about 7,300 foods with their numbers per 100 g and common portions
 * ("1 medium = 173 g"). Built from the USDA files by tools/build_foods.py.
 *
 * Only ever used when the person picks a food from it. It never fills a food in by itself, so
 * My foods, Dropi's basics, answers kept from before and the AI work exactly as they did.
 */
object FoodDb {
    /** One food: its USDA name, the five numbers per 100 g (carbs net of fibre), and portions. */
    data class Food(
        val name: String,
        val carbs: Double,
        val sugars: Double?,
        val fibre: Double?,
        val protein: Double?,
        val fat: Double?,
        /** "1 medium" to 173 (grams), most common first. */
        val portions: List<Pair<String, Int>>,
    ) {
        /** Lowercase words of the name, without the plural "s", for matching. */
        internal val words: List<String> = tokens(name)

        /** The food as a meal item at 100 g (amounts in grams scale from it), named as the person typed it. */
        fun item(named: String): MealItem = MealItem(
            name = named, portion = "100 g", carbs = Grams.round(carbs),
            sugars = sugars?.let { Grams.round(it) }, fibre = fibre?.let { Grams.round(it) },
            protein = protein?.let { Grams.round(it) }, fat = fat?.let { Grams.round(it) },
        )
    }

    @Volatile private var foods: List<Food>? = null

    /** The list, read from the app once (a few hundred milliseconds; call it off the main thread). */
    fun load(context: Context): List<Food> {
        foods?.let { return it }
        val read = try {
            context.assets.open("foods/usda.tsv").bufferedReader(Charsets.UTF_8).use { parse(it.readText()) }
        } catch (e: Exception) { emptyList() }
        foods = read
        return read
    }

    fun parse(text: String): List<Food> = text.lineSequence().mapNotNull { line ->
        if (line.isBlank() || line.startsWith("#")) return@mapNotNull null
        val f = line.split('\t')
        if (f.size < 6) return@mapNotNull null
        val carbs = f[1].toDoubleOrNull() ?: return@mapNotNull null
        val portions = f.getOrNull(6).orEmpty().split('|').mapNotNull { p ->
            val i = p.lastIndexOf('=')
            if (i <= 0) null else p.substring(i + 1).toIntOrNull()?.takeIf { it > 0 }?.let { p.substring(0, i) to it }
        }
        Food(f[0], carbs, f[2].toDoubleOrNull(), f[3].toDoubleOrNull(), f[4].toDoubleOrNull(), f[5].toDoubleOrNull(), portions)
    }.toList()

    private val split = Regex("[^\\p{L}\\p{N}]+")
    private fun tokens(s: String): List<String> =
        s.lowercase(Locale.ROOT).split(split).filter { it.isNotEmpty() }.map(::stem)

    /** "potatoes" → "potato", "berries" → "berry", "eggs" → "egg"; short words are left alone. */
    private fun stem(w: String): String = when {
        w.length > 4 && w.endsWith("ies") -> w.dropLast(3) + "y"
        w.length > 4 && (w.endsWith("oes") || w.endsWith("ches") || w.endsWith("shes")) -> w.dropLast(2)
        w.length > 3 && w.endsWith("s") && !w.endsWith("ss") -> w.dropLast(1)
        else -> w
    }

    /** Words that don't name a food: "mac and cheese" searches mac + cheese. */
    private val stop = setOf("and", "with", "or", "of", "in", "the", "a", "an", "n", "og", "með")
    /** Everyday forms, preferred a little: "Bananas, raw" before "Bananas, dehydrated". */
    private val plain = setOf("raw", "cooked", "boiled", "baked", "roasted", "plain", "whole", "fresh", "steamed", "prepared")
    /** Words that make a food less likely the one meant when they weren't typed: flour, powder, frozen… */
    private val odd = setOf(
        "flour", "powder", "dehydrated", "dried", "mix", "unprepared", "frozen", "canned", "bran", "crude", "pastry",
        "flavored", "concentrate", "dry", "fortified", "imitation", "substitute", "salad", "soup", "sauce", "chip",
        "cracker", "noodle", "juice", "oil", "babyfood", "formula", "pudding", "pie", "bar", "stuffing", "loaf",
        "entree", "restaurant", "dough", "refrigerated", "skin", "microwave", "microwaved", "commercial",
    )
    private val brand = Regex("\\b[A-Z]{3,}\\b")

    /**
     * Foods whose name has every word typed (a word may be the start of one): "mac chee" finds
     * "Macaroni and cheese". An Icelandic name is searched by its English food too ("kartöflur"
     * → potato). Simple, common foods first: the typed word leading the name, everyday forms,
     * fewer extra words, brand names last.
     */
    fun search(all: List<Food>, query: String, limit: Int = 5): List<Food> {
        if (query.trim().length < 2) return emptyList()
        val q = tokens(query).filter { it !in stop }
        if (q.isEmpty()) return emptyList()
        val en = FoodNames.english(query)?.let(::tokens)?.filter { it !in stop }?.takeIf { it.isNotEmpty() && it != q }
        fun score(f: Food, q: List<String>): Int? {
            var s = 0
            val used = HashSet<Int>()
            for (w in q) {
                var at = f.words.indexOf(w)
                if (at < 0) {
                    at = f.words.indexOfFirst { it.startsWith(w) }
                    if (at < 0) return null
                    s += 8
                }
                used += at
                if (at > 0) s += 6 + at
            }
            val rest = f.words.filterIndexed { i, _ -> i !in used }
            s += rest.size + 4 * rest.count { it in odd }
            if (rest.any { it in plain }) s -= 2
            if (brand.containsMatchIn(f.name)) s += 25
            return s
        }
        fun find(q: List<String>) = all.asSequence()
            .mapNotNull { f -> score(f, q)?.let { f to it } }
            .sortedWith(compareBy<Pair<Food, Int>> { it.second }.thenBy { it.first.name.length })
            .take(limit).map { it.first }.toList()
        // The words as typed first; the English food only when they find nothing ("kartöflur").
        return find(q).ifEmpty { en?.let(::find).orEmpty() }
    }
}
