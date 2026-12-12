package pl.antoni.reflexx

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

data class GameConfig(
    val mode: String,
    val difficulty: Int,          // 0 łatwy, 1 średni, 2 trudny
    val trials: Int,              // 0 = bez limitu
    val precision: Boolean = false,
    val targetScale: Float = 1.0f,
    /** Choice Reaction: akcja per bodziec 0=kliknij, 1=kliknij 2×, 2=ignoruj */
    val choiceRules: List<Int> = ChoiceStimuli.DEFAULT_RULES,
    /** Wariant Premium (Pro) — trudniejsze parametry tego samego trybu. */
    val pro: Boolean = false
)

data class GameOutcome(
    val timesMs: List<Double>,
    val hits: Int,
    val errors: Int,
    val accuracyOverride: Double?,
    val scoreOverride: Double?,
    val durationMs: Long,
    val detail: String,
    val completed: Boolean
)

object ChoiceStimuli {
    data class Stim(val name: String, val shape: Int, val color: Int) // shape 0 koło 1 kwadrat 2 trójkąt 3 romb
    val LIST = listOf(
        Stim("Zielone koło", 0, 0xFF22E58A.toInt()),
        Stim("Czerwone koło", 0, 0xFFEF4444.toInt()),
        Stim("Niebieski kwadrat", 1, 0xFF3B82F6.toInt()),
        Stim("Żółty trójkąt", 2, 0xFFFACC15.toInt()),
        Stim("Fioletowy romb", 3, 0xFFA855F7.toInt())
    )
    val DEFAULT_RULES = listOf(0, 2, 1, 2, 0)
    fun actionName(a: Int) = when (a) { 0 -> "kliknij"; 1 -> "kliknij 2×"; else -> "ignoruj" }
}

/**
 * Silnik wszystkich trybów treningowych. Pomiar czasu wyłącznie zegarem
 * monotonicznym SystemClock.elapsedRealtimeNanos().
 */
class GameView(context: Context) : View(context) {

    interface Listener {
        fun onHud(text: String)
        fun onFeedback(kind: Int) // 0 trafienie, 1 błąd, 2 sygnał dźwiękowy, 3 start
        fun onFinish(outcome: GameOutcome)
    }
    var listener: Listener? = null

    private val handler = Handler(Looper.getMainLooper())
    private val rnd = Random(System.nanoTime())
    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    private var cfg: GameConfig? = null
    private var running = false
    private var paused = false
    private var finished = false
    private var startUptime = 0L
    private var pausedAccumMs = 0L
    private var pauseStartUptime = 0L

    // wspólny stan rundy
    private val times = mutableListOf<Double>()
    private var hits = 0
    private var errors = 0
    private var trial = 0              // ukończone próby
    private var phase = "idle"
    private var message = ""
    private var messageColor = Color.WHITE
    private var subMessage = ""
    private var stimulusNano = 0L
    private var falstarts = 0
    private var missed = 0
    private var falseReactions = 0
    private var correctDecisions = 0
    private var totalDecisions = 0

    // planowane zadanie (pauza/wznowienie)
    private var pending: Runnable? = null
    private var pendingDeadline = 0L
    private var pendingRemaining = 0L

    // cele aim/flick
    private var tx = 0f; private var ty = 0f; private var tr = 0f
    private var prevTx = -1f; private var prevTy = -1f
    private var targetSpawnNano = 0L
    private data class Ripple(val x: Float, val y: Float, val startNano: Long, val color: Int)
    private val ripples = mutableListOf<Ripple>()

    // tracking
    private var bx = 0f; private var by = 0f; private var br = 0f
    private var bvx = 0f; private var bvy = 0f
    private var fingerDown = false; private var fx = 0f; private var fy = 0f
    private var contactMs = 0.0; private var trackElapsedMs = 0.0
    private var losses = 0; private var wasContact = false
    private var distSum = 0.0; private var distSamples = 0
    private var lastTickUptime = 0L
    private var nextDirChangeUptime = 0L
    private var dirChangeNano = 0L; private var awaitingRegain = false
    private val trail = mutableListOf<Pair<Float, Float>>()
    private var trackDurationMs = 30000L

    // choice / gonogo
    private var stimIndex = 0
    private var tapsInWindow = 0
    private var firstTapNano = 0L
    private var isGo = true

    // peripheral
    private var sigX = 0f; private var sigY = 0f
    private var sigAlpha = 255
    private var indicationDistSumDp = 0.0; private var indicationCount = 0

    // stroop
    private val stroopColors = listOf(
        "CZERWONY" to 0xFFEF4444.toInt(), "ZIELONY" to 0xFF22E58A.toInt(),
        "NIEBIESKI" to 0xFF3B82F6.toInt(), "ŻÓŁTY" to 0xFFFACC15.toInt(),
        "FIOLETOWY" to 0xFFA855F7.toInt(), "TURKUSOWY" to 0xFF22D3EE.toInt(),
        "RÓŻOWY" to 0xFFF472B6.toInt(), "LIMONKOWY" to 0xFFA3E635.toInt()
    )
    private var stroopWord = 0; private var stroopInk = 0
    private var stroopOptions: List<Int> = emptyList()
    private var streak = 0; private var bestStreak = 0

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    // ---------- cykl życia ----------
    fun start(config: GameConfig) {
        cancelInternal()
        cfg = config; running = true; paused = false; finished = false
        times.clear(); hits = 0; errors = 0; trial = 0
        falstarts = 0; missed = 0; falseReactions = 0
        correctDecisions = 0; totalDecisions = 0
        message = ""; subMessage = ""; ripples.clear(); trail.clear()
        contactMs = 0.0; trackElapsedMs = 0.0; losses = 0; wasContact = false
        distSum = 0.0; distSamples = 0; fingerDown = false; awaitingRegain = false
        indicationDistSumDp = 0.0; indicationCount = 0; streak = 0; bestStreak = 0
        pausedAccumMs = 0
        startUptime = SystemClock.uptimeMillis()
        listener?.onFeedback(3)
        when (config.mode) {
            "reaction", "audio" -> nextReactionTrial()
            "aim", "flick" -> spawnTarget()
            "tracking" -> startTracking()
            "choice" -> nextChoice()
            "gonogo" -> nextGoNoGo()
            "peripheral" -> nextPeripheral()
            "stroop" -> nextStroop()
        }
        updateHud(); invalidate()
    }

