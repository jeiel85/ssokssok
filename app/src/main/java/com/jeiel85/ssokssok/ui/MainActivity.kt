package com.jeiel85.ssokssok.ui

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.jeiel85.ssokssok.R
import com.jeiel85.ssokssok.core.*

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    private lateinit var best: Best
    private val kept by lazy { getSharedPreferences("play", Context.MODE_PRIVATE) }
    /** Whether the meadow is in front: a round stands still while it is not. */
    private var awake by mutableStateOf(false)
    /**
     * In a build that can be debugged, what happens in the meadow is also written to the log (tag "ssokssok"), for tools/play.py:
     * while a round runs the screen changes too often for a screen-reader dump to be taken, so the script reads this instead.
     */
    private val tell: ((String) -> Unit)? by lazy { if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) { words: String -> Log.d("ssokssok", words); Unit } else null }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        best = Best(kept.getString("best", "").orEmpty())
        enableEdgeToEdge(SystemBarStyle.light(0, 0), SystemBarStyle.light(0, 0))
        setContent {
            var on by remember { mutableStateOf(kept.getBoolean("sound", true)) }
            sound.on = on
            MaterialTheme(lightColorScheme(primary = LEAF, onPrimary = PANEL, surface = PANEL, onSurface = INK)) {
                Meadow(best, sound, on, setSound = { on = !on; kept.edit { putBoolean("sound", on) } }, save = { kept.edit { putString("best", best.log) } }, awake = awake, tell = tell)
            }
        }
    }
    override fun onResume() { super.onResume(); awake = true }
    override fun onPause() { awake = false; super.onPause() }
    override fun onDestroy() { sound.release(); super.onDestroy() }
}

private const val RULES = "굴에서 다람쥐와 토끼가 얼굴을 내밀어요.\n\n" +
    "아래에서 먹이를 고르고 동물을 누르면 그 먹이를 줘요. 다람쥐에게는 도토리, 토끼에게는 당근을 줘요.\n\n" +
    "다른 먹이를 주면 그냥 들어가 버려요. 가만히 두어도 조금 있다가 들어가요.\n\n" +
    "한 판은 1분이에요. 뒤로 갈수록 더 자주, 더 잠깐 나와요.\n\n" +
    "먹인 동물 수가 점수예요. 화면에서 나가 있거나 이 창을 펴 둔 동안에는 시간이 가지 않아요."

/**
 * The whole meadow: the count and the time, nine burrows, the two foods to hold.
 * `awake` is whether the meadow is in front. `open`, `at`, `part` and `frozen` are for drawing it as a picture:
 * a panel that is open, a round already under way, how far into its tick it is, and time standing still.
 * `tell`, if given, is told what happens as it happens (see MainActivity.tell): "start", "came 3 0" (burrow and kind), "fed 3", "wrong 3", "missed 3", "left 41", "over 23 40 5" (fed, missed, wrong),
 * "hand 1", and where things are on the screen, "cell 3 x0 y0 x1 y1" and "food 0 x0 y0 x1 y1".
 */
