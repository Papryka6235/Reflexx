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

    // plan
    val starter = Plan.starter()
    check("plan startowy 15 min", Plan.totalMinutes(starter) == 15)
    check("plan startowy 5 kroków", starter.size == 5)
    check("plan bez danych = startowy", Plan.personalized(emptyMap()) == starter)
    val perMode = mapOf(
        "reaction" to Triple(95.0, 220.0, 5),
        "aim" to Triple(60.0, 700.0, 4),
        "stroop" to Triple(55.0, 900.0, 3),
        "tracking" to Triple(80.0, 0.0, 2)
    )
    val personal = Plan.personalized(perMode)
    check("plan personalny 15 min", Plan.totalMinutes(personal) == 15)
    check("plan personalny: najsłabszy pierwszy (stroop/aim)",
        personal.first().mode in listOf("stroop", "aim"))
    check("plan personalny: unikalne tryby", personal.map { it.mode }.toSet().size == 5)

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

    println("\nWYNIK: $ok OK / $fail FAIL")
    if (fail > 0) kotlin.system.exitProcess(1)
}