    fun pause() {
        if (!running || paused || finished) return
        paused = true; pauseStartUptime = SystemClock.uptimeMillis()
        pending?.let {
            pendingRemaining = max(0L, pendingDeadline - pauseStartUptime)
            handler.removeCallbacks(it)
        }
        handler.removeCallbacks(trackTick)
        invalidate()
    }

    fun resume() {
        if (!running || !paused || finished) return
        paused = false
        val deltaMs = SystemClock.uptimeMillis() - pauseStartUptime
        pausedAccumMs += deltaMs
        val shift = deltaMs * 1_000_000L
        stimulusNano += shift; targetSpawnNano += shift; firstTapNano += shift
        dirChangeNano += shift
        pending?.let { schedule(it, pendingRemaining) }
        if (cfg?.mode == "tracking") {
            lastTickUptime = SystemClock.uptimeMillis()
            nextDirChangeUptime += deltaMs
            handler.postDelayed(trackTick, 16)
        }
        invalidate()
    }

    fun cancel() { cancelInternal(); running = false; phase = "idle"; invalidate() }
    private fun cancelInternal() {
        handler.removeCallbacksAndMessages(null)
        pending = null
    }
    override fun onDetachedFromWindow() { cancelInternal(); super.onDetachedFromWindow() }

    /** Zakończ teraz (tryb bez limitu / przycisk Zakończ). */
    fun finishNow() { if (running && !finished) finish(completed = cfg?.trials == 0) }

    private fun schedule(r: Runnable, delayMs: Long) {
        pending = r
        pendingDeadline = SystemClock.uptimeMillis() + delayMs
        handler.postDelayed(r, delayMs)
    }
    private fun clearPending() { pending?.let { handler.removeCallbacks(it) }; pending = null }

    private fun trialsTotal(): Int = cfg?.trials ?: 0
    private fun roundDone(): Boolean = trialsTotal() > 0 && trial >= trialsTotal()

    private fun finish(completed: Boolean) {
        if (finished) return
        finished = true; running = false
        cancelInternal()
        val c = cfg ?: return
        val duration = SystemClock.uptimeMillis() - startUptime - pausedAccumMs
        var accOverride: Double? = null
        var scoreOverride: Double? = null
        val detail = when (c.mode) {
            "reaction" -> "Falstarty: $falstarts • ${Stats.reactionLabel(Stats.mean(times))} • rozrzut ±${Stats.stdDev(times).roundToInt()} ms"
            "audio" -> "Falstarty: $falstarts • pomiar obejmuje opóźnienie toru audio urządzenia"
            "aim", "flick" -> {
                val secs = max(1.0, duration / 1000.0)
                "Trafienia/s: ${String.format("%.2f", hits / secs)} • pomyłki: $errors"
            }
            "tracking" -> {
                hits = (contactMs / 1000).roundToInt(); errors = losses
                val contactPct = if (trackElapsedMs > 0) contactMs * 100.0 / trackElapsedMs else 0.0
                accOverride = contactPct; scoreOverride = contactPct
                val avgDist = if (distSamples > 0) distSum / distSamples / density else 0.0
                "Kontakt: ${contactPct.roundToInt()}% • utracone kontakty: $losses • " +
                    "śr. odchylenie palca: ${avgDist.roundToInt()} dp" +
                    if (times.isNotEmpty()) " • powrót po zmianie kierunku: ${Stats.mean(times).roundToInt()} ms" else ""
            }
            "choice" -> {
                accOverride = if (totalDecisions > 0) correctDecisions * 100.0 / totalDecisions else 0.0
                "Poprawne decyzje: $correctDecisions/$totalDecisions • fałszywe reakcje: $falseReactions"
            }
            "gonogo" -> {
                accOverride = if (totalDecisions > 0) correctDecisions * 100.0 / totalDecisions else 0.0
                "Poprawne: $correctDecisions/$totalDecisions • falstarty: $falstarts • pominięte sygnały: $missed"
            }
            "peripheral" -> {
                val avgInd = if (indicationCount > 0) indicationDistSumDp / indicationCount else 0.0
                "Wykryte: $hits/${hits + errors} • przeoczone: $missed • śr. błąd wskazania: ${avgInd.roundToInt()} dp"
            }
            "stroop" -> "Najdłuższa seria poprawnych: $bestStreak • błędy: $errors"
            else -> ""
        }
        listener?.onFinish(
            GameOutcome(times.toList(), hits, errors, accOverride, scoreOverride,
                max(0L, duration),
                if (c.pro) "👑 Premium Pro • $detail" else detail, completed)
        )
    }

