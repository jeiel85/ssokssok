package com.jeiel85.ssokssok.core

import kotlin.random.Random

/*
 * A meadow of nine burrows. For a minute animals look out of them, first one or two at a time and then more, each for a moment:
 * a squirrel wants an acorn, a rabbit a carrot. Who holds the right food and touches the animal in time has fed it.
 * The wrong food sends it back down at once. Nothing is lost by that but the chance: a round is counted in animals fed.
 *
 * Time is counted in ticks, TICKS to a second. Who comes out where and when is settled by the round's seed.
 */
const val TICKS = 20
const val ROUND = 60 * TICKS
const val HOLES = 9
const val SQUIRREL = 0
const val RABBIT = 1
val ANIMALS = listOf("다람쥐", "토끼")
val FOODS = listOf("도토리", "당근")
/** Ticks an animal takes to come up and to go down, and ticks a fed one stays up with its food. */
const val RISE = 3
const val FALL = 3
const val CHEER = 8
/** Ticks a burrow stays empty after someone went down into it, before another may come out of it. */
const val REST = 6
/** The tick at which the first one comes out, and how long before the end nobody comes out any more (so that whoever is up can still be fed). */
const val FIRST = 14
const val QUIET = 32

/** What a step brought, as flags that may come together. */
const val CAME = 1
const val WENT = 2
const val MISSED = 4
const val ENDED = 8

/** Ticks from one animal to the next, how long one stays up, and how many may be up at once, at a tick of the round: it gets livelier towards the end. */
fun gap(at: Int) = 20 - 11 * at.coerceIn(0, ROUND) / ROUND
fun stay(at: Int) = 52 - 24 * at.coerceIn(0, ROUND) / ROUND
fun most(at: Int) = (2 + 3 * at.coerceIn(0, ROUND) / ROUND).coerceAtMost(4)

enum class Did { NOTHING, FED, WRONG }

/** An animal out of its burrow: which kind, when it began to come up, and the tick at which it begins to go down. */
class Guest(val kind: Int, val born: Int, until: Int) {
    var until = until; internal set
    var fed = false; internal set
    var wrong = false; internal set
    /** The tick at which it is below again. */
    val gone get() = until + FALL
    /** How far out of the burrow it is at a time (in ticks, with fractions): 0 below, 1 all the way up. */
    fun out(time: Float) = minOf((time - born) / RISE, (gone - time) / FALL, 1f).coerceAtLeast(0f)
}

class Field(val seed: Int = Random.nextInt(1, 1_000_000)) {
    val holes = arrayOfNulls<Guest>(HOLES)
    var now = 0; private set
    var fed = 0; private set
    /** Animals that went back down hungry, and animals handed the wrong food. */
    var missed = 0; private set
    var wrong = 0; private set
    /** Fed one after the other without a miss or a wrong food between, now and at most. */
    var streak = 0; private set
    var longest = 0; private set
    /** How many have come out so far. */
    var come = 0; private set
    private var next = FIRST
    /** For each burrow, the tick from which someone may come out of it again. */
    private val rested = IntArray(HOLES)
    val over get() = now >= ROUND
    /** Whole seconds left, rounded up. */
    val left get() = (ROUND - now + TICKS - 1) / TICKS

    /**
     * The round's dice: three throws for each animal (which burrow, which kind, how long until the next), always in that order,
     * so that the kinds and the pauses of a round are the same however it is played.
     * (One Random for the whole round: a new one for every throw, seeded with numbers close together, gave nearly always the same kind.)
     */
    private val dice = Random(seed)

    /** One tick. Gives what happened in it: someone came out, someone is below again, someone went hungry, the round ended. */
    fun step(): Int {
        if (over) return 0
        now++; var what = 0
        for (i in holes.indices) {
            val g = holes[i] ?: continue
            if (!g.fed && !g.wrong && now == g.until) { missed++; streak = 0; what = what or MISSED }
            if (now >= g.gone) { holes[i] = null; rested[i] = now + REST; what = what or WENT }
        }
        if (over) { holes.fill(null); return what or ENDED }
        if (now >= next && now < ROUND - QUIET) {
            val free = holes.indices.filter { holes[it] == null && now >= rested[it] }
            if (free.isNotEmpty() && holes.count { it != null } < most(now)) {
                holes[free[dice.nextInt(free.size)]] = Guest(dice.nextInt(2), now, now + stay(now))
                next = now + gap(now) + dice.nextInt(4); come++; what = what or CAME
            } else next = now + 2
        }
        return what
    }

    /** The food in hand is held out to a burrow. An animal that is up and has not been given anything takes the right food and goes down at once for the wrong one. */
    fun give(hole: Int, food: Int): Did {
        val g = holes.getOrNull(hole) ?: return Did.NOTHING
        if (over || g.fed || g.wrong || now >= g.until) return Did.NOTHING
        return if (food == g.kind) { g.fed = true; g.until = now + CHEER; fed++; streak++; if (streak > longest) longest = streak; Did.FED }
        else { g.wrong = true; g.until = now; wrong++; streak = 0; Did.WRONG }
    }
}

/** The most animals fed in a round, how many rounds were played to the end, and how many animals were fed in all of them. */
class Best(saved: String = "") {
    var most = 0; private set
    var rounds = 0; private set
    var ever = 0; private set

    init {
        // `1;most;rounds;ever`
        val p = saved.split(";"); val n = p.drop(1).map { it.toIntOrNull() }
        if (p.size == 4 && p[0] == "1" && n.all { it != null && it in 0..99_999_999 } && n[0]!! <= n[2]!! && (n[1]!! > 0 || n[2] == 0)) { most = n[0]!!; rounds = n[1]!!; ever = n[2]!! }
    }
    /** A round played to its end is counted. Gives whether it was the best so far. */
    fun note(fed: Int): Boolean {
        rounds = (rounds + 1).coerceAtMost(99_999_999); ever = (ever + fed).coerceAtMost(99_999_999)
        return (fed > most).also { if (it) most = fed }
    }
    val log get() = "1;$most;$rounds;$ever"
}
