package pl.antoni.reflexx

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Czysta logika ReflexX — bez zależności od Androida (testowalna na JVM). */

data class ModeInfo(
    val id: String, val name: String, val short: String, val desc: String,
    val glyph: String, val color: Int, val lowerBetter: Boolean, val scoreUnit: String,
    val note: String = ""
)

object Modes {
    val ALL = listOf(
        ModeInfo("reaction", "Reaction Time", "Szybkość reakcji na sygnał wzrokowy",
            "Czekaj na zielony sygnał i dotknij ekranu najszybciej, jak potrafisz. Kliknięcie przed sygnałem to falstart.",
            "⚡", 0xFF22E58A.toInt(), true, "ms"),
        ModeInfo("aim", "Aim Trainer", "Precyzyjne trafianie w cele",
            "Dotykaj pojawiające się cele. Po każdym trafieniu pojawia się kolejny — liczy się szybkość i celność.",
            "◎", 0xFF8B5CF6.toInt(), true, "ms"),
        ModeInfo("flick", "Flick Training", "Szybkie przenoszenie palca między celami",
            "Cele pojawiają się daleko od siebie i mają różne wielkości. Tryb precyzyjny używa małych celów.",
            "➤", 0xFF22D3EE.toInt(), true, "ms"),
        ModeInfo("tracking", "Tracking", "Śledzenie poruszającego się celu",
            "Utrzymuj palec na poruszającej się kulce. Zmienia kierunek, przyspiesza i zwalnia.",
            "◉", 0xFFF472B6.toInt(), false, "%"),
        ModeInfo("choice", "Choice Reaction", "Rozpoznawanie bodźców i reguł",
            "Każdy kolor i kształt ma swoją regułę: kliknij, kliknij dwa razy albo zignoruj. Reguły możesz zmienić przed startem.",
            "◆", 0xFFFACC15.toInt(), true, "ms"),
        ModeInfo("gonogo", "Go / No-Go", "Kontrola reakcji",
            "Klikaj tylko przy zielonym sygnale. Czerwony sygnał oznacza: powstrzymaj się.",
            "●", 0xFF34D399.toInt(), true, "ms"),
        ModeInfo("peripheral", "Peripheral Vision", "Uwaga przestrzenna poza centrum",
            "Patrz w punkt na środku ekranu. Krótkie sygnały pojawiają się z boku — wskaż, gdzie je widziałeś.",
            "✦", 0xFF60A5FA.toInt(), true, "ms",
            "To trening uwagi przestrzennej, a nie badanie medyczne wzroku."),
        ModeInfo("stroop", "Color / Stroop Focus", "Koncentracja i przetwarzanie informacji",
            "Wskaż kolor tekstu, a nie znaczenie słowa. Słowo „CZERWONY” może być napisane na zielono.",
            "Aa", 0xFFFB923C.toInt(), true, "ms"),
        ModeInfo("audio", "Audio Reaction", "Reakcja na sygnał dźwiękowy",
            "Czekaj na sygnał dźwiękowy i dotknij ekranu, gdy go usłyszysz.",
            "♪", 0xFF2DD4BF.toInt(), true, "ms",
            "Opóźnienie toru audio i sprzętu wpływa na pomiar — wynik nie jest laboratoryjnie dokładny.")
    )
    fun byId(id: String): ModeInfo = ALL.firstOrNull { it.id == id } ?: ALL[0]
}

/** Wynik jednej rundy — zapisywany w bazie i pokazywany na podsumowaniu. */
data class SessionResult(
    val mode: String,
    val ts: Long,
    val durationMs: Long,
    val score: Double,          // wynik główny trybu (ms albo % dla Trackingu)
    val avgMs: Double,
    val medianMs: Double,
    val bestMs: Double,
    val worstMs: Double,
    val hits: Int,
    val errors: Int,
    val accuracy: Double,       // 0..100
    val xp: Int,
    val difficulty: String,
    val detail: String
)

object Stats {
    fun mean(xs: List<Double>): Double = if (xs.isEmpty()) 0.0 else xs.sum() / xs.size
    fun median(xs: List<Double>): Double {
        if (xs.isEmpty()) return 0.0
        val s = xs.sorted(); val n = s.size
        return if (n % 2 == 1) s[n / 2] else (s[n / 2 - 1] + s[n / 2]) / 2.0
    }
    fun accuracy(hits: Int, errors: Int): Double {
        val total = hits + errors
        return if (total <= 0) 0.0 else hits * 100.0 / total
    }
    fun stdDev(xs: List<Double>): Double {
        if (xs.size < 2) return 0.0
        val m = mean(xs)
        return sqrt(xs.sumOf { (it - m) * (it - m) } / xs.size)
    }
    /** Ocena czasu reakcji — opisowa, bez obietnic zdrowotnych. */
    fun reactionLabel(ms: Double): String = when {
        ms <= 0 -> "—"
        ms < 180 -> "Bardzo szybko"
        ms < 230 -> "Szybko"
        ms < 280 -> "Dobrze"
        ms < 350 -> "Przeciętnie"
        else -> "Do poprawy — trenuj dalej"
    }
}