    private fun updateHud() {
        val c = cfg ?: return
        val total = trialsTotal()
        val prog = when {
            c.mode == "tracking" -> "Czas: ${(trackElapsedMs / 1000).roundToInt()} / ${trackDurationMs / 1000} s"
            total > 0 -> "Próba ${min(trial + 1, total)} / $total"
            else -> "Próba ${trial + 1} (bez limitu)"
        }
        val extra = when (c.mode) {
            "tracking" -> " • kontakt ${if (trackElapsedMs > 0) (contactMs * 100 / trackElapsedMs).roundToInt() else 0}%"
            "aim", "flick" -> " • trafienia $hits • pomyłki $errors"
            "stroop" -> " • seria $streak"
            else -> if (times.isNotEmpty()) " • śr. ${Stats.mean(times).roundToInt()} ms" else ""
        }
        listener?.onHud(prog + extra)
    }

    // ---------- Reaction / Audio ----------
    private fun nextReactionTrial() {
        val c = cfg ?: return
        phase = "wait"
        message = if (c.mode == "audio") "Czekaj na dźwięk…" else "Czekaj na zielony…"
        subMessage = if (trial == 0 && falstarts == 0)
            (if (c.mode == "audio") "Dotknij ekranu, gdy usłyszysz sygnał" else "Nie klikaj przed sygnałem") else ""
        messageColor = Color.WHITE
        val range = if (c.pro) 800L..2600L else when (c.difficulty) { 0 -> 1200L..3000L; 1 -> 1500L..4500L; else -> 1000L..6000L }
        schedule(Runnable {
            if (!running || paused) return@Runnable
            phase = "go"; stimulusNano = SystemClock.elapsedRealtimeNanos()
            if (c.mode == "audio") { listener?.onFeedback(2); message = "Sygnał!" }
            else message = "KLIKAJ!"
            subMessage = ""; invalidate()
            if (c.pro) {
                // Reaction Pro: okno odpowiedzi 600 ms
                schedule(Runnable {
                    if (running && !paused && phase == "go") {
                        missed++; errors++; trial++
                        message = "Za wolno!"; messageColor = 0xFFFACC15.toInt()
                        subMessage = "Okno Pro to 600 ms"
                        listener?.onFeedback(1); phase = "feedback"
                        if (roundDone()) schedule(Runnable { finish(true) }, 800)
                        else schedule(Runnable { if (running && !paused) nextReactionTrial() }, 800)
                        updateHud(); invalidate()
                    }
                }, 600)
            }
        }, rnd.nextLong(range.first, range.last))
        updateHud(); invalidate()
    }

    private fun tapReaction() {
        val c = cfg ?: return
        when (phase) {
            "wait" -> {
                falstarts++; errors++
                clearPending()
                message = "Falstart!"; messageColor = 0xFFF87171.toInt()
                subMessage = "Za wcześnie — próba powtórzona"
                listener?.onFeedback(1); phase = "feedback"
                schedule(Runnable { if (running && !paused) nextReactionTrial() }, 900)
            }
            "go" -> {
                clearPending()
                val ms = (SystemClock.elapsedRealtimeNanos() - stimulusNano) / 1_000_000.0
                times += ms; hits++; trial++
                message = "${ms.roundToInt()} ms"; messageColor = 0xFF22E58A.toInt()
                subMessage = Stats.reactionLabel(ms)
                listener?.onFeedback(0); phase = "feedback"
                if (roundDone()) schedule(Runnable { finish(true) }, 800)
                else schedule(Runnable { if (running && !paused) nextReactionTrial() }, 800)
            }
        }
        updateHud(); invalidate()
    }

    // ---------- Aim / Flick ----------
    private fun spawnTarget() {
        val c = cfg ?: return
        if (width == 0 || height == 0) { schedule(Runnable { spawnTarget() }, 50); return }
        val baseDp = when (c.mode) {
            "aim" -> if (c.pro) 26f else when (c.difficulty) { 0 -> 54f; 1 -> 44f; else -> 34f }
            else -> when {
                c.pro -> rnd.nextInt(13, 20).toFloat()
                c.precision -> rnd.nextInt(16, 26).toFloat()
                c.difficulty == 0 -> rnd.nextInt(38, 60).toFloat()
                c.difficulty == 1 -> rnd.nextInt(28, 52).toFloat()
                else -> rnd.nextInt(20, 42).toFloat()
            }
        }
        val shrink = if (trialsTotal() > 0) 1f - 0.15f * trial / trialsTotal() else 1f
        tr = dp(baseDp * c.targetScale * shrink)
        val margin = tr + dp(8f)
        var bestX = width / 2f; var bestY = height / 2f; var bestDist = -1f
        repeat(24) {
            val x = margin + rnd.nextFloat() * max(1f, width - 2 * margin)
            val y = margin + rnd.nextFloat() * max(1f, height - 2 * margin)
            val d = if (prevTx < 0) Float.MAX_VALUE else hypot(x - prevTx, y - prevTy)
            val need = if (c.mode == "flick") min(width, height) * 0.38f else 0f
            if (d >= need) { bestX = x; bestY = y; return@repeat }
            if (d > bestDist) { bestDist = d; bestX = x; bestY = y }
        }
        tx = bestX; ty = bestY; prevTx = tx; prevTy = ty
        targetSpawnNano = SystemClock.elapsedRealtimeNanos()
        phase = "target"; message = ""; subMessage = ""
        if (c.pro) {
            // Aim Pro: cel znika po 900 ms, Flick Pro: limit 1,2 s na cel
            val limitMs = if (c.mode == "aim") 900L else 1200L
            schedule(Runnable {
                if (running && !paused && phase == "target") {
                    errors++; missed++; trial++
                    ripples += Ripple(tx, ty, SystemClock.elapsedRealtimeNanos(), 0xFFFACC15.toInt())
                    listener?.onFeedback(1)
                    if (roundDone()) { phase = "feedback"; schedule(Runnable { finish(true) }, 350) }
                    else spawnTarget()
                    updateHud(); invalidate()
                }
            }, limitMs)
        }
        updateHud(); invalidate()
    }

