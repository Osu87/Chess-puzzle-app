package io.github.osu87.chesspuzzles.core.picker

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PuzzlePickerTest {

    private class FakePuzzle(val id: String, val rating: Int, val tags: Set<String> = emptySet())

    /** A puzzle database in memory that also records what the picker asked for. */
    private class FakeSource(private val puzzles: List<FakePuzzle>, seed: Int = 1) : PuzzleSource {
        private val random = Random(seed)
        val sampleRequests = ArrayList<IntRange>()
        val sampleLimits = ArrayList<Int>()
        val listRequests = ArrayList<IntRange>()
        var idsListed = 0

        private val byId = puzzles.associateBy { it.id }

        fun rating(id: String): Int = byId.getValue(id).rating
        fun tags(id: String): Set<String> = byId.getValue(id).tags

        private fun matching(ratings: IntRange, tag: String?) =
            puzzles.filter { it.rating in ratings && (tag == null || tag in it.tags) }

        override fun ratingBounds(tag: String?): IntRange? {
            val ratings = puzzles.filter { tag == null || tag in it.tags }.map { it.rating }
            return if (ratings.isEmpty()) null else ratings.min()..ratings.max()
        }

        override fun randomIds(ratings: IntRange, tag: String?, limit: Int): List<String> {
            assertTrue(!ratings.isEmpty(), "the picker asked for an empty range")
            sampleRequests.add(ratings)
            sampleLimits.add(limit)
            return matching(ratings, tag).shuffled(random).take(limit).map { it.id }
        }

        override fun allIds(ratings: IntRange, tag: String?): List<String> {
            assertTrue(!ratings.isEmpty(), "the picker asked for an empty range")
            listRequests.add(ratings)
            return matching(ratings, tag).map { it.id }.also { idsListed += it.size }
        }
    }

    /** [count] puzzles with ratings spread evenly at random over [ratings]. */
    private fun randomPuzzles(count: Int, ratings: IntRange, seed: Int = 99, tags: (Int) -> Set<String> = { emptySet() }) =
        Random(seed).let { random ->
            List(count) { FakePuzzle("p$it", random.nextInt(ratings.first, ratings.last + 1), tags(it)) }
        }

    /** How many times the range around [rating] had to widen before it reached [puzzleRating]. */
    private fun widenings(puzzleRating: Int, rating: Int): Int = maxOf(0, (abs(puzzleRating - rating) - 100 + 99) / 100)

    @Test
    fun `no puzzle is ever repeated and picked puzzles stay within 100 of the rating`() {
        val source = FakeSource(randomPuzzles(20_000, 400..3300))
        val picker = PuzzlePicker(source, Random(5))
        val seen = HashSet<String>()

        repeat(1000) {
            val id = assertNotNull(picker.pickNear(1500.0, seen))
            assertTrue(seen.add(id), "puzzle $id was picked twice")
            assertTrue(source.rating(id) in 1400..1600, "puzzle $id is rated ${source.rating(id)}")
        }
    }

    @Test
    fun `picks follow the rating as it changes`() {
        val source = FakeSource(randomPuzzles(20_000, 400..3300))
        val picker = PuzzlePicker(source, Random(6))
        val seen = HashSet<String>()
        val random = Random(60)
        var rating = 1500.0

        repeat(800) {
            val id = assertNotNull(picker.pickNear(rating, seen))
            assertTrue(seen.add(id), "puzzle $id was picked twice")
            assertTrue(abs(source.rating(id) - rating) <= 100.5, "puzzle rated ${source.rating(id)} for rating $rating")
            rating += random.nextDouble(-12.0, 14.0)
        }
    }

    @Test
    fun `a normal pick asks for one small sample and reads no list`() {
        val source = FakeSource(randomPuzzles(20_000, 400..3300))
        val picker = PuzzlePicker(source, Random(7))

        assertNotNull(picker.pickNear(1500.0, seen = emptySet()))

        assertEquals(listOf(1400..1600), source.sampleRequests)
        assertEquals(listOf(PuzzlePicker.SAMPLE_SIZE), source.sampleLimits)
        assertEquals(emptyList(), source.listRequests)
    }

    @Test
    fun `every puzzle is picked exactly once, the nearest ranges first`() {
        val puzzles = randomPuzzles(600, 800..2200)
        val source = FakeSource(puzzles)
        val picker = PuzzlePicker(source, Random(8))
        val seen = LinkedHashSet<String>()

        while (true) {
            val id = picker.pickNear(1500.0, seen) ?: break
            assertTrue(seen.add(id), "puzzle $id was picked twice")
        }

        assertEquals(puzzles.map { it.id }.toSet(), seen)
        // The range may only widen once everything inside it has been picked, so the number of
        // widenings a pick needed can never go down again.
        val steps = seen.map { widenings(source.rating(it), 1500) }
        assertEquals(steps.sorted(), steps)
        assertNull(picker.pickNear(1500.0, seen))
    }

    @Test
    fun `the range widens only when it is used up, whatever the random numbers`() {
        val puzzles = listOf(
            FakePuzzle("near1", 1450),
            FakePuzzle("near2", 1600),
            FakePuzzle("wider1", 1300),
            FakePuzzle("wider2", 1601),
            FakePuzzle("far", 1900),
        )

        for (seed in 1..50) {
            val picker = PuzzlePicker(FakeSource(puzzles, seed), Random(seed))
            val seen = LinkedHashSet<String>()
            while (true) seen.add(picker.pickNear(1500.0, seen) ?: break)

            val order = seen.toList()
            assertEquals(setOf("near1", "near2"), order.take(2).toSet(), "seed $seed: $order")
            assertEquals(setOf("wider1", "wider2"), order.subList(2, 4).toSet(), "seed $seed: $order")
            assertEquals("far", order[4], "seed $seed: $order")
        }
    }

    @Test
    fun `the last unseen puzzle in a crowded range is found before the range widens`() {
        val crowd = List(500) { FakePuzzle("seen$it", 1400 + it % 201) }
        val puzzles = crowd + FakePuzzle("last", 1555) + List(300) { FakePuzzle("outside$it", 1650 + it) }
        val seen = crowd.map { it.id }.toSet()

        for (seed in 1..30) {
            val source = FakeSource(puzzles, seed)
            val picker = PuzzlePicker(source, Random(seed), sampleSize = 8)

            assertEquals("last", picker.pickNear(1500.0, seen), "seed $seed")
            assertTrue(source.sampleRequests.all { it == 1400..1600 }, "seed $seed widened: ${source.sampleRequests}")
        }
    }

    @Test
    fun `a used-up range is read once and after that only the new strips are`() {
        val puzzles = randomPuzzles(3000, 1000..2000) + FakePuzzle("lowest", 1000) + FakePuzzle("highest", 2000)
        val source = FakeSource(puzzles)
        val picker = PuzzlePicker(source, Random(9))
        val everything = puzzles.map { it.id }.toSet()

        assertNull(picker.pickNear(1500.0, everything))

        assertEquals(
            listOf(1400..1600, 1300..1399, 1601..1700, 1200..1299, 1701..1800, 1100..1199, 1801..1900, 1000..1099, 1901..2000),
            source.listRequests,
        )
        assertEquals(puzzles.size, source.idsListed, "each id should be read exactly once")
    }

    @Test
    fun `nothing is left only when every puzzle has been seen`() {
        val puzzles = randomPuzzles(200, 400..3300)
        val picker = PuzzlePicker(FakeSource(puzzles), Random(10))
        val allButOne = puzzles.drop(1).map { it.id }.toSet()

        // The one unseen puzzle is found from any rating, however far away it is.
        for (rating in listOf(-5000.0, 0.0, 400.0, 1500.0, 3300.0, 9999.0, 1e12)) {
            assertEquals(puzzles.first().id, picker.pickNear(rating, allButOne), "from rating $rating")
        }
        assertNull(picker.pickNear(1500.0, allButOne + puzzles.first().id))
    }

    @Test
    fun `an empty database has nothing to pick`() {
        val picker = PuzzlePicker(FakeSource(emptyList()))

        assertNull(picker.pickNear(1500.0, emptySet()))
        assertNull(picker.pickInRange(1400..1600, emptySet()))
    }

    @Test
    fun `with a tag only puzzles with that tag are picked, near the rating`() {
        val puzzles = randomPuzzles(20_000, 400..3300) { index ->
            when (index % 4) {
                0 -> setOf("fork")
                1 -> setOf("fork", "pin")
                2 -> setOf("pin", "Sicilian_Defense", "Sicilian_Defense_Najdorf_Variation")
                else -> emptySet()
            }
        }
        val source = FakeSource(puzzles)
        val picker = PuzzlePicker(source, Random(11))
        val seen = HashSet<String>()

        repeat(300) {
            val id = assertNotNull(picker.pickNear(1800.0, seen, tag = "fork"))
            assertTrue(seen.add(id), "puzzle $id was picked twice")
            assertTrue("fork" in source.tags(id), "puzzle $id has no fork tag")
            assertTrue(source.rating(id) in 1700..1900, "puzzle $id is rated ${source.rating(id)}")
        }
        val opening = assertNotNull(picker.pickNear(1800.0, seen, tag = "Sicilian_Defense_Najdorf_Variation"))
        assertTrue("Sicilian_Defense_Najdorf_Variation" in source.tags(opening))
    }

    @Test
    fun `a tag with a single puzzle gives that puzzle once, however far its rating is`() {
        val puzzles = randomPuzzles(5000, 1300..1700) + FakePuzzle("only", 2750, setOf("Amar_Opening"))
        val source = FakeSource(puzzles)
        val picker = PuzzlePicker(source, Random(12))

        assertEquals("only", picker.pickNear(1500.0, emptySet(), tag = "Amar_Opening"))
        assertEquals(1, source.sampleRequests.size, "the empty ratings in between should be skipped in one go")
        assertNull(picker.pickNear(1500.0, setOf("only"), tag = "Amar_Opening"))
    }

    @Test
    fun `a tag the database does not have gives nothing`() {
        val picker = PuzzlePicker(FakeSource(randomPuzzles(100, 1400..1600) { setOf("fork") }))

        assertNull(picker.pickNear(1500.0, emptySet(), tag = "noSuchTheme"))
    }

    @Test
    fun `a tag is used up on its own, not together with the other puzzles`() {
        val forks = List(5) { FakePuzzle("fork$it", 1480 + 10 * it, setOf("fork")) }
        val source = FakeSource(randomPuzzles(2000, 1400..1600) + forks)
        val picker = PuzzlePicker(source, Random(13))
        val seen = HashSet<String>()

        repeat(5) { assertTrue(seen.add(assertNotNull(picker.pickNear(1500.0, seen, tag = "fork")))) }

        assertEquals(forks.map { it.id }.toSet(), seen)
        assertNull(picker.pickNear(1500.0, seen, tag = "fork"))
        assertNotNull(picker.pickNear(1500.0, seen))
    }

    @Test
    fun `a fixed range gives puzzles from that range`() {
        val source = FakeSource(randomPuzzles(20_000, 400..3300))
        val picker = PuzzlePicker(source, Random(14))
        val seen = HashSet<String>()

        repeat(300) {
            val id = assertNotNull(picker.pickInRange(1400..1600, seen))
            assertTrue(seen.add(id), "puzzle $id was picked twice")
            assertTrue(source.rating(id) in 1400..1600, "puzzle $id is rated ${source.rating(id)}")
        }
    }

    @Test
    fun `a fixed range that is used up widens by 100 on each side`() {
        val puzzles = listOf(
            FakePuzzle("in1", 1400),
            FakePuzzle("in2", 1600),
            FakePuzzle("below", 1300),
            FakePuzzle("above", 1700),
            FakePuzzle("far", 1701),
        )
        val picker = PuzzlePicker(FakeSource(puzzles), Random(15))
        val seen = LinkedHashSet<String>()

        while (true) seen.add(picker.pickInRange(1400..1600, seen) ?: break)

        val order = seen.toList()
        assertEquals(setOf("in1", "in2"), order.take(2).toSet())
        assertEquals(setOf("below", "above"), order.subList(2, 4).toSet())
        assertEquals("far", order[4])
    }

    @Test
    fun `a rating beyond every puzzle starts with the puzzles nearest to it`() {
        val puzzles = randomPuzzles(5000, 400..3300) + FakePuzzle("lowest", 400) + FakePuzzle("highest", 3300)
        val source = FakeSource(puzzles)
        val picker = PuzzlePicker(source, Random(16))

        val high = assertNotNull(picker.pickNear(5000.0, emptySet()))
        val low = assertNotNull(picker.pickNear(-250.0, emptySet()))

        // From 5000 the range 4900..5100 widens 16 times before its lower end reaches 3300.
        // From -250 the range -350..-150 widens 6 times and then goes up to 450.
        assertEquals(3300, source.rating(high))
        assertTrue(source.rating(low) in 400..450, "picked a puzzle rated ${source.rating(low)}")
        assertEquals(listOf(3300..3300, 400..450), source.sampleRequests)
    }

    @Test
    fun `the player's rating is rounded to a whole number first`() {
        val puzzles = listOf(FakePuzzle("at1400", 1400), FakePuzzle("at1601", 1601))

        for (seed in 1..10) {
            val picker = PuzzlePicker(FakeSource(puzzles, seed), Random(seed))
            assertEquals("at1400", picker.pickNear(1500.4, emptySet())) // 1500: 1400..1600
            assertEquals("at1601", picker.pickNear(1500.6, emptySet())) // 1501: 1401..1601
        }
    }

    @Test
    fun `the same random seed gives the same picks and another seed gives others`() {
        val puzzles = randomPuzzles(20_000, 400..3300)

        fun picks(pickerSeed: Int): List<String> {
            val picker = PuzzlePicker(FakeSource(puzzles, seed = 3), Random(pickerSeed))
            val seen = LinkedHashSet<String>()
            repeat(50) { seen.add(assertNotNull(picker.pickNear(1500.0, seen))) }
            return seen.toList()
        }

        assertEquals(picks(pickerSeed = 1), picks(pickerSeed = 1))
        assertNotEquals(picks(pickerSeed = 1), picks(pickerSeed = 2))
    }

    @Test
    fun `picks are spread over the whole range`() {
        // 201 puzzles, one at each rating from 1400 to 1600.
        val source = FakeSource(List(201) { FakePuzzle("r${1400 + it}", 1400 + it) })
        val picker = PuzzlePicker(source, Random(17))
        val timesPicked = HashMap<String, Int>()

        repeat(20_100) {
            val id = assertNotNull(picker.pickNear(1500.0, emptySet()))
            timesPicked[id] = (timesPicked[id] ?: 0) + 1
        }

        // 100 picks per puzzle on average.
        assertEquals(201, timesPicked.size, "some puzzle was never picked")
        assertTrue(timesPicked.values.all { it in 50..150 }, "uneven: ${timesPicked.values.sorted()}")
    }

    @Test
    fun `settings and input that make no sense are refused`() {
        val source = FakeSource(emptyList())

        assertFailsWith<IllegalArgumentException> { PuzzlePicker(source, widenStep = 0) }
        assertFailsWith<IllegalArgumentException> { PuzzlePicker(source, sampleSize = 0) }
        assertFailsWith<IllegalArgumentException> { PuzzlePicker(source, ratingWindow = -1) }
        assertFailsWith<IllegalArgumentException> { PuzzlePicker(source).pickNear(Double.NaN, emptySet()) }
        assertFailsWith<IllegalArgumentException> { PuzzlePicker(source).pickInRange(IntRange.EMPTY, emptySet()) }
    }
}