object Xp {
    /** XP nagradza poprawność i ukończenie rundy, nie samą szybkość. */
    fun forSession(hits: Int, errors: Int, accuracy: Double, durationMs: Long, completed: Boolean): Int {
        var xp = hits * 2
        xp += when {
            accuracy >= 95 -> 25; accuracy >= 90 -> 18; accuracy >= 80 -> 12
            accuracy >= 65 -> 7; accuracy >= 50 -> 3; else -> 0
        }
        if (completed) xp += 10
        xp += min(20, (durationMs / 30000).toInt() * 2) // do +20 za dłuższy trening
        if (errors > hits && hits > 0) xp = (xp * 0.6).roundToInt()
        return max(1, xp)
    }
    /** Próg XP dla poziomu n (poziom 1 = 0 XP). */
    fun thresholdForLevel(level: Int): Int {
        val n = max(1, level) - 1
        return n * n * 60 + n * 140
    }
    fun levelForXp(xp: Int): Int {
        var level = 1
        while (thresholdForLevel(level + 1) <= xp) level++
        return level
    }
    /** Postęp w obrębie bieżącego poziomu 0..1. */
    fun levelProgress(xp: Int): Double {
        val level = levelForXp(xp)
        val cur = thresholdForLevel(level); val next = thresholdForLevel(level + 1)
        if (next <= cur) return 0.0
        return ((xp - cur).toDouble() / (next - cur)).coerceIn(0.0, 1.0)
    }
    fun levelTitle(level: Int): String = when {
        level >= 20 -> "Mistrz refleksu"
        level >= 15 -> "Elita"
        level >= 10 -> "Ekspert"
        level >= 7 -> "Zaawansowany"
        level >= 5 -> "Sprawny"
        level >= 3 -> "Rozgrzany"
        level >= 2 -> "Początkujący+"
        else -> "Początkujący"
    }
}

object Streaks {
    /** Seria dni z treningiem, licząc od dziś (lub wczoraj, jeśli dziś jeszcze nie trenowano). */
    fun currentStreak(dayKeys: Set<Long>, todayKey: Long): Int {
        var start = when {
            dayKeys.contains(todayKey) -> todayKey
            dayKeys.contains(todayKey - 1) -> todayKey - 1
            else -> return 0
        }
        var streak = 0
        while (dayKeys.contains(start)) { streak++; start-- }
        return streak
    }
    fun dayKey(tsMillis: Long, zoneOffsetMs: Long): Long =
        Math.floorDiv(tsMillis + zoneOffsetMs, 86400000L)
}

data class Badge(val id: String, val name: String, val desc: String, val glyph: String)

object Badges {
    val ALL = listOf(
        Badge("first10", "Pierwsze 10 trafień", "Zdobądź łącznie 10 trafień", "🎯"),
        Badge("hits100", "100 poprawnych reakcji", "Zdobądź łącznie 100 trafień", "💯"),
        Badge("hits500", "500 trafień", "Zdobądź łącznie 500 trafień", "🏹"),
        Badge("acc90", "90% celności", "Ukończ rundę z celnością co najmniej 90%", "✨"),
        Badge("fast200", "Reakcja poniżej 200 ms", "Średnia Reaction Time poniżej 200 ms", "⚡"),
        Badge("record", "Nowy rekord", "Pobij własny rekord w dowolnym trybie", "🏆"),
        Badge("streak3", "3 dni z rzędu", "Trenuj 3 dni pod rząd", "🔥"),
        Badge("streak7", "7 dni regularnego treningu", "Trenuj 7 dni pod rząd", "📅"),
        Badge("sessions10", "10 sesji", "Ukończ 10 sesji treningowych", "🧭"),
        Badge("sessions50", "50 sesji", "Ukończ 50 sesji treningowych", "🚀"),
        Badge("tracking80", "Śledzenie 80%", "Utrzymaj kontakt w Trackingu przez 80% czasu", "◉"),
        Badge("allmodes", "Wszystkie tryby", "Zagraj w każdy z 9 trybów", "🧩")
    )
    /** Które odznaki są spełnione na podstawie zagregowanych danych. */
    fun earned(totalHits: Int, bestAccuracy: Double, bestReactionAvg: Double,
               streak: Int, sessions: Int, bestTracking: Double,
               modesPlayed: Int, hasRecord: Boolean): Set<String> {
        val out = mutableSetOf<String>()
        if (totalHits >= 10) out += "first10"
        if (totalHits >= 100) out += "hits100"
        if (totalHits >= 500) out += "hits500"
        if (bestAccuracy >= 90) out += "acc90"
        if (bestReactionAvg in 1.0..199.9) out += "fast200"
        if (hasRecord) out += "record"
        if (streak >= 3) out += "streak3"
        if (streak >= 7) out += "streak7"
        if (sessions >= 10) out += "sessions10"
        if (sessions >= 50) out += "sessions50"
        if (bestTracking >= 80) out += "tracking80"
        if (modesPlayed >= 9) out += "allmodes"
        return out
    }
}

