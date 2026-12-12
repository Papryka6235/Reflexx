package pl.antoni.reflexx

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Czysta logika ReflexX — bez zależności od Androida (testowalna na JVM). */

data class ModeInfo(
    val id: String, val name: String, val short: String, val desc: String,
    val glyph: String, val color: Int, val lowerBetter: Boolean, val scoreUnit: String,
    val note: String = "", val color2: Int = 0xFF8B5CF6.toInt()
)

/** Spójna, szeroka paleta premium ReflexX (ciemne tło, neonowe akcenty). */
object Palette {
    val VIOLET = 0xFF8B5CF6.toInt(); val INDIGO = 0xFF6366F1.toInt()
    val CYAN = 0xFF22D3EE.toInt();   val BLUE = 0xFF38BDF8.toInt()
    val GREEN = 0xFF22E58A.toInt();  val LIME = 0xFFA3E635.toInt()
    val AMBER = 0xFFFBBF24.toInt();  val ORANGE = 0xFFFB923C.toInt()
    val PINK = 0xFFF472B6.toInt();   val MAGENTA = 0xFFE879F9.toInt()
    val TEAL = 0xFF2DD4BF.toInt();   val RED = 0xFFF87171.toInt()
    val GOLD = 0xFFFACC15.toInt()
    /** Gradienty kart/akcentów — pary kolorów. */
    val GRADIENTS = listOf(
        VIOLET to CYAN, INDIGO to MAGENTA, GREEN to TEAL, AMBER to ORANGE,
        PINK to VIOLET, BLUE to INDIGO, LIME to GREEN, ORANGE to PINK
    )
    /** Kolory poziomów trudności: łatwy / średni / trudny. */
    val DIFFICULTY = listOf(GREEN, AMBER, RED)
    /** Kolory serii wykresów. */
    val CHART = listOf(CYAN, MAGENTA, LIME, AMBER, BLUE, PINK, TEAL, ORANGE)
}

