package app.dropi

import app.dropi.data.FoodDb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FoodDbTest {
    private val all = FoodDb.parse(File("src/main/assets/foods/usda.tsv").readText())

    @Test
    fun loadsTheWholeList() {
        assertTrue(all.size > 7000)
        // Carbs are net, as on European labels: baked potato is 21.1 g by difference, 2.2 g fibre.
        val potato = all.first { it.name == "Potatoes, baked, flesh and skin, without salt" }
        assertEquals(18.9, potato.carbs, 0.05)
        assertTrue(potato.portions.any { it.first == "1 potato medium" && it.second == 173 })
    }

    @Test
    fun findsEverydayFoodsFirst() {
        assertEquals("Bananas, raw", FoodDb.search(all, "banana").first().name)
        assertEquals("Egg, whole, cooked, hard-boiled", FoodDb.search(all, "boiled egg").first().name)
        assertTrue(FoodDb.search(all, "mac and cheese").first().name.startsWith("Macaroni and"))
        assertTrue(FoodDb.search(all, "yogurt").first().name.startsWith("Yogurt, plain"))
        assertEquals(emptyList<FoodDb.Food>(), FoodDb.search(all, "x"))
    }

    @Test
    fun aPickIsPer100g() {
        val banana = FoodDb.search(all, "banana").first()
        val item = banana.item("banana")
        assertEquals("100 g", item.portion)
        assertNotNull(item.fibre)
        assertEquals("banana", item.name)
    }
}