data class PlanStep(val mode: String, val minutes: Int, val reason: String)

object Plan {
    /** Plan startowy 15 min wg briefu — gdy brak danych o wynikach. */
    fun starter(): List<PlanStep> = listOf(
        PlanStep("reaction", 3, "Rozgrzewka i pomiar bazowy"),
        PlanStep("aim", 4, "Celność i szybkość trafiania"),
        PlanStep("flick", 3, "Przenoszenie palca między celami"),
        PlanStep("choice", 3, "Rozpoznawanie bodźców"),
        PlanStep("tracking", 2, "Śledzenie ruchu")
    )

    /**
     * Plan dobrany do najsłabszych trybów. Słabość = niska celność i wolny czas
     * względem pozostałych trybów użytkownika (tylko realne dane, bez norm zewnętrznych).
     * perMode: mode -> (średnia celność, średni czas ms, liczba sesji)
     */
    fun personalized(perMode: Map<String, Triple<Double, Double, Int>>): List<PlanStep> {
        val played = perMode.filter { it.value.third > 0 }
        if (played.size < 3) return starter()
        val accs = played.values.map { it.first }
        val times = played.values.map { it.second }.filter { it > 0 }
        val accMin = accs.minOrNull() ?: 0.0; val accMax = accs.maxOrNull() ?: 100.0
        val tMin = times.minOrNull() ?: 0.0; val tMax = times.maxOrNull() ?: 1.0
        fun weakness(mode: String): Double {
            val (acc, time, _) = played[mode] ?: return 0.5 // niegrany tryb: średni priorytet
            val accWeak = if (accMax > accMin) 1.0 - (acc - accMin) / (accMax - accMin) else 0.5
            val timeWeak = if (tMax > tMin && time > 0) (time - tMin) / (tMax - tMin) else 0.5
            return accWeak * 0.6 + timeWeak * 0.4
        }
        val ranked = Modes.ALL.map { it.id }.sortedByDescending { weakness(it) }
        val minutes = listOf(4, 4, 3, 2, 2) // razem 15 min
        return ranked.take(5).mapIndexed { i, mode ->
            val playedMode = played.containsKey(mode)
            PlanStep(mode, minutes[i],
                if (playedMode) "Jeden z Twoich słabszych trybów wg ostatnich wyników"
                else "Tryb jeszcze nietrenowany — warto go poznać")
        }
    }
    fun totalMinutes(steps: List<PlanStep>): Int = steps.sumOf { it.minutes }
}

object Fmt {
    fun ms(v: Double): String = if (v <= 0) "—" else "${v.roundToInt()} ms"
    fun pct(v: Double): String = "${v.roundToInt()}%"
    fun score(mode: String, v: Double): String =
        if (Modes.byId(mode).lowerBetter) ms(v) else pct(v)
    fun duration(ms: Long): String {
        val s = ms / 1000
        return if (s < 60) "$s s" else "${s / 60} min ${s % 60} s"
    }
    fun signedDelta(mode: String, current: Double, previous: Double): String {
        if (previous <= 0 || current <= 0) return "brak poprzedniej próby"
        val d = current - previous
        val unit = Modes.byId(mode).scoreUnit
        val better = if (Modes.byId(mode).lowerBetter) d < 0 else d > 0
        val sign = if (d > 0) "+" else ""
        return when {
            d == 0.0 -> "tak samo jak poprzednio"
            better -> "$sign${d.roundToInt()} $unit lepiej niż poprzednio"
            else -> "$sign${d.roundToInt()} $unit gorzej niż poprzednio"
        }
    }
    fun csvEscape(s: String): String =
        if (s.contains(',') || s.contains('"') || s.contains('\n'))
            "\"" + s.replace("\"", "\"\"") + "\"" else s
}