    private fun tapTarget(x: Float, y: Float) {
        if (phase != "target") return
        if (hypot(x - tx, y - ty) <= tr) {
            clearPending()
            val ms = (SystemClock.elapsedRealtimeNanos() - targetSpawnNano) / 1_000_000.0
            times += ms; hits++; trial++
            ripples += Ripple(tx, ty, SystemClock.elapsedRealtimeNanos(), Modes.byId(cfg!!.mode).color)
            listener?.onFeedback(0)
            if (roundDone()) { phase = "feedback"; schedule(Runnable { finish(true) }, 350) }
            else spawnTarget()
        } else {
            errors++
            ripples += Ripple(x, y, SystemClock.elapsedRealtimeNanos(), 0xFFEF4444.toInt())
            listener?.onFeedback(1)
        }
        updateHud(); invalidate()
    }

    // ---------- Tracking ----------
    private fun startTracking() {
        val c = cfg ?: return
        trackDurationMs = if (c.pro) 45000L else when (c.difficulty) { 0 -> 20000L; 1 -> 30000L; else -> 45000L }
        if (width == 0) { schedule(Runnable { startTracking() }, 50); return }
        br = dp((if (c.pro) 30f else when (c.difficulty) { 0 -> 46f; 1 -> 40f; else -> 34f }) * c.targetScale)
        bx = width / 2f; by = height / 2f
        val speed = dp(if (c.pro) 430f else when (c.difficulty) { 0 -> 150f; 1 -> 220f; else -> 300f })
        val ang = rnd.nextDouble(0.0, 2 * PI)
        bvx = (cos(ang) * speed).toFloat(); bvy = (sin(ang) * speed).toFloat()
        phase = "tracking"
        message = "Trzymaj palec na kulce"; subMessage = ""
        lastTickUptime = SystemClock.uptimeMillis()
        nextDirChangeUptime = lastTickUptime + rnd.nextLong(900, 2000)
        handler.postDelayed(trackTick, 16)
        updateHud(); invalidate()
    }

    private val trackTick = object : Runnable {
        override fun run() {
            if (!running || paused || finished || cfg?.mode != "tracking") return
            val now = SystemClock.uptimeMillis()
            val dtMs = min(50L, now - lastTickUptime).toDouble()
            lastTickUptime = now
            val c = cfg ?: return
            // nieregularny ruch: zmiana kierunku i prędkości
            if (now >= nextDirChangeUptime) {
                val base = dp(if (c.pro) 430f else when (c.difficulty) { 0 -> 150f; 1 -> 220f; else -> 300f })
                val speed = base * rnd.nextFloat().let { 0.7f + it * 0.8f }
                val ang = rnd.nextDouble(0.0, 2 * PI)
                bvx = (cos(ang) * speed).toFloat(); bvy = (sin(ang) * speed).toFloat()
                nextDirChangeUptime = now + if (c.pro) rnd.nextLong(420, 1100) else rnd.nextLong(700, 2100)
                dirChangeNano = SystemClock.elapsedRealtimeNanos()
                awaitingRegain = !wasContact
            }
            bx += bvx * (dtMs / 1000f).toFloat(); by += bvy * (dtMs / 1000f).toFloat()
            if (bx < br) { bx = br; bvx = abs(bvx) }
            if (bx > width - br) { bx = width - br; bvx = -abs(bvx) }
            if (by < br) { by = br; bvy = abs(bvy) }
            if (by > height - br) { by = height - br; bvy = -abs(bvy) }
            trail += bx to by; if (trail.size > 18) trail.removeAt(0)

            trackElapsedMs += dtMs
            val contact = fingerDown && hypot(fx - bx, fy - by) <= br * 1.15f
            if (contact) {
                contactMs += dtMs
                if (!wasContact && awaitingRegain) {
                    times += (SystemClock.elapsedRealtimeNanos() - dirChangeNano) / 1_000_000.0
                    awaitingRegain = false
                }
            } else if (wasContact && fingerDown) {
                losses++; listener?.onFeedback(1)
            }
            if (fingerDown) {
                distSum += hypot(fx - bx, fy - by); distSamples++
            }
            wasContact = contact
            if (trackElapsedMs >= trackDurationMs) {
                hits = (contactMs / 1000).roundToInt(); errors = losses
                trial = 1; finish(true); return
            }
            if ((trackElapsedMs.toLong() / 250) != ((trackElapsedMs - dtMs).toLong() / 250)) updateHud()
            invalidate()
            handler.postDelayed(this, 16)
        }
    }

    // ---------- Choice Reaction ----------
    private fun nextChoice() {
        val c = cfg ?: return
        phase = "gap"; message = ""; subMessage = "Przygotuj się…"
        schedule(Runnable {
            if (!running || paused) return@Runnable
            stimIndex = rnd.nextInt(ChoiceStimuli.LIST.size)
            tapsInWindow = 0; firstTapNano = 0
            stimulusNano = SystemClock.elapsedRealtimeNanos()
            phase = "stimulus"; subMessage = ""
            val window = when (c.difficulty) { 0 -> 1800L; 1 -> 1400L; else -> 1050L }
            schedule(Runnable { if (running && !paused && phase == "stimulus") evaluateChoice() }, window)
            invalidate()
        }, rnd.nextLong(450, 950))
        updateHud(); invalidate()
    }

