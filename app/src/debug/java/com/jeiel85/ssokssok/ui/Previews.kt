package com.jeiel85.ssokssok.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.jeiel85.ssokssok.core.*

/** The screens as pictures, for looking at them without a device: `android preview render` draws each of these. Nothing sounds and time stands still in all of them. */
@Composable
private fun Screen(at: (() -> Field)? = null, best: String = "", open: String = "", part: Float = 0f, holding: Int = SQUIRREL) {
    val sound = remember { object : Sounds { override fun pop() {}; override fun munch() {}; override fun nope() {}; override fun done() {} } }
    MaterialTheme(lightColorScheme(primary = LEAF, onPrimary = PANEL, surface = PANEL, onSurface = INK)) {
        Meadow(remember { Best(best) }, sound, true, {}, {}, open = open, at = remember { at?.invoke() }, part = part, holding = holding, frozen = true)
    }
}

/**
 * A round played up to a moment worth looking at: from `from` ticks on, the first tick at which `up` animals are out.
 * Until then every `feed`th animal is fed a moment after it comes out and every `spoil`th is handed the wrong food.
 */
private fun round(seed: Int, from: Int, up: Int, feed: Int = 2, spoil: Int = 7): Field {
    val f = Field(seed)
    while (!f.over) {
        f.step()
        f.holes.forEachIndexed { i, g -> if (g != null && !g.fed && !g.wrong && f.now == g.born + 6) { if (f.come % feed == 0) f.give(i, g.kind) else if (f.come % spoil == 0) f.give(i, 1 - g.kind) } }
        if (f.now >= from && f.holes.count { it != null && it.out(f.now.toFloat()) >= 1f } >= up) break
    }
    return f
}
/** A round played to its end by a hand of some skill. */
private fun ended(seed: Int, feed: Int): Field { val f = Field(seed); while (!f.over) { f.step(); f.holes.forEachIndexed { i, g -> if (g != null && g.born == f.now) { if (f.come % feed != 0) f.give(i, g.kind) else if (f.come % 9 == 0) f.give(i, 1 - g.kind) } } }; return f }

@Preview(name = "start", widthDp = 360, heightDp = 760) @Composable private fun Start() = Screen()
@Preview(name = "again", widthDp = 360, heightDp = 760) @Composable private fun Again() = Screen(best = "1;41;6;180")
@Preview(name = "early", widthDp = 360, heightDp = 760) @Composable private fun Early() = Screen({ round(5, 120, 2) }, part = .5f)
@Preview(name = "busy", widthDp = 360, heightDp = 760) @Composable private fun Busy() = Screen({ round(5, 900, 3) }, part = .5f, holding = RABBIT)
@Preview(name = "over", widthDp = 360, heightDp = 760) @Composable private fun Over() = Screen({ ended(5, 4) }, best = "1;54;8;287", open = "record")
@Preview(name = "less", widthDp = 360, heightDp = 760) @Composable private fun Less() = Screen({ ended(8, 2) }, best = "1;52;7;233")
@Preview(name = "rules", widthDp = 360, heightDp = 760) @Composable private fun Rules() = Screen({ round(5, 400, 2) }, open = "rules")
@Preview(name = "wide", widthDp = 800, heightDp = 380) @Composable private fun Wide() = Screen({ round(5, 900, 3) }, part = .5f)
@Preview(name = "small", widthDp = 320, heightDp = 480) @Composable private fun Small() = Screen({ round(5, 900, 3) }, part = .5f)