object Modes {
    val ALL = listOf(
        ModeInfo("reaction", "Reaction Time", "Szybkość reakcji na sygnał wzrokowy",
            "Czekaj na zielony sygnał i dotknij ekranu najszybciej, jak potrafisz. Kliknięcie przed sygnałem to falstart.",
            "⚡", 0xFF22E58A.toInt(), true, "ms", color2 = 0xFF2DD4BF.toInt()),
        ModeInfo("aim", "Aim Trainer", "Precyzyjne trafianie w cele",
            "Dotykaj pojawiające się cele. Po każdym trafieniu pojawia się kolejny — liczy się szybkość i celność.",
            "◎", 0xFF8B5CF6.toInt(), true, "ms", color2 = 0xFFE879F9.toInt()),
        ModeInfo("flick", "Flick Training", "Szybkie przenoszenie palca między celami",
            "Cele pojawiają się daleko od siebie i mają różne wielkości. Tryb precyzyjny używa małych celów.",
            "➤", 0xFF22D3EE.toInt(), true, "ms", color2 = 0xFF6366F1.toInt()),
        ModeInfo("tracking", "Tracking", "Śledzenie poruszającego się celu",
            "Utrzymuj palec na poruszającej się kulce. Zmienia kierunek, przyspiesza i zwalnia.",
            "◉", 0xFFF472B6.toInt(), false, "%", color2 = 0xFF8B5CF6.toInt()),
        ModeInfo("choice", "Choice Reaction", "Rozpoznawanie bodźców i reguł",
            "Każdy kolor i kształt ma swoją regułę: kliknij, kliknij dwa razy albo zignoruj. Reguły możesz zmienić przed startem.",
            "◆", 0xFFFBBF24.toInt(), true, "ms", color2 = 0xFFFB923C.toInt()),
        ModeInfo("gonogo", "Go / No-Go", "Kontrola reakcji",
            "Klikaj tylko przy zielonym sygnale. Czerwony sygnał oznacza: powstrzymaj się.",
            "●", 0xFFA3E635.toInt(), true, "ms", color2 = 0xFF22E58A.toInt()),
        ModeInfo("peripheral", "Peripheral Vision", "Uwaga przestrzenna poza centrum",
            "Patrz w punkt na środku ekranu. Krótkie sygnały pojawiają się z boku — wskaż, gdzie je widziałeś.",
            "✦", 0xFF60A5FA.toInt(), true, "ms",
            "To trening uwagi przestrzennej, a nie badanie medyczne wzroku.", color2 = 0xFF22D3EE.toInt()),
        ModeInfo("stroop", "Color / Stroop Focus", "Koncentracja i przetwarzanie informacji",
            "Wskaż kolor tekstu, a nie znaczenie słowa. Słowo „CZERWONY” może być napisane na zielono.",
            "Aa", 0xFFFB923C.toInt(), true, "ms", color2 = 0xFFF472B6.toInt()),
        ModeInfo("audio", "Audio Reaction", "Reakcja na sygnał dźwiękowy",
            "Czekaj na sygnał dźwiękowy i dotknij ekranu, gdy go usłyszysz.",
            "♪", 0xFF2DD4BF.toInt(), true, "ms",
            "Opóźnienie toru audio i sprzętu wpływa na pomiar — wynik nie jest laboratoryjnie dokładny.", color2 = 0xFF38BDF8.toInt())
    )
    fun byId(id: String): ModeInfo =
        ALL.firstOrNull { it.id == id.removeSuffix("_pro") } ?: ALL[0]
    fun isPro(id: String): Boolean = id.endsWith("_pro")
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

/** Jedno ćwiczenie we własnym (customowym) treningu użytkownika. */
data class CustomExercise(
    val mode: String,
    val difficulty: Int,   // 0 łatwy, 1 średni, 2 trudny
    val trials: Int,       // liczba prób/celów (tracking: 1 runda)
    val precision: Boolean = false
) {
    fun label(): String {
        val m = Modes.byId(mode)
        val diff = listOf("Łatwy", "Średni", "Trudny").getOrElse(difficulty) { "Średni" }
        val amount = if (mode == "tracking") "runda ${listOf(20, 30, 45).getOrElse(difficulty) { 30 }} s"
                     else "$trials prób"
        return "${m.name} • $diff • $amount" + if (precision) " • precyzyjny" else ""
    }
}

/** Własny plan treningowy utworzony przez użytkownika (bez gotowych planów). */
data class CustomPlan(val id: Long, val name: String, val exercises: List<CustomExercise>) {
    fun summary(): String = "${exercises.size} " + when (exercises.size) {
        1 -> "ćwiczenie"; 2, 3, 4 -> "ćwiczenia"; else -> "ćwiczeń"
    }
}

object CustomPlans {
    // Format zapisu (prefs): plany rozdzielone \n, pola |, ćwiczenia ;, pola ćwiczenia ,
    // Nazwa planu kodowana procentowo dla znaków specjalnych.
    private fun enc(s: String): String = s.replace("%", "%25").replace("|", "%7C")
        .replace(";", "%3B").replace("\n", "%0A")
    private fun dec(s: String): String = s.replace("%0A", "\n").replace("%3B", ";")
        .replace("%7C", "|").replace("%25", "%")

    fun encode(plans: List<CustomPlan>): String = plans.joinToString("\n") { plan ->
        val ex = plan.exercises.joinToString(";") {
            "${it.mode},${it.difficulty},${it.trials},${if (it.precision) 1 else 0}"
        }
        "${plan.id}|${enc(plan.name)}|$ex"
    }

    fun decode(raw: String): List<CustomPlan> {
        if (raw.isBlank()) return emptyList()
        return raw.lines().mapNotNull { line ->
            val parts = line.split("|")
            if (parts.size < 3) return@mapNotNull null
            val id = parts[0].toLongOrNull() ?: return@mapNotNull null
            val exercises = parts[2].split(";").filter { it.isNotBlank() }.mapNotNull { e ->
                val f = e.split(",")
                if (f.size < 3) return@mapNotNull null
                val mode = f[0]
                if (Modes.ALL.none { it.id == mode }) return@mapNotNull null
                CustomExercise(
                    mode = mode,
                    difficulty = (f[1].toIntOrNull() ?: 1).coerceIn(0, 2),
                    trials = (f[2].toIntOrNull() ?: 10).coerceIn(1, 200),
                    precision = f.getOrNull(3) == "1"
                )
            }
            CustomPlan(id, dec(parts[1]).ifBlank { "Mój trening" }, exercises)
        }
    }

