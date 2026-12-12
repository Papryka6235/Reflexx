package pl.antoni.reflexx

import kotlin.math.abs

var ok = 0; var fail = 0
fun check(name: String, cond: Boolean) {
    if (cond) { ok++; println("OK   $name") } else { fail++; println("FAIL $name") }
}
fun approx(a: Double, b: Double) = abs(a - b) < 0.001

fun main() {
    // statystyki
    check("mean pusta = 0", Stats.mean(emptyList()) == 0.0)
    check("mean", approx(Stats.mean(listOf(200.0, 300.0, 400.0)), 300.0))
    check("median nieparzysta", approx(Stats.median(listOf(300.0, 200.0, 250.0)), 250.0))
    check("median parzysta", approx(Stats.median(listOf(200.0, 300.0)), 250.0))
    check("median pusta = 0", Stats.median(emptyList()) == 0.0)
    check("accuracy 9/10", approx(Stats.accuracy(9, 1), 90.0))
    check("accuracy 0/0 = 0 (bez dzielenia przez zero)", Stats.accuracy(0, 0) == 0.0)
    check("stdDev jedna wartosc = 0", Stats.stdDev(listOf(5.0)) == 0.0)
    check("reactionLabel 247", Stats.reactionLabel(247.0) == "Dobrze")
    check("reactionLabel 0", Stats.reactionLabel(0.0) == "—")

    // tryby
    check("9 trybów", Modes.ALL.size == 9)
    check("unikalne id trybów", Modes.ALL.map { it.id }.toSet().size == 9)
    check("tracking wyżej=lepiej", !Modes.byId("tracking").lowerBetter)
    check("nieznany tryb -> pierwszy", Modes.byId("xyz").id == "reaction")

    // XP i poziomy
    check("XP min 1", Xp.forSession(0, 5, 0.0, 1000, false) >= 1)
    check("XP celność nagradzana",
        Xp.forSession(10, 0, 100.0, 60000, true) > Xp.forSession(10, 10, 50.0, 60000, true))
    check("poziom 1 przy 0 XP", Xp.levelForXp(0) == 1)
    check("próg poziomu 2", Xp.levelForXp(Xp.thresholdForLevel(2)) == 2)
    check("poziom rośnie monotonicznie",
        (0..5000 step 250).map { Xp.levelForXp(it) }.zipWithNext().all { (a, b) -> b >= a })
    check("levelProgress w 0..1", Xp.levelProgress(123) in 0.0..1.0)
    check("levelProgress na progu = 0", approx(Xp.levelProgress(Xp.thresholdForLevel(3)), 0.0))

    // serie dni
    check("streak dziś+2 wstecz", Streaks.currentStreak(setOf(10L, 9L, 8L, 5L), 10L) == 3)
    check("streak tylko wczoraj", Streaks.currentStreak(setOf(9L, 8L), 10L) == 2)
    check("streak brak = 0", Streaks.currentStreak(setOf(5L), 10L) == 0)
    check("streak pusto = 0", Streaks.currentStreak(emptySet(), 10L) == 0)

    // odznaki
    val none = Badges.earned(0, 0.0, 0.0, 0, 0, 0.0, 0, false)
    check("brak odznak na starcie", none.isEmpty())
    val some = Badges.earned(120, 92.0, 190.0, 7, 12, 85.0, 9, true)
    check("odznaki: 100 trafień", "hits100" in some)
    check("odznaki: 90% celności", "acc90" in some)
    check("odznaki: szybka reakcja", "fast200" in some)
    check("odznaki: 7 dni", "streak7" in some)
    check("odznaki: wszystkie tryby", "allmodes" in some)
    check("odznaki: brak 500", "hits500" !in some)
    check("reakcja 0 nie daje odznaki fast200",
        "fast200" !in Badges.earned(0, 0.0, 0.0, 0, 0, 0.0, 0, false))

    // własne plany customowe
    val plan1 = CustomPlan(100L, "Poranny | refleks; 1", listOf(
        CustomExercise("reaction", 1, 10),
        CustomExercise("flick", 2, 25, precision = true),
        CustomExercise("tracking", 0, 1)
    ))
    val plan2 = CustomPlan(200L, "Wieczór", listOf(CustomExercise("stroop", 2, 20)))
    val decoded = CustomPlans.decode(CustomPlans.encode(listOf(plan1, plan2)))
    check("plany: zapis/odczyt liczba", decoded.size == 2)
    check("plany: nazwa ze znakami specjalnymi", decoded[0].name == plan1.name)
    check("plany: kolejność ćwiczeń zachowana",
        decoded[0].exercises.map { it.mode } == listOf("reaction", "flick", "tracking"))
    check("plany: precyzyjny zachowany", decoded[0].exercises[1].precision)
    check("plany: trudność i próby zachowane",
        decoded[0].exercises[1].difficulty == 2 && decoded[0].exercises[1].trials == 25)
    check("plany: pusto = brak planów", CustomPlans.decode("").isEmpty())
    check("plany: śmieci pomijane", CustomPlans.decode("xyz\n1|a|nieznany,1,5").first().exercises.isEmpty())
    val moved = CustomPlans.move(plan1.exercises, 0, 1)
    check("plany: przesunięcie w dół", moved.map { it.mode } == listOf("flick", "reaction", "tracking"))
    check("plany: przesunięcie poza zakres bez zmian",
        CustomPlans.move(plan1.exercises, 0, -1) == plan1.exercises)
    check("plany: etykieta ćwiczenia", plan1.exercises[2].label().contains("20 s"))

    // premium 12 h
    val now = 1_700_000_000_000L
    check("premium: aktywne po odblokowaniu", Premium.isActive(Premium.unlockUntil(now), now))
    check("premium: wygasa po 12 h", !Premium.isActive(Premium.unlockUntil(now), now + Premium.UNLOCK_MS))
    check("premium: aktywne minutę przed końcem",
        Premium.isActive(Premium.unlockUntil(now), now + Premium.UNLOCK_MS - 60000))
    check("premium: remaining 0 po wygaśnięciu",
        Premium.remainingMs(now, now + 1000) == 0L)
    check("premium: etykieta 12 h", Premium.remainingLabel(Premium.unlockUntil(now), now).contains("12 h"))
    check("premium: 6 trybów Pro", Premium.MODES.size == 6)
    check("premium: tryby Pro mają bazę",
        Premium.MODES.all { pm -> Modes.ALL.any { it.id == pm.baseMode } })
    check("tryb Pro rozpoznawany", Modes.isPro("aim_pro") && Modes.byId("aim_pro").id == "aim")

    // statystyki premium
    fun sess(mode: String, ts: Long, score: Double, acc: Double, diff: String = "Średni") =
        SessionResult(mode, ts, 60000, score, score, score, score, score, 10, 2, acc, 20, diff, "")
    check("spójność: stałe wyniki = 0%", approx(PremiumStats.consistencyPct(listOf(250.0, 250.0, 250.0)), 0.0))
    check("spójność: rozrzut > 0", PremiumStats.consistencyPct(listOf(200.0, 300.0)) > 15)
    check("spójność: jedna sesja = 0", PremiumStats.consistencyPct(listOf(250.0)) == 0.0)
    val sessions = listOf(
        sess("reaction", now - 86400000, 240.0, 96.0),
        sess("reaction", now - 10L * 86400000, 280.0, 88.0),
        sess("tracking", now - 86400000, 82.0, 82.0, "Trudny"),
        sess("aim", now - 86400000, 500.0, 45.0, "Łatwy")
    )
    check("trend: średnia 7 dni", approx(
        PremiumStats.avgInRange(sessions, "reaction", now - 7L * 86400000, now + 1), 240.0))
    check("trend: średnia wcześniejsza", approx(
        PremiumStats.avgInRange(sessions, "reaction", now - 30L * 86400000, now - 7L * 86400000), 280.0))
    check("trend: brak danych = 0",
        PremiumStats.avgInRange(sessions, "stroop", 0, now + 1) == 0.0)
    val dist = PremiumStats.accuracyDistribution(sessions)
    check("rozkład celności suma", dist.sum() == sessions.size)
    check("rozkład celności przedziały", dist == listOf(1, 0, 1, 1, 1))
    val byDiff = PremiumStats.byDifficulty(sessions)
    check("celność wg trudności", byDiff["Trudny"]?.second == 1 && byDiff["Średni"]?.second == 2)
    check("najdłuższa seria", PremiumStats.longestStreak(setOf(1L, 2L, 3L, 7L, 8L)) == 3)
    check("najdłuższa seria pusto", PremiumStats.longestStreak(emptySet()) == 0)
    // dzień epoki 0 = czwartek -> indeks 3 (pon=0)
    check("dzień tygodnia: epoka = czwartek", PremiumStats.weekdayActivity(listOf(0L))[3] == 1)
    check("dzień tygodnia: poniedziałek", PremiumStats.weekdayActivity(listOf(4L))[0] == 1)
    check("najlepsza sesja reaction (mniej=lepiej)",
        PremiumStats.bestSession(sessions, "reaction")?.score == 240.0)
    check("najgorsza sesja reaction",
        PremiumStats.worstSession(sessions, "reaction")?.score == 280.0)
    check("najlepsza sesja tracking (więcej=lepiej)",
        PremiumStats.bestSession(sessions, "tracking")?.score == 82.0)
    check("brak sesji trybu = null", PremiumStats.bestSession(sessions, "stroop") == null)

    // formatowanie
    check("Fmt.ms 247.4", Fmt.ms(247.4) == "247 ms")
    check("Fmt.ms 0 = —", Fmt.ms(0.0) == "—")
    check("Fmt.score tracking %", Fmt.score("tracking", 83.6) == "84%")
    check("Fmt.duration", Fmt.duration(125000) == "2 min 5 s")
    check("delta lepiej (mniej ms)", Fmt.signedDelta("reaction", 240.0, 260.0).contains("lepiej"))
    check("delta gorzej (mniej %)", Fmt.signedDelta("tracking", 70.0, 80.0).contains("gorzej"))
    check("delta brak poprzedniej", Fmt.signedDelta("reaction", 240.0, 0.0).contains("brak"))
    check("csv escape", Fmt.csvEscape("a,\"b\"") == "\"a,\"\"b\"\"\"")
    check("csv bez escape", Fmt.csvEscape("abc") == "abc")


    // rekomendacja Premium
    val day = 86400000L
    // słabszy tryb: choice ostatnio wyraźnie gorszy od własnej średniej
    val weakHist = mutableListOf<SessionResult>()
    for (i in 0 until 4) weakHist += sess("reaction", now - (4 - i) * day, 250.0, 95.0)
    for (i in 0 until 4) weakHist += sess("aim", now - (4 - i) * day, 500.0, 90.0)
    weakHist += sess("choice", now - 6 * day, 400.0, 90.0)
    weakHist += sess("choice", now - 5 * day, 410.0, 90.0)
    weakHist += sess("choice", now - 2 * day, 560.0, 80.0)
    weakHist += sess("choice", now - 1 * day, 580.0, 80.0)
    val recWeak = Recommender.recommend(weakHist, now)
    check("rekomendacja: słabszy tryb wygrywa", recWeak.modeId == "choice")
    check("rekomendacja: dość danych", recWeak.enoughData)
    check("rekomendacja: uzasadnienie ze słabszym wynikiem",
        recWeak.reason.contains("słabsze") && recWeak.reason.contains("Choice Reaction"))
    // dawno nie ćwiczony: wszystkie równe, stroop sprzed 20 dni, reszta wczoraj,
    // pozostałe tryby ćwiczone dziś (bez punktów za rzadkość/dawność)
    val staleHist = mutableListOf<SessionResult>()
    for (m in Modes.ALL) {
        val ts = if (m.id == "stroop") now - 20 * day else now - day
        val score = if (m.id == "tracking") 80.0 else 300.0
        repeat(3) { staleHist += sess(m.id, ts - it * 3600000L, score, 90.0) }
    }
    val recStale = Recommender.recommend(staleHist, now)
    check("rekomendacja: dawno nie ćwiczony wygrywa", recStale.modeId == "stroop")
    check("rekomendacja: uzasadnienie z dniami", recStale.reason.contains("20 dni"))
    // brak danych: pusty start -> pierwszy tryb, uczciwa adnotacja
    val recEmpty = Recommender.recommend(emptyList(), now)
    check("rekomendacja: brak danych = za mało danych", !recEmpty.enoughData)
    check("rekomendacja: brak danych poleca niećwiczony",
        recEmpty.modeId == Modes.ALL[0].id && recEmpty.reason.contains("Za mało danych"))
    // mało danych: poleca najmniej ćwiczony
    val recFew = Recommender.recommend(listOf(
        sess("reaction", now - day, 250.0, 95.0),
        sess("reaction", now, 240.0, 95.0),
        sess("aim", now, 500.0, 90.0)), now)
    check("rekomendacja: mało danych = najmniej ćwiczony",
        !recFew.enoughData && recFew.modeId == "flick")
    // remis: identyczne historie dwóch trybów, reszta ćwiczona tak samo dziś
    // -> deterministycznie pierwszy w kolejności trybów spośród remisujących
    val tieHist = mutableListOf<SessionResult>()
    for (m in Modes.ALL) {
        val score = if (m.id == "tracking") 80.0 else 300.0
        repeat(3) { tieHist += sess(m.id, now - it * 3600000L, score, 90.0) }
    }
    val recTie1 = Recommender.recommend(tieHist, now)
    val recTie2 = Recommender.recommend(tieHist.shuffled(), now)
    check("rekomendacja: remis deterministyczny",
        recTie1.modeId == recTie2.modeId && recTie1.modeId == Modes.ALL[0].id)
    // sesje Pro liczą się do trybu bazowego
    val proHist = weakHist.map { if (it.mode == "choice") it.copy(mode = "choice_pro") else it }
    check("rekomendacja: Pro liczy się do bazy",
        Recommender.recommend(proHist, now).modeId == "choice")

    println("\nWYNIK: $ok OK / $fail FAIL")
    if (fail > 0) kotlin.system.exitProcess(1)
}