    private fun tapChoice() {
        if (phase != "stimulus") return
        if (tapsInWindow == 0) firstTapNano = SystemClock.elapsedRealtimeNanos()
        tapsInWindow++
        val required = when (cfg!!.choiceRules.getOrElse(stimIndex) { 2 }) { 0 -> 1; 1 -> 2; else -> 0 }
        ripples += Ripple(width / 2f, height * 0.42f, SystemClock.elapsedRealtimeNanos(), 0xFF22D3EE.toInt())
        if (required > 0 && tapsInWindow >= required) { clearPending(); evaluateChoice() }
        invalidate()
    }

    private fun evaluateChoice() {
        val required = when (cfg!!.choiceRules.getOrElse(stimIndex) { 2 }) { 0 -> 1; 1 -> 2; else -> 0 }
        totalDecisions++; trial++
        val correct = tapsInWindow == required
        if (correct) {
            correctDecisions++; hits++
            if (required > 0 && firstTapNano > 0)
                times += (firstTapNano - stimulusNano) / 1_000_000.0
            message = "✓ Dobrze"; messageColor = 0xFF22E58A.toInt()
            listener?.onFeedback(0)
        } else {
            errors++
            if (required == 0 && tapsInWindow > 0) falseReactions++
            if (required > 0 && tapsInWindow > required) falseReactions++
            message = "✗ Błąd"; messageColor = 0xFFF87171.toInt()
            subMessage = "${ChoiceStimuli.LIST[stimIndex].name}: ${ChoiceStimuli.actionName(cfg!!.choiceRules.getOrElse(stimIndex) { 2 })}"
            listener?.onFeedback(1)
        }
        phase = "feedback"
        if (roundDone()) schedule(Runnable { finish(true) }, 650)
        else schedule(Runnable { if (running && !paused) nextChoice() }, 650)
        updateHud(); invalidate()
    }

    // ---------- Go / No-Go ----------
    private fun nextGoNoGo() {
        val c = cfg ?: return
        phase = "gap"; message = ""; subMessage = "Czekaj na sygnał…"
        schedule(Runnable {
            if (!running || paused) return@Runnable
            isGo = rnd.nextFloat() < 0.7f
            stimulusNano = SystemClock.elapsedRealtimeNanos()
            phase = "signal"; subMessage = ""
            val window = when (c.difficulty) { 0 -> 1200L; 1 -> 950L; else -> 780L }
            schedule(Runnable {
                if (running && !paused && phase == "signal") evaluateGoNoGo(tapped = false)
            }, window)
            invalidate()
        }, rnd.nextLong(700, 1900))
        updateHud(); invalidate()
    }

    private fun evaluateGoNoGo(tapped: Boolean) {
        clearPending()
        totalDecisions++; trial++
        when {
            isGo && tapped -> {
                val ms = (SystemClock.elapsedRealtimeNanos() - stimulusNano) / 1_000_000.0
                times += ms; hits++; correctDecisions++
                message = "${ms.roundToInt()} ms"; messageColor = 0xFF22E58A.toInt()
                listener?.onFeedback(0)
            }
            isGo && !tapped -> {
                missed++; errors++
                message = "Pominięty sygnał"; messageColor = 0xFFFACC15.toInt()
                listener?.onFeedback(1)
            }
            !isGo && tapped -> {
                falstarts++; errors++
                message = "Falstart!"; messageColor = 0xFFF87171.toInt()
                subMessage = "Czerwony sygnał = nie klikaj"
                listener?.onFeedback(1)
            }
            else -> {
                correctDecisions++
                message = "✓ Dobrze powstrzymany"; messageColor = 0xFF22E58A.toInt()
                listener?.onFeedback(0)
            }
        }
        phase = "feedback"
        if (roundDone()) schedule(Runnable { finish(true) }, 700)
        else schedule(Runnable { if (running && !paused) nextGoNoGo() }, 700)
        updateHud(); invalidate()
    }

    // ---------- Peripheral Vision ----------
    private fun nextPeripheral() {
        val c = cfg ?: return
        phase = "gap"; message = ""; subMessage = "Patrz w środek ekranu"
        schedule(Runnable {
            if (!running || paused) return@Runnable
            val cx = width / 2f; val cy = height / 2f
            val minDist = min(width, height) * 0.36f
            var x = cx; var y = cy; var tries = 0
            do {
                x = dp(40f) + rnd.nextFloat() * max(1f, width - dp(80f))
                y = dp(40f) + rnd.nextFloat() * max(1f, height - dp(80f))
                tries++
            } while (hypot(x - cx, y - cy) < minDist && tries < 40)
            sigX = x; sigY = y
            val progress = if (trialsTotal() > 0) trial.toFloat() / trialsTotal() else 0f
            sigAlpha = if (c.pro) (165 - progress * 70).roundToInt().coerceIn(80, 165)
            else (255 - progress * 130).roundToInt().coerceIn(110, 255)
            stimulusNano = SystemClock.elapsedRealtimeNanos()
            phase = "flash"; subMessage = ""
            val flashMs = if (c.pro) 170L else when (c.difficulty) { 0 -> 650L; 1 -> 450L; else -> 280L }
            schedule(Runnable {
                if (!running || paused) return@Runnable
                phase = "answer"; message = "Gdzie był sygnał?"
                messageColor = Color.WHITE; subMessage = "Dotknij miejsca sygnału"
                schedule(Runnable {
                    if (running && !paused && phase == "answer") {
                        missed++; errors++; trial++
                        message = "Przeoczony"; messageColor = 0xFFFACC15.toInt()
                        phase = "feedback"; listener?.onFeedback(1)
                        if (roundDone()) schedule(Runnable { finish(true) }, 700)
                        else schedule(Runnable { if (running && !paused) nextPeripheral() }, 700)
                        updateHud(); invalidate()
                    }
                }, 3500)
                invalidate()
            }, flashMs)
            invalidate()
        }, rnd.nextLong(800, 1700))
        updateHud(); invalidate()
    }