    /** Przesunięcie ćwiczenia w kolejności; zwraca nową listę (bez zmian poza zakresem). */
    fun move(exercises: List<CustomExercise>, index: Int, delta: Int): List<CustomExercise> {
        val target = index + delta
        if (index !in exercises.indices || target !in exercises.indices) return exercises
        val out = exercises.toMutableList()
        val item = out.removeAt(index); out.add(target, item)
        return out
    }
}

/** Wariant premium trybu — odblokowywany reklamą na 12 h. */
data class PremiumMode(
    val id: String, val baseMode: String, val name: String, val desc: String,
    val trials: Int
)

object Premium {
    const val UNLOCK_MS: Long = 12L * 60 * 60 * 1000
    val MODES = listOf(
        PremiumMode("reaction_pro", "reaction", "Reaction Pro",
            "Krótsze oczekiwanie i okno odpowiedzi 600 ms — spóźniona reakcja to błąd.", 15),
        PremiumMode("aim_pro", "aim", "Aim Pro",
            "Mniejsze cele, które znikają po 900 ms. Liczy się refleks i celność.", 30),
        PremiumMode("flick_pro", "flick", "Flick Pro",
            "Bardzo małe cele daleko od siebie i limit 1,2 s na cel.", 25),
        PremiumMode("tracking_pro", "tracking", "Tracking Pro",
            "Szybsza, mniejsza i bardziej nieregularna kulka przez 45 s.", 1),
        PremiumMode("stroop_pro", "stroop", "Stroop Pro",
            "8 kolorów i krótszy limit czasu na odpowiedź.", 25),
        PremiumMode("peripheral_pro", "peripheral", "Peripheral Pro",
            "Słabsze i krótsze sygnały boczne, dokładniejsze wskazanie.", 15)
    )
    fun byId(id: String): PremiumMode? = MODES.firstOrNull { it.id == id }
    fun isActive(untilMs: Long, nowMs: Long): Boolean = untilMs > nowMs
    fun remainingMs(untilMs: Long, nowMs: Long): Long = max(0L, untilMs - nowMs)
    /** Nowe wygaśnięcie po obejrzeniu reklamy: 12 h od teraz (nie sumuje się). */
    fun unlockUntil(nowMs: Long): Long = nowMs + UNLOCK_MS
    fun remainingLabel(untilMs: Long, nowMs: Long): String {
        val ms = remainingMs(untilMs, nowMs)
        if (ms <= 0) return "nieaktywne"
        val totalMin = (ms + 59999) / 60000
        val h = totalMin / 60; val m = totalMin % 60
        return if (h > 0) "jeszcze $h h ${m} min" else "jeszcze $m min"
    }
}

/** Dodatkowe statystyki premium — wyłącznie z realnych danych użytkownika. */
object PremiumStats {
    /** Spójność wyników trybu: odchylenie / średnia w % (mniej = stabilniej). */
    fun consistencyPct(scores: List<Double>): Double {
        val xs = scores.filter { it > 0 }
        if (xs.size < 2) return 0.0
        val m = Stats.mean(xs)
        return if (m <= 0) 0.0 else Stats.stdDev(xs) * 100.0 / m
    }
    fun consistencyLabel(pct: Double): String = when {
        pct <= 0 -> "za mało danych"
        pct < 8 -> "bardzo stabilne wyniki"
        pct < 15 -> "stabilne wyniki"
        pct < 25 -> "umiarkowany rozrzut"
        else -> "duży rozrzut — warto trenować regularnie"
    }
    /** Średnia z okresu [fromMs, toMs). */
    fun avgInRange(sessions: List<SessionResult>, mode: String,
                   fromMs: Long, toMs: Long): Double {
        val xs = sessions.filter { it.mode == mode && it.ts in fromMs until toMs && it.score > 0 }
            .map { it.score }
        return if (xs.isEmpty()) 0.0 else Stats.mean(xs)
    }
    /** Rozkład celności sesji w przedziałach <50, 50–69, 70–84, 85–94, 95–100. */
    fun accuracyDistribution(sessions: List<SessionResult>): List<Int> {
        val buckets = IntArray(5)
        for (s in sessions) {
            val i = when {
                s.accuracy < 50 -> 0; s.accuracy < 70 -> 1; s.accuracy < 85 -> 2
                s.accuracy < 95 -> 3; else -> 4
            }
            buckets[i]++
        }
        return buckets.toList()
    }
    /** difficulty -> (średnia celność, liczba sesji). */
    fun byDifficulty(sessions: List<SessionResult>): Map<String, Pair<Double, Int>> =
        sessions.groupBy { it.difficulty }.mapValues { (_, rows) ->
            Stats.mean(rows.map { it.accuracy }) to rows.size
        }
    /** Najdłuższa seria kolejnych dni z treningiem w historii. */
    fun longestStreak(dayKeys: Set<Long>): Int {
        if (dayKeys.isEmpty()) return 0
        var best = 1
        for (day in dayKeys) {
            if (!dayKeys.contains(day - 1)) {
                var len = 1; var d = day
                while (dayKeys.contains(d + 1)) { d++; len++ }
                if (len > best) best = len
            }
        }
        return best
    }
    /** Aktywność wg dnia tygodnia: indeks 0=poniedziałek … 6=niedziela. */
    fun weekdayActivity(dayKeys: Collection<Long>): List<Int> {
        val counts = IntArray(7)
        for (day in dayKeys) {
            // dzień epoki 0 = czwartek; przesunięcie tak, by 0 = poniedziałek
            val idx = Math.floorMod(day + 3, 7L).toInt()
            counts[idx]++
        }
        return counts.toList()
    }
    fun bestSession(sessions: List<SessionResult>, mode: String): SessionResult? {
        val rows = sessions.filter { it.mode == mode && it.score > 0 }
        if (rows.isEmpty()) return null
        return if (Modes.byId(mode).lowerBetter) rows.minByOrNull { it.score }
               else rows.maxByOrNull { it.score }
    }
    fun worstSession(sessions: List<SessionResult>, mode: String): SessionResult? {
        val rows = sessions.filter { it.mode == mode && it.score > 0 }
        if (rows.isEmpty()) return null
        return if (Modes.byId(mode).lowerBetter) rows.maxByOrNull { it.score }
               else rows.minByOrNull { it.score }
    }
}

/** Rekomendacja Premium: które ćwiczenie warto robić częściej. */
data class Recommendation(
    val modeId: String,
    val reason: String,
    val enoughData: Boolean,
    val points: Double
)

/**
 * Inteligentna rekomendacja ćwiczenia (Premium) — wyłącznie z realnej
 * historii użytkownika, liczona na bieżąco przy wejściu na ekran.
 *
 * Punktacja per tryb (sesje Pro liczą się do trybu bazowego):
 *  - słabość: ostatnie wyniki (do 3 sesji) gorsze od własnej średniej
 *    trybu — 1,5 pkt za każdy % pogorszenia,
 *  - spadek formy: druga połowa historii gorsza od pierwszej
 *    (stagnacja/spadek) — 1 pkt za % (maks. 25 pkt),
 *  - dawno nie ćwiczony: 2 pkt za dzień od ostatniej sesji (maks. 28 pkt),
 *  - rzadkość: do 12 pkt, im mniej sesji względem najczęstszego trybu,
 *  - nigdy nie ćwiczony: +18 pkt (słaby/spadkowy tryb może go przebić).
 * Remis rozstrzyga: mniej sesji, starsza ostatnia sesja, kolejność trybów.
 * Za mało danych (<6 sesji lub <3 tryby): polecany jest tryb najmniej
 * ćwiczony z uczciwą adnotacją, bez wymyślonych liczb.
 */
object Recommender {
    private const val DAY_MS = 86400000L

