package com.jeiel85.hwaljjak.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.jeiel85.hwaljjak.core.Blooming
import com.jeiel85.hwaljjak.core.Garden
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        val sp = getSharedPreferences("play", Context.MODE_PRIVATE)
        setContent {
            var number by remember { mutableIntStateOf(sp.getInt("garden", 1)) }
            var album by rememberSaveable { mutableStateOf(false) }
            var on by remember { mutableStateOf(sp.getBoolean("sound", true)) }
            val blooming = remember(number) { Blooming(Garden(number), sp.getString("log", "").orEmpty()) }
            val hour = if (album) SEASONS[0] else blooming.garden.season
            sound.on = on
            LaunchedEffect(hour) { (if (hour.ground.luminance() < .4f) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)).let { enableEdgeToEdge(it, it) } }
            MaterialTheme(lightColorScheme(primary = hour.ink, surface = hour.ground, onSurface = hour.ink)) {
                Box(Modifier.fillMaxSize().background(hour.ground)) {
                    if (album) Album(if (blooming.done) number else number - 1, hour) { album = false }
                    else key(number) {
                        Play(blooming, sound, on, { on = !on; sp.edit { putBoolean("sound", on) } }, { sp.edit { putString("log", it) } }, { album = true }) {
                            sp.edit { putInt("garden", number + 1); putString("log", "") }; number++
                        }
                    }
                }
            }
        }
    }
    override fun onDestroy() { sound.release(); super.onDestroy() }
}

private val WORDS = listOf("피는 때는 꽃마다 달라요.", "하나가 피면 옆도 따라 피어요.", "오므린 꽃도 곧 필 꽃이에요.", "천천히 눌러도 뜰은 기다려 줘요.", "오늘도 뜰이 환해졌어요.")

private class Mote(var at: Offset, val speed: Offset, var life: Float, val size: Float, val beat: Float)

