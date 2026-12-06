package app.daily.core.tasks

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MathTaskGeneratorTest {

    /** Evaluates "a × b − c × d" style text independently of the generator: products first, then sums. */
    private fun evaluate(text: String): Int {
        val tokens = text.split(" ")
        var total = 0
        var sign = 1
        var product = 1
        for (token in tokens) {
            when (token) {
                "+", "−" -> {
                    total += sign * product
                    product = 1
                    sign = if (token == "+") 1 else -1
                }
                "×" -> Unit
                else -> product *= token.toInt()
            }
        }
        return total + sign * product
    }

    @Test
    fun `stated answer matches the text for every difficulty`() {
        val generator = MathTaskGenerator(Random(42))
        for (difficulty in Difficulty.entries) {
            repeat(2_000) {
                val problem = generator.next(difficulty)
                assertEquals(evaluate(problem.text), problem.answer, "wrong answer for '${problem.text}'")
            }
        }
    }

    @Test
    fun `answers are never negative`() {
        val generator = MathTaskGenerator(Random(7))
        for (difficulty in Difficulty.entries) {
            repeat(2_000) {
                val problem = generator.next(difficulty)
                assertTrue(problem.answer >= 0, "negative answer for '${problem.text}'")
            }
        }
    }

    @Test
    fun `harder levels need multiplication`() {
        val generator = MathTaskGenerator(Random(1))
        repeat(200) { assertTrue("×" !in generator.next(Difficulty.EASY).text) }
        repeat(200) { assertTrue("×" in generator.next(Difficulty.HARD).text) }
    }

    @Test
    fun `same seed gives the same problems`() {
        val first = MathTaskGenerator(Random(99))
        val second = MathTaskGenerator(Random(99))
        repeat(50) { assertEquals(first.next(Difficulty.MEDIUM), second.next(Difficulty.MEDIUM)) }
    }
}