@Composable
fun Meadow(best: Best, sound: Sounds, soundOn: Boolean, setSound: () -> Unit, save: () -> Unit, awake: Boolean = true, open: String = "", at: Field? = null, part: Float = 0f, holding: Int = SQUIRREL, frozen: Boolean = false, tell: ((String) -> Unit)? = null) {
    var field by remember { mutableStateOf(at) }
    var beat by remember { mutableIntStateOf(0) }
    /** The time of the round in ticks, with the part of the tick that has passed: read only where things are drawn. */
    var time by remember { mutableFloatStateOf((at?.now ?: 0) + part) }
    var hand by rememberSaveable { mutableIntStateOf(holding) }
    var sheet by rememberSaveable { mutableStateOf(if (open == "record") "" else open) }
    /** Whether the round that just ended was the best so far. */
    var record by remember { mutableStateOf(open == "record") }
    val art = Art(
        ImageBitmap.imageResource(R.drawable.burrow), listOf(ImageBitmap.imageResource(R.drawable.squirrel), ImageBitmap.imageResource(R.drawable.rabbit)),
        listOf(ImageBitmap.imageResource(R.drawable.acorn), ImageBitmap.imageResource(R.drawable.carrot)),
    )

    // (A round is not something Compose watches: whatever changes what is shown counts `beat` up, and it is read here, after it.)
    val f = beat.let { field }
    val over = f?.over == true; val fed = f?.fed ?: 0; val left = f?.left ?: (ROUND / TICKS)
    val running = f != null && !over && sheet == ""
    val paused = frozen || !awake || !running

    LaunchedEffect(f, paused) {
        if (paused || f == null) return@LaunchedEffect
        var last = 0L; var owed = time - f.now
        while (true) withFrameNanos { t ->
            // (A long gap between frames, as after the app was out of sight, counts as a quarter of a second at most.)
            owed += if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(.25f) * TICKS; last = t
            while (owed >= 1f && !f.over) {
                owed -= 1f; val what = f.step()
                if (what and CAME != 0) sound.pop()
                if (what and ENDED != 0) { record = best.note(f.fed); save(); sound.done() }
                if (tell != null) {
                    if (what and CAME != 0) f.holes.forEachIndexed { i, g -> if (g != null && g.born == f.now) tell("came ${i + 1} ${g.kind}") }
                    if (what and MISSED != 0) f.holes.forEachIndexed { i, g -> if (g != null && !g.fed && !g.wrong && g.until == f.now) tell("missed ${i + 1}") }
                    if (f.now % TICKS == 0) tell("left ${f.left}")
                    if (what and ENDED != 0) tell("over ${f.fed} ${f.missed} ${f.wrong}")
                }
                if (what != 0 || f.now % TICKS == 0) beat++
            }
            time = f.now + owed.coerceIn(0f, .999f)
        }
    }
    /** The food in hand is held out to a burrow. Called from touches, so it reads what is true at that moment. */
    val give by rememberUpdatedState<(Int) -> Unit> { hole ->
        val now = field
        if (now != null && !paused) when (now.give(hole, hand)) { Did.FED -> { sound.munch(); tell?.invoke("fed ${hole + 1}"); beat++ }; Did.WRONG -> { sound.nope(); tell?.invoke("wrong ${hole + 1}"); beat++ }; Did.NOTHING -> {} }
    }
    fun begin() { field = Field(); time = 0f; record = false; sheet = ""; beat++; tell?.invoke("start") }
    if (tell != null) LaunchedEffect(hand) { tell("hand $hand") }
    /** (For `tell` only: where a thing is in the window, which is the whole screen.) */
    // (Said only when it is news: said with every drawing, it pushed what matters out of the log.)
    val lies = remember { HashMap<String, String>() }
    fun Modifier.told(what: String) = if (tell == null) this else onGloballyPositioned { c -> c.boundsInWindow().let { val at = "${it.left.toInt()} ${it.top.toInt()} ${it.right.toInt()} ${it.bottom.toInt()}"; if (lies.put(what, at) != at) tell("$what $at") } }

    BackHandler(sheet == "rules") { sheet = "" }
    Box(Modifier.fillMaxSize().drawBehind { meadow() }) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            val wide = maxWidth >= 600.dp && maxWidth > maxHeight
            val low = maxHeight < 560.dp

            @Composable fun Count() = Row(Modifier.fillMaxWidth().height(if (low) 46.dp else 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = "먹인 수 $fed" }, verticalAlignment = Alignment.Bottom) {
                    Text("$fed", Modifier.clearAndSetSemantics { }, fontSize = if (low) 28.sp else 34.sp, fontWeight = FontWeight.Bold, color = INK, maxLines = 1)
                    Text("마리", Modifier.padding(start = 4.dp, bottom = 5.dp).clearAndSetSemantics { }, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = INK.copy(alpha = .8f), maxLines = 1)
                }
                Round(Icons.AutoMirrored.Outlined.HelpOutline, "놀이 방법") { sheet = "rules" }
                Round(if (soundOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff, if (soundOn) "소리 끄기" else "소리 켜기", setSound)
            }
            @Composable fun Clock() = Row(Modifier.fillMaxWidth().padding(bottom = if (low) 2.dp else 8.dp).semantics(mergeDescendants = true) { contentDescription = "남은 시간 ${left}초" }, verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.weight(1f).height(12.dp)) {
                    val r = CornerRadius(size.height / 2); drawRoundRect(Color.White.copy(alpha = .45f), cornerRadius = r)
                    val rest = (1f - time / ROUND).coerceIn(0f, 1f); if (f != null && rest > 0f) drawRoundRect(LEAF, size = Size(size.width * rest, size.height), cornerRadius = r)
                    else if (f == null) drawRoundRect(LEAF, cornerRadius = r)
                }
                Text("${left}초", Modifier.padding(start = 10.dp).widthIn(min = 40.dp).clearAndSetSemantics { }, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = INK, textAlign = TextAlign.End, maxLines = 1)
            }
            // (On a tall screen the rows are not stretched over all of it: a burrow's cell is at most a third taller than it is wide, and the nine sit in the middle.)
            @Composable fun Burrows(modifier: Modifier) = BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
                Column(Modifier.fillMaxWidth().height(minOf(maxHeight, maxWidth * 1.3f))) {
                for (row in 0 until 3) Row(Modifier.weight(1f).fillMaxWidth()) {
                    for (col in 0 until 3) {
                        val i = row * 3 + col; val g = f?.holes?.get(i)
                        val says = if (g == null || g.wrong || (!g.fed && f.now >= g.until)) "비어 있음" else if (g.fed) "${ANIMALS[g.kind]}, 먹었음" else ANIMALS[g.kind]
                        Canvas(
                            Modifier.weight(1f).fillMaxHeight().told("cell ${i + 1}")
                                // (A touch counts as soon as the finger is down, not when it is lifted.)
                                .pointerInput(i) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false); give(i) } }
                                .semantics { contentDescription = "굴 ${i + 1}: $says"; role = Role.Button; onClick("먹이 주기") { give(i); true } },
                        ) { burrow(art, g, time) }
                    }
                }
                }
            }
            @Composable fun Foods(modifier: Modifier, upright: Boolean) {
                @Composable fun Food(k: Int, m: Modifier) = Row(
                    m.told("food $k").clip(RoundedCornerShape(20.dp)).background(if (hand == k) PANEL else PANEL.copy(alpha = .55f)).border(if (hand == k) 4.dp else 1.dp, if (hand == k) TINTS[k] else INK.copy(alpha = .2f), RoundedCornerShape(20.dp))
                        .selectable(hand == k, role = Role.RadioButton) { hand = k }.semantics { contentDescription = "${FOODS[k]}, ${ANIMALS[k]}에게" }.padding(horizontal = 12.dp, vertical = if (low) 6.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
                ) {
                    Image(art.foods[k], null, Modifier.size(if (low) 44.dp else 56.dp))
                    Column(Modifier.padding(start = 10.dp).clearAndSetSemantics { }) {
                        Text(FOODS[k], fontSize = 17.sp, fontWeight = FontWeight.Bold, color = INK, maxLines = 1)
                        Text("${ANIMALS[k]}에게", fontSize = 13.sp, color = INK.copy(alpha = .75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (upright) Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) { for (k in FOODS.indices) Food(k, Modifier.fillMaxWidth().weight(1f)) }
                else Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) { for (k in FOODS.indices) Food(k, Modifier.weight(1f)) }
            }

            if (wide) Row(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Burrows(Modifier.weight(1.5f).fillMaxHeight())
                Column(Modifier.weight(1f).fillMaxHeight()) { Count(); Clock(); Foods(Modifier.fillMaxWidth().weight(1f).padding(bottom = 6.dp), upright = true) }
            } else Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                Count(); Clock(); Burrows(Modifier.weight(1f).fillMaxWidth()); Foods(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = if (low) 8.dp else 16.dp), upright = false)
            }
        }

        if (f == null && sheet == "") Panel("쏙쏙", null, dim = false) {
            Text("다람쥐에게는 도토리, 토끼에게는 당근.\n한 판은 1분이에요.", fontSize = 15.sp, lineHeight = 22.sp, color = INK, textAlign = TextAlign.Center)
            if (best.rounds > 0) Text("최고 ${best.most}마리", Modifier.padding(top = 8.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = INK)
            Button({ begin() }, Modifier.padding(top = 16.dp).fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) { Text("시작", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
        }
        if (f != null && over && sheet == "") Panel("${f.fed}마리 먹였어요", null) {
            Text("놓친 동물 ${f.missed}마리", fontSize = 15.sp, color = INK)
            Text("잘못 준 먹이 ${f.wrong}번", Modifier.padding(top = 4.dp), fontSize = 15.sp, color = INK)
            Text("가장 길게 이어서 ${f.longest}마리", Modifier.padding(top = 4.dp), fontSize = 15.sp, color = INK)
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("최고 ${best.most}마리", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = INK)
                if (record) Text("새 기록", Modifier.padding(start = 8.dp).clip(RoundedCornerShape(8.dp)).background(CARROT).padding(horizontal = 8.dp, vertical = 2.dp), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            Button({ begin() }, Modifier.padding(top = 16.dp).fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) { Text("다시 하기", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
        }
        if (sheet == "rules") Panel("놀이 방법", { sheet = "" }) {
            Text(RULES, fontSize = 15.sp, lineHeight = 22.sp, color = INK)
            TextButton({ sheet = "" }, Modifier.padding(top = 6.dp).heightIn(min = 48.dp)) { Text("닫기", fontSize = 15.sp, color = INK) }
        }
    }
}

@Composable
private fun Round(icon: ImageVector, says: String, onClick: () -> Unit) = IconButton(onClick, Modifier.size(48.dp)) { Icon(icon, says, tint = INK) }

/** A panel over the meadow. A touch beside it closes it, if it can be closed. */
@Composable
private fun Panel(title: String, close: (() -> Unit)?, dim: Boolean = true, content: @Composable ColumnScope.() -> Unit) = Box(
    // (A panel that cannot be closed leaves what shows beside it to be touched: the rules and the sound can be reached before a round is started. Burrows take nothing then.)
    Modifier.fillMaxSize().background(Color(if (dim) 0x99000000 else 0x33000000)).then(if (close != null) Modifier.pointerInput(close) { detectTapGestures { close() } } else Modifier).safeDrawingPadding().padding(24.dp), contentAlignment = Alignment.Center,
) {
    Column(
        Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(24.dp)).background(PANEL).pointerInput(Unit) { detectTapGestures { } }.semantics { paneTitle = title }.verticalScroll(rememberScrollState()).padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, Modifier.padding(bottom = 12.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = INK, textAlign = TextAlign.Center)
        content()
    }
}