@Composable
private fun Play(blooming: Blooming, sound: Sound, soundOn: Boolean, setSound: () -> Unit, save: (String) -> Unit, album: () -> Unit, next: () -> Unit) {
    val garden = blooming.garden; val season = garden.season; val flowers = garden.bed.count { it }
    val haptic = LocalHapticFeedback.current
    var version by remember { mutableIntStateOf(0) }
    var time by remember { mutableFloatStateOf(0f) }
    var finished by remember { mutableStateOf(blooming.done) }
    // What is drawn runs a little behind what has happened: how far every flower is open yet, and how long the flowers beside a pressed one wait before they follow it.
    val shown = remember { FloatArray(garden.bed.size) { if (garden.bed[it] && blooming.open(it)) 1f else 0f } }
    val wait = remember { FloatArray(garden.bed.size) }
    val motes = remember { ArrayList<Mote>() }
    // The flower under the finger, and the ring that spreads from the flower last pressed.
    var held by remember { mutableIntStateOf(-1) }
    var rippled by remember { mutableIntStateOf(-1) }
    var ripple by remember { mutableFloatStateOf(1f) }
    // How tall the panel of a garden in full bloom is, and how far the garden has moved up out of its way.
    var panel by remember { mutableIntStateOf(0) }
    var rise by remember { mutableFloatStateOf(if (blooming.done) 1f else 0f) }

    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val px = LocalDensity.current.density
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        // The bars stand beside the garden only where the window is wide enough for a column of them; a window a little wider than tall keeps them above and below.
        val wide = w > h && w >= 500 * px; val bar = 60 * px; val gap = 14 * px
        val side = if (wide) maxOf(.42f, 300 * px / w).coerceAtMost(.62f) else 1f
        val area = if (wide) Rect(gap, gap, w * (1f - side), h - gap) else Rect(gap, bar + 8 * px, w - gap, h - bar - 20 * px)
        val plot = remember(w, h) { Plot(garden, area, 96 * px) }
        // Where the garden in full bloom stands: above the panel, where the panel would lie over it and leaves room enough.
        val above = remember(w, h, panel) { if (!wide && panel > 0 && h - panel - bar - 16 * px >= area.height * .45f) Plot(garden, Rect(gap, bar + 8 * px, w - gap, h - panel - 8 * px), 96 * px) else null }

        /** Presses the flower on [cell]: it turns at once, the flowers beside it a moment later. */
        fun press(cell: Int): Boolean {
            // The last flowers are still opening: a press then is none.
            if (blooming.done) return false
            if (!blooming.press(cell)) { sound.tok(.08f); return false }
            version++; rippled = cell; ripple = 0f
            for (f in garden.near[cell]) wait[f] = if (f == cell) 0f else .08f
            sound.place(flowers - blooming.shut); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            save(blooming.log)
            return true
        }

        LaunchedEffect(w, h) {
            var last = 0L
            while (true) withFrameNanos { t ->
                val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(.04f); last = t
                var moving = false
                for (c in shown.indices) {
                    if (!garden.bed[c]) continue
                    if (wait[c] > 0f) { wait[c] -= dt; moving = true; continue }
                    val goal = if (blooming.open(c)) 1f else 0f; if (shown[c] == goal) continue
                    moving = true; shown[c] = if (shown[c] < goal) minOf(goal, shown[c] + dt / .3f) else maxOf(goal, shown[c] - dt / .22f)
                }
                if (ripple < 1f) ripple = (ripple + dt / .5f).coerceAtMost(1f)
                // The garden is drawn anew only while something in it moves.
                if (moving || finished || motes.isNotEmpty() || ripple < 1f) time += dt
                if (!finished && blooming.done && !moving) { finished = true; held = -1; sound.bowl(); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                if (finished && rise < 1f) rise = (rise + dt / .6f).coerceAtMost(1f)
                motes.removeAll { f -> f.at += f.speed * dt; f.life -= dt * .13f; f.life <= 0 }
                if (finished && motes.size < 24 && Random.nextFloat() < dt * 5) motes += Mote(Offset(Random.nextFloat() * w, -10 * px + Random.nextFloat() * h * .5f), Offset((Random.nextFloat() - .3f) * 26 * px, (16 + Random.nextFloat() * 26) * px), 1f, (3f + Random.nextFloat() * 3f) * px, Random.nextFloat() * 6f)
            }
        }

        val opened = if (version >= 0) flowers - blooming.shut else 0
        val saying = if (finished) "${garden.number}번째 뜰의 꽃이 모두 피었어요" else "${garden.number}번째 뜰, 꽃 ${flowers}송이 가운데 ${opened}송이가 피었어요"
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = saying }.pointerInput(w, h) {
            awaitEachGesture {
                val down = awaitFirstDown(); if (finished || blooming.done) return@awaitEachGesture
                down.consume(); var taken = false
                // The flower under the finger is marked with the flowers a press would turn; a finger that slides off it lets it go.
                val cell = plot.cellAt(down.position); held = if (cell != null && garden.bed[cell]) cell else -1; version++
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    // A touch that the system takes away comes as a lift already used up: nothing is pressed for that.
                    if (!change.pressed && change.isConsumed) taken = true
                    if (held >= 0 && plot.cellAt(change.position) != held) { held = -1; version++ }
                    change.consume()
                    if (!change.pressed) break
                }
                val pressed = held; held = -1; version++
                if (taken) return@awaitEachGesture
                if (pressed >= 0) press(pressed) else if (cell != null && !garden.bed[cell]) sound.tok(.08f)
            }
        }) {
            time; version
            val seen = if (above != null && rise > 0f) plot.towards(above, rise * rise * (3 - 2 * rise)) else plot
            val marked = if (held >= 0) garden.near[held] else emptyList()
            for (c in garden.bed.indices) bed(seen, c, season, shown[c], if (c in marked) 1f else 0f)
            if (ripple < 1f && rippled >= 0) drawCircle(season.petal.copy(alpha = .5f * (1f - ripple)), seen.cell * (.4f + 1.1f * ripple), seen.middle(rippled), style = androidx.compose.ui.graphics.drawscope.Stroke(seen.cell * .05f * (1f - ripple) + 1f))
            for (c in garden.bed.indices) if (garden.bed[c]) flower(seen, c, season, shown[c], if (finished) sin(time * 1.4f + c * 1.3f) else 0f)
            for (f in motes) rotate(time * 40f + f.beat * 60f, f.at) { val a = (f.life * 3).coerceAtMost(1f); drawOval(season.petal.copy(alpha = .8f * a), f.at + Offset(-f.size + sin(time * 1.2f + f.beat) * 6 * px, -f.size * .6f), androidx.compose.ui.geometry.Size(f.size * 2, f.size * 1.2f)) }
        }
        // The garden as a screen reader meets it: every flower by its row and column, open or shut, and the stepping stones.
        if (version >= 0 && !finished) {
            val spot = plot.cell * .8f
            for (c in garden.bed.indices) {
                val place = "${c / garden.wide + 1}행 ${c % garden.wide + 1}열"; val flower = garden.bed[c]
                val words = if (!flower) "$place 디딤돌" else if (blooming.open(c)) "$place 꽃, 핌" else "$place 꽃, 오므림"
                Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset((plot.middle(c).x - spot / 2).roundToInt(), (plot.middle(c).y - spot / 2).roundToInt()) }.size((spot / px).dp).semantics {
                    contentDescription = words
                    if (flower) onClick("누르기") { press(c); true }
                })
            }
        }
        Row(Modifier.align(Alignment.TopEnd).fillMaxWidth(side).height(60.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${garden.number}번째 뜰", fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = season.ink, maxLines = 1, softWrap = false)
                Text("${flowers - opened}송이 남음 · ${season.name} ${season.flower}", color = season.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            Tool(if (soundOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff, if (soundOn) "소리 끄기" else "소리 켜기", season.ink, setSound)
            Tool(Icons.Outlined.GridView, "활짝 핀 뜰 보기", season.ink, album)
        }
        if (!finished) Row(Modifier.align(if (wide) Alignment.BottomEnd else Alignment.BottomCenter).fillMaxWidth(side).heightIn(min = 60.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            val count = if (version >= 0) blooming.count else 0
            Text(if (garden.number == 1) "꽃을 누르면 그 꽃과 옆의 꽃이 피거나 오므려요. 모두 피워 주세요" else if (garden.number == 2) "핀 꽃을 누르면 다시 오므려요. 한 송이도 남김없이 피면 끝나요" else if (garden.number == 3) "막히면 전구가 한 번 눌러 줘요"
                else if (garden.number == 8) "디딤돌 자리에는 꽃이 없어요" else if (count > 0) "${count}번 눌렀어요" else "",
                Modifier.weight(1f).padding(start = 4.dp), color = season.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Tool(Icons.AutoMirrored.Outlined.Undo, "하나 되돌리기", season.ink) { if (blooming.undo()) { version++; save(blooming.log); sound.tok(.18f) } }
            Tool(Icons.Outlined.Lightbulb, "한 번 눌러 주기", season.ink) { blooming.hint()?.let { press(it) } }
        }
        // On a wide screen the panel stays under the top bar, so the sound and album buttons can still be pressed; a window too low for both gives the panel all of its height.
        AnimatedVisibility(finished, Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter).padding(top = if (wide && h / px >= 320) 60.dp else 0.dp).fillMaxWidth(side), enter = slideInVertically { it / 2 } + fadeIn()) {
            Column(Modifier.onSizeChanged { panel = it.height }.verticalScroll(rememberScrollState()).background(season.ground.copy(alpha = .92f)).padding(24.dp)) {
                Text("꽃 ${flowers}송이가\n활짝 피었어요", color = season.ink, fontSize = 30.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
                Text((if (blooming.count <= garden.fewest) "가장 적은 ${garden.fewest}번 만에 피웠어요. " else "${blooming.count}번 눌러 피웠어요. 가장 적게는 ${garden.fewest}번이에요. ") + WORDS[garden.number % WORDS.size], Modifier.padding(top = 8.dp, bottom = 20.dp), color = season.ink, fontSize = 16.sp)
                Button(next, Modifier.widthIn(max = 360.dp).fillMaxWidth().height(56.dp), shape = RoundedCornerShape(28.dp), colors = ButtonDefaults.buttonColors(season.ink, season.ground)) { Text("다음 뜰로", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}
@Composable
private fun Tool(icon: ImageVector, name: String, ink: Color, onClick: () -> Unit) = IconButton(onClick) { Icon(icon, name, tint = ink) }

@Composable
private fun Album(done: Int, hour: Season, back: () -> Unit) {
    BackHandler(onBack = back)
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = WindowInsets.safeDrawing.add(WindowInsets(16.dp, 0.dp, 16.dp, 24.dp)).asPaddingValues(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = 8.dp)) {
                IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로", tint = hour.ink) }
                Text(if (done == 0) "아직 활짝 핀 뜰이\n없어요" else "활짝 핀 뜰\n${done}곳", fontSize = 28.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold, color = hour.ink)
            }
        }
        items(done) { k ->
            val i = done - k
            // Drawn once and off the main thread, so that scrolling only moves pictures.
            val card by produceState<Pair<Garden, ImageBitmap>?>(null, i) { value = withContext(Dispatchers.Default) { Garden(i).let { it to portrait(it) } } }
            val light = card?.first?.season ?: hour
            Column(Modifier.clip(RoundedCornerShape(20.dp)).background(if (card == null) hour.ink.copy(alpha = .08f) else lerpGround(light))) {
                Canvas(Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "${i}번째 뜰" }) {
                    card?.let { drawImage(it.second, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium) }
                }
                Text("${i}번째 · ${light.name}", Modifier.padding(start = 14.dp, bottom = 12.dp), color = if (card == null) hour.ink else light.ink, fontSize = 14.sp)
            }
        }
    }
}

/** A card is a little apart from the page it lies on, also when both have the same light. */
private fun lerpGround(hour: Season) = androidx.compose.ui.graphics.lerp(hour.ground, hour.ink, .07f)
