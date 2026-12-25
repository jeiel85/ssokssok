package com.jeiel85.ssokssok

import com.jeiel85.ssokssok.core.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    /** Steps until someone comes out; gives the burrow. */
    private fun Field.untilCame(): Int { while (step() and CAME == 0) assertFalse("someone comes out before the round is over", over); return holes.indices.last { holes[it]?.born == now } }
    /**
     * A whole round played by a hand that notices an animal `delay` ticks after it came out and can touch the screen only every `rest` ticks.
     * It holds one food at a time: to feed the other kind it first spends a touch on changing what it holds.
     */
    private fun play(seed: Int, delay: Int = 0, rest: Int = 0): Field {
        val f = Field(seed); var free = 0; var hand = SQUIRREL
        while (!f.over) {
            f.step()
            for (i in 0 until HOLES) {
                val g = f.holes[i] ?: continue; if (g.fed || f.now < g.born + delay || f.now < free) continue
                if (rest > 0 && hand != g.kind) { hand = g.kind; free = f.now + rest; continue }
                hand = g.kind; if (f.give(i, hand) == Did.FED) free = f.now + rest
            }
        }
        return f
    }

    @Test fun `the meadow and its ways`() {
        assertEquals(1200, ROUND); assertEquals(9, HOLES); assertEquals(listOf("다람쥐", "토끼"), ANIMALS); assertEquals(listOf("도토리", "당근"), FOODS); assertEquals(ANIMALS.size, FOODS.size)
        // It gets livelier: animals come closer together, stay shorter, and more may be up at once.
        for (t in 1..ROUND) { assertTrue(gap(t) <= gap(t - 1)); assertTrue(stay(t) <= stay(t - 1)); assertTrue(most(t) >= most(t - 1)) }
        assertEquals(20, gap(0)); assertEquals(9, gap(ROUND)); assertEquals(52, stay(0)); assertEquals(28, stay(ROUND)); assertEquals(2, most(0)); assertEquals(4, most(ROUND)); assertEquals(3, most(ROUND / 2))
        // Outside the round it is as at its ends.
        assertEquals(gap(0), gap(-5)); assertEquals(stay(ROUND), stay(ROUND + 50)); assertEquals(4, most(ROUND * 3))
        // An animal stays up longer than it takes to come up and go down, and a fed one still goes before the next would have come to its burrow.
        assertTrue(stay(ROUND) > RISE + 10); assertTrue(QUIET > stay(ROUND)); assertTrue(FIRST > 0)
    }

    @Test fun `a new meadow is empty and the first animal comes out after a moment`() {
        val f = Field(7); assertEquals(0, f.now); assertEquals(60, f.left); assertFalse(f.over); assertTrue(f.holes.all { it == null }); assertEquals(0, f.fed + f.missed + f.wrong + f.come)
        repeat(FIRST - 1) { assertEquals(0, f.step()) }
        assertEquals(CAME, f.step()); assertEquals(FIRST, f.now); assertEquals(1, f.come); val g = f.holes.single { it != null }!!
        assertEquals(FIRST, g.born); assertEquals(FIRST + stay(FIRST), g.until); assertTrue(g.kind == SQUIRREL || g.kind == RABBIT); assertFalse(g.fed || g.wrong)
    }

    @Test fun `an animal comes up, stays, and goes back down hungry`() {
        val f = Field(7); val at = f.untilCame(); val g = f.holes[at]!!
        // Up in RISE ticks, down in FALL, and nothing below zero or above one in between.
        assertEquals(0f, g.out(g.born.toFloat()), 1e-6f); assertEquals(.5f, g.out(g.born + RISE / 2f), 1e-6f); assertEquals(1f, g.out((g.born + RISE).toFloat()), 1e-6f); assertEquals(1f, g.out(g.until.toFloat()), 1e-6f)
        assertEquals(.5f, g.out(g.until + FALL / 2f), 1e-6f); assertEquals(0f, g.out(g.gone.toFloat()), 1e-6f); assertEquals(0f, g.out(g.born - 9f), 1e-6f); assertEquals(0f, g.out(g.gone + 9f), 1e-6f)
        while (f.now < g.until - 1) { f.step(); assertEquals(0, f.missed) }
        assertTrue(f.step() and MISSED != 0); assertEquals(1, f.missed); assertTrue("it is still on its way down", f.holes[at] === g)
        // On its way down it takes nothing.
        assertEquals(Did.NOTHING, f.give(at, g.kind)); assertEquals(0, f.fed)
        while (f.now < g.gone - 1) assertEquals(0, f.step() and WENT)
        assertTrue(f.step() and WENT != 0); assertNull(f.holes[at]); assertEquals(1, f.missed)
    }

    @Test fun `the right food feeds and the wrong one sends it down`() {
        val f = Field(11); var at = f.untilCame(); var g = f.holes[at]!!
        assertEquals(Did.NOTHING, f.give((at + 1) % HOLES, g.kind)); assertEquals(Did.NOTHING, f.give(-1, g.kind)); assertEquals(Did.NOTHING, f.give(HOLES, g.kind))
        // Fed as soon as it shows; it stays a moment with its food and cannot be fed twice.
        assertEquals(Did.FED, f.give(at, g.kind)); assertTrue(g.fed); assertEquals(1, f.fed); assertEquals(1, f.streak); assertEquals(f.now + CHEER, g.until)
        assertEquals(Did.NOTHING, f.give(at, g.kind)); assertEquals(Did.NOTHING, f.give(at, 1 - g.kind)); assertEquals(1, f.fed); assertEquals(0, f.wrong)
        val gone = g.gone; while (f.now < gone) f.step(); assertNull(f.holes[at]); assertEquals("a fed animal is not missed", 0, f.missed)
        // The next two are fed too, the one after gets the wrong food.
        repeat(2) { at = f.untilCame(); g = f.holes[at]!!; assertEquals(Did.FED, f.give(at, g.kind)) }
        assertEquals(3, f.streak); assertEquals(3, f.longest)
        at = f.untilCame(); g = f.holes[at]!!; assertEquals(Did.WRONG, f.give(at, 1 - g.kind)); assertTrue(g.wrong); assertEquals(f.now, g.until); assertEquals(1, f.wrong); assertEquals(0, f.streak); assertEquals(3, f.longest); assertEquals(3, f.fed)
        assertEquals("no second try", Did.NOTHING, f.give(at, g.kind)); repeat(FALL) { f.step() }; assertNull(f.holes[at]); assertEquals("handed the wrong food, it is not counted as missed as well", 0, f.missed)
        // One that is left alone breaks the run as well.
        at = f.untilCame(); assertEquals(Did.FED, f.give(at, f.holes[at]!!.kind)); assertEquals(1, f.streak)
        at = f.untilCame(); val left = f.holes[at]!!
        // (Whoever else comes out meanwhile is fed, so that only the one left alone can break the run; the run is looked at in the very tick it goes hungry, before anyone else is fed.)
        while (f.now < left.until) { val what = f.step(); if (what and MISSED != 0) { assertEquals(left.until, f.now); assertEquals(0, f.streak) } else f.holes.forEachIndexed { i, o -> if (o != null && o !== left && !o.fed) f.give(i, o.kind) } }
        assertEquals(1, f.missed); assertEquals(0, f.streak); assertTrue(f.longest >= 3)
    }

    @Test fun `no more are up at once than the round allows, and every animal is accounted for`() {
        for (seed in 1..40) {
            val f = Field(seed); val kinds = IntArray(2); val used = BooleanArray(HOLES); var last = 0; val wentAt = HashMap<Int, Int>()
            while (!f.over) {
                val before = f.holes.toList(); val what = f.step()
                for (i in 0 until HOLES) if (before[i] != null && f.holes[i] == null) wentAt[i] = f.now
                val up = f.holes.count { it != null }; assertTrue("seed $seed at ${f.now}: $up up", up <= most(f.now))
                if (what and CAME != 0) {
                    val at = f.holes.indices.single { f.holes[it] != null && f.holes[it] !== before[it] }; assertNull("it came out of a burrow that was empty, and had been for a moment", before[at])
                    assertTrue(f.now - (wentAt[at] ?: -99) >= REST)
                    val g = f.holes[at]!!; kinds[g.kind]++; used[at] = true; last = f.now; assertEquals(f.now, g.born); assertEquals(f.now + stay(f.now), g.until)
                }
                // Every third animal is fed, every fifth handed the wrong food, the rest left alone.
                f.holes.forEachIndexed { i, g -> if (g != null && g.born == f.now) { if (f.come % 3 == 0) f.give(i, g.kind) else if (f.come % 5 == 0) f.give(i, 1 - g.kind) } }
            }
            assertEquals("seed $seed", f.come, f.fed + f.wrong + f.missed); assertTrue(f.fed > 0 && f.wrong > 0 && f.missed > 0); assertEquals(f.come, kinds.sum())
            assertTrue("nobody comes out in the last moments: $last", last < ROUND - QUIET); assertTrue("and they keep coming until then: $last", last > ROUND - QUIET - 30)
            assertTrue("both kinds come, neither much more often: ${kinds.toList()}", kinds.min() * 3 > kinds.max()); assertTrue("every burrow is used", used.all { it })
            assertTrue("a round has about seventy animals: ${f.come}", f.come in 55..90)
        }
    }

    @Test fun `the same round again brings the same animals, another round others`() {
        fun told(seed: Int): List<String> { val f = Field(seed); val out = ArrayList<String>(); while (!f.over) { if (f.step() and CAME != 0) out.add(f.holes.indices.filter { f.holes[it]?.born == f.now }.joinToString { "${f.now}:$it:${f.holes[it]!!.kind}" }) }; return out }
        assertEquals(told(5), told(5)); assertNotEquals(told(5), told(6)); assertNotEquals(told(5).take(5), told(6).take(5))
        // The kinds of a round are the same however it is played (what is done to the animals changes only who is still up, and so where and when the next comes out).
        fun kinds(delay: Int): List<Int> { val f = Field(5); val out = ArrayList<Int>(); while (!f.over) { if (f.step() and CAME != 0) out.add(f.holes.first { it?.born == f.now }!!.kind); f.holes.forEachIndexed { i, g -> if (g != null && !g.fed && f.now >= g.born + delay) f.give(i, g.kind) } }; return out }
        val idle = kinds(999); val quick = kinds(0); assertEquals(idle.take(40), quick.take(40)); assertTrue(idle.size > 40 && quick.size > 40)
        assertEquals(play(5, delay = 4).let { listOf(it.fed, it.missed, it.come) }, play(5, delay = 4).let { listOf(it.fed, it.missed, it.come) })
        // A round begun without a seed gets one of its own.
        val seeds = List(20) { Field().seed }; assertTrue(seeds.all { it in 1 until 1_000_000 }); assertTrue("twenty rounds, not all the same: $seeds", seeds.toSet().size > 10)
    }

    @Test fun `a quick hand feeds them all and a slow one fewer`() {
        for (seed in listOf(1, 2, 3, 77, 4242)) {
            val all = play(seed); assertEquals(all.come, all.fed); assertEquals(0, all.missed); assertEquals(0, all.wrong); assertEquals(all.fed, all.longest); assertEquals(all.fed, all.streak)
            // Half a second to notice each and a touch a second: there are more animals than touches, so many are fed but not all.
            val steady = play(seed, delay = 10, rest = 20); assertTrue("seed $seed: ${steady.fed} of ${steady.come}", steady.fed * 3 >= steady.come && steady.fed < steady.come); assertTrue(steady.missed > 0); assertEquals(0, steady.wrong)
            // A second and a half to notice each: early on they wait that long, towards the end they do not.
            val slow = play(seed, delay = 30, rest = 20); assertTrue("seed $seed: ${slow.fed} of ${slow.come} (steady ${steady.fed})", slow.fed in 5 until steady.fed)
            // Nobody waits three seconds.
            val late = play(seed, delay = 60); assertEquals(0, late.fed); assertEquals(late.come, late.missed); assertEquals(0, late.longest)
        }
    }

    @Test fun `the round is a minute long`() {
        val f = Field(3); assertEquals(60, f.left); f.step(); assertEquals(60, f.left); repeat(TICKS - 1) { f.step() }; assertEquals(59, f.left)
        var ended = 0; var steps = TICKS
        while (!f.over) { val what = f.step(); steps++; if (what and ENDED != 0) ended++ }
        assertEquals(ROUND, steps); assertEquals(ROUND, f.now); assertEquals(1, ended); assertEquals(0, f.left); assertTrue("the meadow is empty at the end", f.holes.all { it == null })
        // After the end nothing moves and nothing is taken.
        val told = listOf(f.fed, f.missed, f.wrong, f.come, f.now); assertEquals(0, f.step()); for (i in 0 until HOLES) assertEquals(Did.NOTHING, f.give(i, SQUIRREL)); assertEquals(told, listOf(f.fed, f.missed, f.wrong, f.come, f.now))
        // An animal fed in the last moments is counted though the round ends before it is down.
        // (Fed within the last CHEER + FALL ticks, it would be down only after the end. In some rounds nobody is still up that late; over a few rounds someone is.)
        var late = 0
        for (seed in 1..30) {
            val g = Field(seed); var fedLate = 0
            while (!g.over) { g.step(); if (g.now > ROUND - CHEER - FALL) g.holes.forEachIndexed { i, o -> if (o != null && g.give(i, o.kind) == Did.FED) { fedLate++; assertTrue(o.gone > ROUND) } } }
            assertEquals("seed $seed", fedLate, g.fed); late += fedLate
        }
        assertTrue("someone was fed in the last moments of some round: $late", late > 0)
    }

    @Test fun `the best round is kept`() {
        val b = Best(); assertEquals("1;0;0;0", b.log)
        assertTrue(b.note(12)); assertFalse(b.note(12)); assertFalse(b.note(7)); assertTrue(b.note(20)); assertFalse("a round with nobody fed is a round all the same", b.note(0))
        assertEquals(20, b.most); assertEquals(5, b.rounds); assertEquals(51, b.ever); assertEquals("1;20;5;51", b.log)
        val back = Best(b.log); assertEquals(b.log, back.log); assertEquals(20, back.most)
        for (bad in listOf("", "x", "2;20;5;51", "1;20;5", "1;20;5;51;0", "1;-1;5;51", "1;20;x;51", "1;60;5;51", "1;20;0;51", "1;1;1;999999999")) assertEquals(bad, "1;0;0;0", Best(bad).log)
        assertEquals("1;0;3;0", Best("1;0;3;0").log)
    }
}