    private fun tapPeripheral(x: Float, y: Float) {
        if (phase == "flash") return // poczekaj na zniknięcie sygnału
        if (phase != "answer") return
        clearPending()
        val distDp = hypot(x - sigX, y - sigY) / density
        indicationDistSumDp += distDp; indicationCount++
        trial++
        val threshold = if (cfg!!.pro) 65f else when (cfg!!.difficulty) { 0 -> 110f; 1 -> 95f; else -> 80f }
        if (distDp <= threshold) {
            hits++
            times += (SystemClock.elapsedRealtimeNanos() - stimulusNano) / 1_000_000.0
            message = "✓ Wykryty (${distDp.roundToInt()} dp)"; messageColor = 0xFF22E58A.toInt()
            listener?.onFeedback(0)
        } else {
            errors++; missed++
            message = "✗ Za daleko (${distDp.roundToInt()} dp)"; messageColor = 0xFFF87171.toInt()
            listener?.onFeedback(1)
        }
        phase = "feedback"
        if (roundDone()) schedule(Runnable { finish(true) }, 800)
        else schedule(Runnable { if (running && !paused) nextPeripheral() }, 800)
        updateHud(); invalidate()
    }

    // ---------- Stroop ----------
    private fun nextStroop() {
        val c = cfg ?: return
        phase = "gap"; message = ""; subMessage = ""
        schedule(Runnable {
            if (!running || paused) return@Runnable
            val colorCount = if (c.pro) stroopColors.size else 6
            stroopInk = rnd.nextInt(colorCount)
            stroopWord = if (rnd.nextFloat() < 0.8f) {
                var w = rnd.nextInt(colorCount)
                if (w == stroopInk) w = (w + 1) % colorCount
                w
            } else stroopInk
            val others = (0 until colorCount).filter { it != stroopInk }.shuffled(rnd).take(3)
            stroopOptions = (others + stroopInk).shuffled(rnd)
            stimulusNano = SystemClock.elapsedRealtimeNanos()
            phase = "question"
            val limit = if (c.pro) 1300L else when (c.difficulty) { 0 -> 3200L; 1 -> 2400L; else -> 1700L }
            schedule(Runnable {
                if (running && !paused && phase == "question") evaluateStroop(-1)
            }, limit)
            updateHud(); invalidate()
        }, 350)
        invalidate()
    }

    private fun evaluateStroop(chosen: Int) {
        clearPending()
        trial++
        if (chosen == stroopInk) {
            hits++; streak++; bestStreak = max(bestStreak, streak)
            times += (SystemClock.elapsedRealtimeNanos() - stimulusNano) / 1_000_000.0
            message = "✓"; messageColor = 0xFF22E58A.toInt()
            listener?.onFeedback(0)
        } else {
            errors++; streak = 0
            message = if (chosen < 0) "Za wolno!" else "✗ To był kolor: ${stroopColors[stroopInk].first}"
            messageColor = 0xFFF87171.toInt()
            listener?.onFeedback(1)
        }
        phase = "feedback"
        if (roundDone()) schedule(Runnable { finish(true) }, 650)
        else schedule(Runnable { if (running && !paused) nextStroop() }, 650)
        updateHud(); invalidate()
    }

    private fun stroopButtonRects(): List<RectF> {
        val pad = dp(16f); val gap = dp(12f)
        val bw = (width - 2 * pad - gap) / 2f
        val bh = dp(64f)
        val top = height - 2 * bh - gap - dp(24f)
        return (0..3).map { i ->
            val col = i % 2; val row = i / 2
            val l = pad + col * (bw + gap); val t = top + row * (bh + gap)
            RectF(l, t, l + bw, t + bh)
        }
    }