    private data class Row(
        val mode: ModeInfo, val count: Int, val lastTs: Long,
        val daysSince: Long, val pctWorse: Double, val trendWorse: Double,
        val points: Double
    )

    private fun pctWorse(lowerBetter: Boolean, value: Double, reference: Double): Double {
        if (value <= 0 || reference <= 0) return 0.0
        return if (lowerBetter) (value - reference) * 100.0 / reference
               else (reference - value) * 100.0 / reference
    }

    fun recommend(sessions: List<SessionResult>, nowMs: Long): Recommendation {
        val byMode = sessions.filter { it.score > 0 }
            .groupBy { it.mode.removeSuffix("_pro") }
        val total = byMode.values.sumOf { it.size }
        val triedModes = byMode.keys.count { id -> Modes.ALL.any { it.id == id } }
        val maxCount = max(1, byMode.values.maxOfOrNull { it.size } ?: 0)

        val rows = Modes.ALL.map { mode ->
            val rowsAsc = (byMode[mode.id] ?: emptyList()).sortedBy { it.ts }
            val scores = rowsAsc.map { it.score }
            val count = scores.size
            val lastTs = rowsAsc.lastOrNull()?.ts ?: 0L
            val daysSince = if (lastTs <= 0) Long.MAX_VALUE / 2
                else max(0L, (nowMs - lastTs) / DAY_MS)
            val avg = Stats.mean(scores)
            val recent = scores.takeLast(3)
            val worse = if (count >= 2) pctWorse(mode.lowerBetter, Stats.mean(recent), avg) else 0.0
            val trend = if (count >= 4) {
                val half = count / 2
                pctWorse(mode.lowerBetter,
                    Stats.mean(scores.drop(half)), Stats.mean(scores.take(half)))
            } else 0.0
            var pts = 0.0
            pts += max(0.0, worse) * 1.5
            pts += min(25.0, max(0.0, trend))
            pts += if (count == 0) 18.0 else min(14L, daysSince) * 2.0
            pts += (maxCount - count).toDouble() / maxCount * 12.0
            Row(mode, count, lastTs, daysSince, worse, trend, pts)
        }

        if (total < 6 || triedModes < 3) {
            // Za mało danych: najmniej ćwiczony (nigdy = 0 sesji wygrywa),
            // przy remisie starsza ostatnia sesja, potem kolejność trybów.
            val pick = rows.sortedWith(
                compareBy<Row> { it.count }
                    .thenBy { it.lastTs }
                    .thenBy { Modes.ALL.indexOf(it.mode) }
            ).first()
            val reason = if (pick.count == 0)
                "Za mało danych na pełną analizę. Zrób testy bazowe w kilku " +
                "trybach — zacznij od ${pick.mode.name}, którego jeszcze nie ćwiczyłeś."
            else
                "Za mało danych na pełną analizę. Zrób testy bazowe w kilku " +
                "trybach — ${pick.mode.name} ćwiczyłeś dotąd najrzadziej " +
                "(${pick.count} ${if (pick.count == 1) "sesja" else "sesje"})."
            return Recommendation(pick.mode.id, reason, enoughData = false, points = pick.points)
        }

        val pick = rows.sortedWith(
            compareByDescending<Row> { it.points }
                .thenBy { it.count }
                .thenBy { it.lastTs }
                .thenBy { Modes.ALL.indexOf(it.mode) }
        ).first()

        val parts = mutableListOf<String>()
        if (pick.count == 0) {
            parts += "jeszcze go nie ćwiczyłeś, a inne tryby masz już opanowane"
        } else {
            if (pick.pctWorse >= 5)
                parts += "ostatnie wyniki są o ${pick.pctWorse.roundToInt()}% słabsze " +
                    "od Twojej średniej w tym trybie"
            if (pick.trendWorse >= 5)
                parts += "forma spada o ${pick.trendWorse.roundToInt()}% względem " +
                    "wcześniejszych sesji"
            if (pick.daysSince >= 3)
                parts += "nie ćwiczyłeś go od ${pick.daysSince} " +
                    if (pick.daysSince == 1L) "dnia" else "dni"
            if (pick.count * 2 <= maxCount)
                parts += "ćwiczyłeś go tylko ${pick.count} " +
                    if (pick.count == 1) "raz" else "razy"
            if (parts.isEmpty())
                parts += "to obecnie Twój najsłabszy punkt względem własnej średniej"
        }
        val reason = "Polecamy częściej: ${pick.mode.name} — " +
            parts.joinToString(" i ") + "."
        return Recommendation(pick.mode.id, reason, enoughData = true, points = pick.points)
    }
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
