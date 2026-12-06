package app.daily.core.tasks

import kotlin.random.Random

enum class Difficulty { EASY, MEDIUM, HARD }

/** [text] is what the user sees; it uses × and − so it reads like school arithmetic. */
data class MathProblem(val text: String, val answer: Int)

class MathTaskGenerator(private val random: Random = Random.Default) {

    fun next(difficulty: Difficulty): MathProblem = when (difficulty) {
        Difficulty.EASY -> sumOrDifference(10..99)
        Difficulty.MEDIUM -> if (random.nextBoolean()) productPlus() else sumOrDifference(100..999)
        Difficulty.HARD -> twoProducts()
    }

    private fun sumOrDifference(range: IntRange): MathProblem {
        val a = range.random(random)
        val b = range.random(random)
        if (random.nextBoolean()) return MathProblem("$a + $b", a + b)
        val high = maxOf(a, b)
        val low = minOf(a, b)
        return MathProblem("$high − $low", high - low)
    }

    private fun productPlus(): MathProblem {
        val a = (3..9).random(random)
        val b = (11..19).random(random)
        val c = (10..99).random(random)
        return MathProblem("$a × $b + $c", a * b + c)
    }

    private fun twoProducts(): MathProblem {
        val a = (12..19).random(random)
        val b = (12..19).random(random)
        val c = (3..9).random(random)
        val d = (11..15).random(random)
        if (random.nextBoolean()) return MathProblem("$a × $b + $c × $d", a * b + c * d)
        // a × b is at least 144 and c × d at most 135, so the difference is never negative.
        return MathProblem("$a × $b − $c × $d", a * b - c * d)
    }
}