    // ---------- dotyk ----------
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val c = cfg ?: return true
        if (!running || paused || finished) return true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                when (c.mode) {
                    "reaction", "audio" -> tapReaction()
                    "aim", "flick" -> tapTarget(event.x, event.y)
                    "tracking" -> { fingerDown = true; fx = event.x; fy = event.y }
                    "choice" -> tapChoice()
                    "gonogo" -> if (phase == "signal") evaluateGoNoGo(tapped = true)
                    "peripheral" -> tapPeripheral(event.x, event.y)
                    "stroop" -> if (phase == "question") {
                        val idx = stroopButtonRects().indexOfFirst { it.contains(event.x, event.y) }
                        if (idx >= 0) evaluateStroop(stroopOptions[idx])
                    }
                }
            }
            MotionEvent.ACTION_MOVE -> if (c.mode == "tracking") { fx = event.x; fy = event.y }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                if (c.mode == "tracking") fingerDown = false
        }
        return true
    }

    // ---------- rysowanie ----------
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val c = cfg
        // tło
        val bgColor = when {
            c?.mode == "reaction" && phase == "wait" -> 0xFF7F1D1D.toInt()
            c?.mode == "reaction" && phase == "go" -> 0xFF14532D.toInt()
            c?.mode == "gonogo" && phase == "signal" && isGo -> 0xFF14532D.toInt()
            c?.mode == "gonogo" && phase == "signal" && !isGo -> 0xFF7F1D1D.toInt()
            else -> 0xFF0B0B12.toInt()
        }
        paint.shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(),
            bgColor, 0xFF14101F.toInt(), Shader.TileMode.CLAMP)
        paint.style = Paint.Style.FILL
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
        if (c == null) return

        when (c.mode) {
            "aim", "flick" -> if (phase == "target") drawTarget(canvas, tx, ty, tr, Modes.byId(c.mode).color, targetSpawnNano)
            "tracking" -> drawTracking(canvas)
            "choice" -> if (phase == "stimulus") drawStimulus(canvas)
            "gonogo" -> if (phase == "signal") drawGoNoGo(canvas)
            "peripheral" -> drawPeripheral(canvas)
            "stroop" -> drawStroop(canvas)
            "audio" -> {
                paint.color = 0xFF134E4A.toInt()
                canvas.drawCircle(width / 2f, height * 0.38f, dp(54f), paint)
                textPaint.color = 0xFF2DD4BF.toInt(); textPaint.textSize = dp(44f)
                canvas.drawText("♪", width / 2f, height * 0.38f + dp(15f), textPaint)
            }
        }
        drawRipples(canvas)
        // komunikat główny
        if (message.isNotEmpty() && c.mode != "stroop") {
            textPaint.color = messageColor
            textPaint.textSize = dp(if (message.length > 14) 30f else 40f)
            textPaint.isFakeBoldText = true
            val y = when (c.mode) {
                "choice", "gonogo", "peripheral" -> height * 0.78f
                "tracking" -> dp(56f)
                else -> height * 0.52f
            }
            canvas.drawText(message, width / 2f, y, textPaint)
            textPaint.isFakeBoldText = false
        }
        if (subMessage.isNotEmpty()) {
            textPaint.color = 0xFFB8B8CC.toInt(); textPaint.textSize = dp(17f)
            val y = when (c.mode) {
                "choice", "gonogo", "peripheral" -> height * 0.78f + dp(34f)
                "tracking" -> dp(56f)
                else -> height * 0.52f + dp(42f)
            }
            canvas.drawText(subMessage, width / 2f, y, textPaint)
        }
        if (paused) {
            paint.color = 0xCC000000.toInt()
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            textPaint.color = Color.WHITE; textPaint.textSize = dp(34f); textPaint.isFakeBoldText = true
            canvas.drawText("Pauza", width / 2f, height / 2f, textPaint)
            textPaint.isFakeBoldText = false
        }
        // animacje: odświeżaj tylko, gdy coś się rusza
        val now = SystemClock.elapsedRealtimeNanos()
        ripples.removeAll { (now - it.startNano) / 1_000_000 > 420 }
        if (ripples.isNotEmpty() || (phase == "target" && (now - targetSpawnNano) / 1_000_000 < 180))
            postInvalidateDelayed(16)
    }

    private fun drawTarget(canvas: Canvas, x: Float, y: Float, r: Float, color: Int, spawnNano: Long) {
        val ageMs = (SystemClock.elapsedRealtimeNanos() - spawnNano) / 1_000_000f
        val scale = min(1f, 0.4f + ageMs / 180f * 0.6f)
        val rr = r * scale
        paint.style = Paint.Style.FILL
        paint.color = color; paint.alpha = 60
        canvas.drawCircle(x, y, rr * 1.45f, paint)
        paint.alpha = 255
        paint.shader = LinearGradient(x - rr, y - rr, x + rr, y + rr,
            color, 0xFF22D3EE.toInt(), Shader.TileMode.CLAMP)
        canvas.drawCircle(x, y, rr, paint)
        paint.shader = null
        paint.color = 0xFF0B0B12.toInt()
        canvas.drawCircle(x, y, rr * 0.62f, paint)
        paint.color = Color.WHITE
        canvas.drawCircle(x, y, rr * 0.34f, paint)
        paint.color = color
        canvas.drawCircle(x, y, rr * 0.16f, paint)
    }

    private fun drawTracking(canvas: Canvas) {
        // ślad
        trail.forEachIndexed { i, p ->
            paint.color = 0xFFF472B6.toInt()
            paint.alpha = (30 + i * 8).coerceAtMost(160)
            canvas.drawCircle(p.first, p.second, br * (0.4f + i * 0.03f), paint)
        }
        paint.alpha = 255
        val contact = fingerDown && hypot(fx - bx, fy - by) <= br * 1.15f
        paint.color = if (contact) 0xFF22E58A.toInt() else 0xFFF472B6.toInt()
        paint.alpha = 70; canvas.drawCircle(bx, by, br * 1.5f, paint); paint.alpha = 255
        paint.shader = LinearGradient(bx - br, by - br, bx + br, by + br,
            if (contact) 0xFF22E58A.toInt() else 0xFFF472B6.toInt(),
            0xFF8B5CF6.toInt(), Shader.TileMode.CLAMP)
        canvas.drawCircle(bx, by, br, paint); paint.shader = null
        paint.color = Color.WHITE
        canvas.drawCircle(bx, by, br * 0.3f, paint)
        if (fingerDown) {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(2f)
            paint.color = 0xFF22D3EE.toInt()
            canvas.drawCircle(fx, fy, dp(26f), paint)
            paint.style = Paint.Style.FILL
        }
        // pasek postępu czasu
        val frac = if (trackDurationMs > 0) (trackElapsedMs / trackDurationMs).toFloat() else 0f
        paint.color = 0xFF26263A.toInt()
        canvas.drawRect(dp(16f), height - dp(22f), width - dp(16f), height - dp(14f), paint)
        paint.color = 0xFF22D3EE.toInt()
        canvas.drawRect(dp(16f), height - dp(22f),
            dp(16f) + (width - dp(32f)) * frac.coerceIn(0f, 1f), height - dp(14f), paint)
    }

    private fun drawStimulus(canvas: Canvas) {
        val stim = ChoiceStimuli.LIST[stimIndex]
        val cx = width / 2f; val cy = height * 0.42f; val r = dp(84f)
        paint.color = stim.color; paint.alpha = 55
        canvas.drawCircle(cx, cy, r * 1.35f, paint); paint.alpha = 255
        paint.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r,
            stim.color, 0xFF8B5CF6.toInt(), Shader.TileMode.CLAMP)
        when (stim.shape) {
            0 -> canvas.drawCircle(cx, cy, r, paint)
            1 -> canvas.drawRoundRect(RectF(cx - r, cy - r, cx + r, cy + r), dp(18f), dp(18f), paint)
            2 -> {
                val p = Path()
                p.moveTo(cx, cy - r); p.lineTo(cx + r, cy + r * 0.85f); p.lineTo(cx - r, cy + r * 0.85f); p.close()
                canvas.drawPath(p, paint)
            }
            else -> {
                val p = Path()
                p.moveTo(cx, cy - r); p.lineTo(cx + r * 0.8f, cy); p.lineTo(cx, cy + r); p.lineTo(cx - r * 0.8f, cy); p.close()
                canvas.drawPath(p, paint)
            }
        }
        paint.shader = null
        if (tapsInWindow > 0) {
            textPaint.color = Color.WHITE; textPaint.textSize = dp(20f)
            canvas.drawText("•".repeat(tapsInWindow), cx, cy + r + dp(36f), textPaint)
        }
    }

    private fun drawGoNoGo(canvas: Canvas) {
        val cx = width / 2f; val cy = height * 0.42f; val r = dp(92f)
        val col = if (isGo) 0xFF22E58A.toInt() else 0xFFEF4444.toInt()
        paint.color = col; paint.alpha = 60
        canvas.drawCircle(cx, cy, r * 1.4f, paint); paint.alpha = 255
        paint.color = col
        canvas.drawCircle(cx, cy, r, paint)
        textPaint.color = 0xFF0B0B12.toInt(); textPaint.textSize = dp(40f); textPaint.isFakeBoldText = true
        canvas.drawText(if (isGo) "GO" else "STOP", cx, cy + dp(14f), textPaint)
        textPaint.isFakeBoldText = false
    }

    private fun drawPeripheral(canvas: Canvas) {
        // punkt fiksacji
        paint.color = 0xFF8B5CF6.toInt()
        canvas.drawCircle(width / 2f, height / 2f, dp(9f), paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(2f)
        paint.color = 0xFF4C1D95.toInt()
        canvas.drawCircle(width / 2f, height / 2f, dp(20f), paint)
        paint.style = Paint.Style.FILL
        if (phase == "flash") {
            paint.color = 0xFF22D3EE.toInt(); paint.alpha = sigAlpha
            canvas.drawCircle(sigX, sigY, dp(26f), paint)
            paint.alpha = sigAlpha / 3
            canvas.drawCircle(sigX, sigY, dp(46f), paint)
            paint.alpha = 255
        }
        if (phase == "feedback") {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(3f)
            paint.color = 0xFF22D3EE.toInt()
            canvas.drawCircle(sigX, sigY, dp(26f), paint)
            paint.style = Paint.Style.FILL
        }
    }

    private fun drawStroop(canvas: Canvas) {
        if (phase == "question" || phase == "feedback") {
            textPaint.color = stroopColors[stroopInk].second
            textPaint.textSize = dp(52f); textPaint.isFakeBoldText = true
            canvas.drawText(stroopColors[stroopWord].first, width / 2f, height * 0.34f, textPaint)
            textPaint.isFakeBoldText = false
            textPaint.color = 0xFFB8B8CC.toInt(); textPaint.textSize = dp(16f)
            canvas.drawText("Wskaż kolor tekstu", width / 2f, height * 0.34f + dp(36f), textPaint)
            val rects = stroopButtonRects()
            stroopOptions.forEachIndexed { i, colorIdx ->
                val rect = rects[i]
                paint.color = 0xFF1B1B2A.toInt()
                canvas.drawRoundRect(rect, dp(16f), dp(16f), paint)
                paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(2f)
                paint.color = stroopColors[colorIdx].second
                canvas.drawRoundRect(rect, dp(16f), dp(16f), paint)
                paint.style = Paint.Style.FILL
                textPaint.color = Color.WHITE; textPaint.textSize = dp(19f); textPaint.isFakeBoldText = true
                canvas.drawText(stroopColors[colorIdx].first, rect.centerX(), rect.centerY() + dp(7f), textPaint)
                textPaint.isFakeBoldText = false
            }
        }
        if (message.isNotEmpty()) {
            textPaint.color = messageColor; textPaint.textSize = dp(26f); textPaint.isFakeBoldText = true
            canvas.drawText(message, width / 2f, height * 0.55f, textPaint)
            textPaint.isFakeBoldText = false
        }
    }

    private fun drawRipples(canvas: Canvas) {
        val now = SystemClock.elapsedRealtimeNanos()
        for (r in ripples) {
            val age = (now - r.startNano) / 1_000_000f
            val frac = (age / 420f).coerceIn(0f, 1f)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(3f) * (1f - frac) + 1f
            paint.color = r.color
            paint.alpha = ((1f - frac) * 220).roundToInt()
            canvas.drawCircle(r.x, r.y, dp(18f) + frac * dp(52f), paint)
            paint.alpha = 255
            paint.style = Paint.Style.FILL
        }
    }
}
