package pl.antoni.reflexx

import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

class MainActivity : Activity() {

    private lateinit var store: Store
    private lateinit var settings: Settings
    private lateinit var content: FrameLayout
    private lateinit var navBar: LinearLayout
    private var currentTab = 0
    private var tone: ToneGenerator? = null

    // stan gry
    private var gameView: GameView? = null
    private var gameConfig: GameConfig? = null
    private var pauseOverlay: View? = null
    private var inGame = false
    private var planSteps: List<PlanStep>? = null
    private var planIndex = 0

    // konfiguracja trybu
    private var cfgMode = "reaction"
    private var cfgDifficulty = 1
    private var cfgTrials = 10
    private var cfgPrecision = false
    private var cfgRules: MutableList<Int> = ChoiceStimuli.DEFAULT_RULES.toMutableList()

    private var progressRangeDays = 30
    private val calibHandler = Handler(Looper.getMainLooper())

    companion object {
        val BG = 0xFF0B0B12.toInt()
        val CARD = 0xFF171724.toInt()
        val CARD2 = 0xFF1E1E30.toInt()
        val TEXT = 0xFFF4F4FA.toInt()
        val MUTED = 0xFF9A9AB2.toInt()
        val VIOLET = 0xFF8B5CF6.toInt()
        val CYAN = 0xFF22D3EE.toInt()
        val GREEN = 0xFF22E58A.toInt()
        val RED = 0xFFF87171.toInt()
        const val REQ_CSV = 42
    }

    private val d get() = resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).roundToInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        settings = Settings(store.prefs)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = BG
        window.navigationBarColor = BG
        try { tone = ToneGenerator(AudioManager.STREAM_MUSIC, 85) } catch (e: Exception) { tone = null }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(BG)
        }
        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        navBar = buildNav()
        root.addView(navBar)
        setContentView(root)
        showTab(0)
    }

    override fun onPause() {
        super.onPause()
        if (inGame) pauseGame(showOverlay = true)
    }

    override fun onDestroy() {
        tone?.release(); tone = null
        calibHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            inGame -> pauseGame(showOverlay = true)
            currentTab != 0 -> showTab(0)
            else -> super.onBackPressed()
        }
    }

    // ---------- pomocnicze UI ----------
    private fun tv(text: String, size: Float = 15f, color: Int = TEXT, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text; textSize = size; setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            setLineSpacing(0f, 1.12f)
        }

    private fun rounded(color: Int, radiusDp: Int = 18, strokeColor: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(color); cornerRadius = dp(radiusDp).toFloat()
            if (strokeColor != null) setStroke(dp(1), strokeColor)
        }

    private fun gradientBg(c1: Int, c2: Int, radiusDp: Int = 18): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(c1, c2)).apply {
            cornerRadius = dp(radiusDp).toFloat()
        }

    private fun card(padding: Int = 16): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(CARD, 18, 0xFF26263E.toInt())
        setPadding(dp(padding), dp(padding), dp(padding), dp(padding))
    }

    private fun lp(top: Int = 0, bottom: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(top); bottomMargin = dp(bottom)
        }

    private fun spacer(h: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(h))
    }

    private fun primaryButton(text: String, c1: Int = VIOLET, c2: Int = CYAN, onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text; textSize = 16f; setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD; isAllCaps = false
            background = gradientBg(c1, c2, 16)
            setPadding(dp(16), dp(13), dp(16), dp(13))
            stateListAnimator = null
            setOnClickListener { onClick() }
        }

    private fun ghostButton(text: String, onClick: () -> Unit): Button = Button(this).apply {
        this.text = text; textSize = 15f; setTextColor(TEXT); isAllCaps = false
        background = rounded(CARD2, 16, 0xFF33334F.toInt())
        setPadding(dp(14), dp(11), dp(14), dp(11))
        stateListAnimator = null
        setOnClickListener { onClick() }
    }

    private fun chip(text: String, selected: Boolean, onClick: () -> Unit): Button = Button(this).apply {
        this.text = text; textSize = 14f; isAllCaps = false
        setTextColor(if (selected) Color.WHITE else MUTED)
        if (selected) typeface = Typeface.DEFAULT_BOLD
        background = if (selected) gradientBg(VIOLET, 0xFF6D28D9.toInt(), 999)
                     else rounded(CARD2, 999, 0xFF33334F.toInt())
        setPadding(dp(14), dp(7), dp(14), dp(7))
        stateListAnimator = null
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            rightMargin = dp(8); bottomMargin = dp(8)
        }
        setOnClickListener { onClick() }
    }

    private fun chipRow(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
    }

    private fun sectionTitle(text: String): TextView =
        tv(text, 19f, TEXT, bold = true).apply {
            layoutParams = lp(top = 20, bottom = 10)
        }

    private fun scrollPage(build: LinearLayout.() -> Unit): ScrollView {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(28))
        }
        col.build()
        return ScrollView(this).apply {
            setBackgroundColor(BG); isFillViewport = true
            addView(col, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }

    private fun setScreen(view: View, showNav: Boolean = true) {
        calibHandler.removeCallbacksAndMessages(null)
        content.removeAllViews()
        content.addView(view, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        navBar.visibility = if (showNav) View.VISIBLE else View.GONE
        view.alpha = 0f
        view.animate().alpha(1f).setDuration(220).start()
    }

    private fun buildNav(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(0xFF10101A.toInt())
            setPadding(dp(8), dp(6), dp(8), dp(10))
        }
        val items = listOf("⚡\nTrening", "◎\nTesty", "📈\nPostępy", "👤\nProfil")
        items.forEachIndexed { i, label ->
            val b = Button(this).apply {
                text = label; textSize = 12.5f; isAllCaps = false
                setTextColor(MUTED); background = rounded(Color.TRANSPARENT, 14)
                stateListAnimator = null
                setOnClickListener { if (!inGame) showTab(i) }
            }
            bar.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        return bar
    }

    private fun refreshNav() {
        for (i in 0 until navBar.childCount) {
            val b = navBar.getChildAt(i) as Button
            val selected = i == currentTab
            b.setTextColor(if (selected) CYAN else MUTED)
            b.background = if (selected) rounded(0xFF1E1B33.toInt(), 14)
                           else rounded(Color.TRANSPARENT, 14)
        }
    }

    private fun showTab(tab: Int) {
        currentTab = tab
        inGame = false; gameView = null
        refreshNav()
        when (tab) {
            0 -> setScreen(homeScreen())
            1 -> setScreen(testsScreen())
            2 -> setScreen(progressScreen())
            else -> setScreen(profileScreen())
        }
    }

    // ---------- ekran główny ----------
    private fun homeScreen(): View = scrollPage {
        val xp = store.totalXp()
        val level = Xp.levelForXp(xp)
        val last = store.last()
        val bestReaction = store.bestReactionAvg()
        val todayMs = store.todayDurationMs()
        val goalMin = settings.dailyGoalMin
        val goalFrac = min(1f, todayMs / (goalMin * 60000f))
        val plan = currentPlan()
        val planIsStarter = store.perModeRecent().count { it.value.third > 0 } < 3

        // logo
        val logoRow = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        }
        val logoBadge = TextView(this@MainActivity).apply {
            text = "⚡"; textSize = 26f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            background = gradientBg(VIOLET, CYAN, 16)
            layoutParams = LinearLayout.LayoutParams(dp(52), dp(52))
        }
        logoRow.addView(logoBadge)
        val logoTexts = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, 0, 0)
        }
        logoTexts.addView(tv("ReflexX", 30f, TEXT, bold = true))
        logoTexts.addView(tv("Profesjonalny trener refleksu", 13f, MUTED))
        logoRow.addView(logoTexts)
        addView(logoRow)
        addView(spacer(16))

        val name = settings.userName
        addView(tv(if (name.isBlank()) "Cześć! Gotowy na trening?" else "Cześć, $name! Gotowy na trening?",
            20f, TEXT, bold = true))
        addView(spacer(4))
        addView(tv("Poziom $level • ${Xp.levelTitle(level)} • $xp XP" +
            (if (store.streak() > 0) " • 🔥 seria ${store.streak()} dni" else ""), 14f, CYAN))
        addView(spacer(8))
        val xpBar = ProgressBar(this@MainActivity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000; progress = (Xp.levelProgress(xp) * 1000).roundToInt()
            progressDrawable = gradientBg(VIOLET, CYAN, 999)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10))
        }
        addView(xpBar)
        addView(tv("Do poziomu ${level + 1}: ${Xp.thresholdForLevel(level + 1) - xp} XP", 12f, MUTED))

        // statystyki dnia
        val statsCard = card().apply { layoutParams = lp(top = 16) }
        val row1 = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
        row1.addView(statBox("Ostatni wynik",
            if (last == null) "—" else "${Modes.byId(last.mode).name}\n${Fmt.score(last.mode, last.score)}"),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row1.addView(statBox("Najlepsza reakcja",
            if (bestReaction > 0) Fmt.ms(bestReaction) else "—"),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row1.addView(statBox("Dziś trenowano", Fmt.duration(todayMs)),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        statsCard.addView(row1)
        statsCard.addView(spacer(12))
        statsCard.addView(tv("Dzienny cel: $goalMin min (${(goalFrac * 100).roundToInt()}%)" +
            if (goalFrac >= 1f) " ✓ osiągnięty" else "", 14f, TEXT, bold = true))
        val goalBar = ProgressBar(this@MainActivity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000; progress = (goalFrac * 1000).roundToInt()
            progressDrawable = gradientBg(GREEN, CYAN, 999)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10)).apply {
                topMargin = dp(6)
            }
        }
        statsCard.addView(goalBar)
        addView(statsCard)

        addView(spacer(16))
        val firstMode = plan.firstOrNull()?.mode ?: "reaction"
        addView(primaryButton("▶  Rozpocznij trening — ${Modes.byId(firstMode).name}") {
            openConfig(firstMode)
        }.apply { layoutParams = lp() })

        // Mój trening
        addView(sectionTitle("Mój trening (15 min)"))
        val planCard = card()
        planCard.addView(tv(
            if (planIsStarter) "Plan startowy — po kilku sesjach dobierzemy ćwiczenia do Twoich najsłabszych trybów."
            else "Plan dobrany do Twoich najsłabszych trybów na podstawie realnych wyników z ostatnich 30 dni.",
            13f, MUTED))
        plan.forEachIndexed { i, step ->
            val m = Modes.byId(step.mode)
            val r = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, dp(8))
            }
            r.addView(tv("${i + 1}.", 15f, CYAN, bold = true).apply {
                layoutParams = LinearLayout.LayoutParams(dp(28), ViewGroup.LayoutParams.WRAP_CONTENT)
            })
            val texts = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(tv("${m.glyph}  ${m.name}", 15f, TEXT, bold = true))
            texts.addView(tv(step.reason, 12f, MUTED))
            r.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(tv("${step.minutes} min", 14f, m.color, bold = true))
            planCard.addView(r)
        }
        planCard.addView(spacer(8))
        planCard.addView(primaryButton("▶  Start planu treningowego", GREEN, CYAN) { startPlan(plan) })
        planCard.addView(spacer(6))
        planCard.addView(tv("Plan mierzy konkretne umiejętności w poszczególnych ćwiczeniach. " +
            "Nie obiecujemy poprawy refleksu w określonym czasie — pokazujemy rzeczywiste zmiany Twoich wyników.",
            11.5f, MUTED))
        addView(planCard)

        addView(sectionTitle("Tryby treningowe"))
        Modes.ALL.forEach { mode -> addView(modeCard(mode)) }
        addView(spacer(10))
        addView(tv("Pomiar czasu: zegar monotoniczny o wysokiej rozdzielczości. " +
            "Opóźnienia ekranu dotykowego, odświeżania i urządzenia wpływają na wynik — " +
            "porównuj przede wszystkim własne wyniki na tym samym telefonie.", 11.5f, MUTED))
    }

    private fun statBox(label: String, value: String): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(tv(label, 11.5f, MUTED))
            addView(tv(value, 16f, TEXT, bold = true))
        }

    private fun modeCard(mode: ModeInfo): View {
        val c = card(14).apply { layoutParams = lp(bottom = 10) }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        }
        val badge = TextView(this).apply {
            text = mode.glyph; textSize = 20f; gravity = Gravity.CENTER
            setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
            background = gradientBg(mode.color, VIOLET, 14)
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        }
        row.addView(badge)
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, dp(8), 0)
        }
        texts.addView(tv(mode.name, 17f, TEXT, bold = true))
        texts.addView(tv(mode.short, 13f, MUTED))
        val best = store.bestScore(mode.id)
        if (best != null) texts.addView(tv("Rekord: ${Fmt.score(mode.id, best)}", 12.5f, mode.color, bold = true))
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(tv("›", 26f, MUTED))
        c.addView(row)
        c.isClickable = true
        c.setOnClickListener { openConfig(mode.id) }
        return c
    }

    private fun currentPlan(): List<PlanStep> = Plan.personalized(store.perModeRecent())

    private fun startPlan(plan: List<PlanStep>) {
        planSteps = plan; planIndex = 0
        startPlanStep()
    }

    private fun startPlanStep() {
        val steps = planSteps ?: return
        if (planIndex >= steps.size) {
            planSteps = null
            Toast.makeText(this, "Plan treningowy ukończony. Dobra robota!", Toast.LENGTH_LONG).show()
            showTab(0); return
        }
        val mode = steps[planIndex].mode
        startGame(GameConfig(mode, 1, defaultTrials(mode),
            targetScale = settings.targetScale, choiceRules = savedRules()))
    }

    private fun defaultTrials(mode: String): Int = when (mode) {
        "reaction" -> 10; "aim" -> 30; "flick" -> 25; "tracking" -> 1
        "choice" -> 20; "gonogo" -> 20; "peripheral" -> 15; "stroop" -> 20
        "audio" -> 10; else -> 10
    }

    private fun savedRules(): List<Int> {
        val raw = settings.choiceRules
        val parsed = raw.split(",").mapNotNull { it.toIntOrNull() }
        return if (parsed.size == ChoiceStimuli.LIST.size) parsed else ChoiceStimuli.DEFAULT_RULES
    }

    // ---------- zakładka Testy ----------
    private fun testsScreen(): View = scrollPage {
        addView(tv("Testy", 28f, TEXT, bold = true))
        addView(tv("Tryb testowy ma ustaloną liczbę prób i zapisuje wynik do statystyk. " +
            "W konfiguracji każdego trybu możesz też wybrać trening bez limitu.", 14f, MUTED))
        addView(spacer(14))
        Modes.ALL.forEach { mode -> addView(modeCard(mode)) }
        addView(sectionTitle("Kalibracja urządzenia"))
        val cal = card()
        cal.addView(tv("Sprawdź opóźnienie dotyku i odświeżanie ekranu tego telefonu. " +
            "Kalibracja pomaga interpretować wyniki, ale nie daje laboratoryjnej dokładności.", 13.5f, MUTED))
        cal.addView(spacer(10))
        cal.addView(ghostButton("⚙  Uruchom kalibrację") { setScreen(calibrationScreen()) })
        addView(cal)
    }

    // ---------- konfiguracja trybu ----------
    private fun openConfig(modeId: String) {
        cfgMode = modeId
        cfgDifficulty = 1
        cfgTrials = defaultTrials(modeId)
        cfgPrecision = false
        cfgRules = savedRules().toMutableList()
        setScreen(configScreen())
    }

    private fun trialOptions(mode: String): List<Pair<Int, String>> = when (mode) {
        "reaction", "audio" -> listOf(5 to "5 prób", 10 to "10 prób", 0 to "Bez limitu")
        "aim" -> listOf(15 to "15 celów", 30 to "30 celów", 0 to "Bez limitu")
        "flick" -> listOf(15 to "15 celów", 25 to "25 celów", 0 to "Bez limitu")
        "choice", "gonogo", "stroop" -> listOf(10 to "10 prób", 20 to "20 prób", 0 to "Bez limitu")
        "peripheral" -> listOf(10 to "10 sygnałów", 15 to "15 sygnałów", 0 to "Bez limitu")
        else -> listOf(1 to "Jedna runda")
    }

    private fun configScreen(): View = scrollPage {
        val mode = Modes.byId(cfgMode)
        val back = ghostButton("‹  Wróć") { showTab(currentTab) }
        addView(back)
        addView(spacer(14))
        addView(tv("${mode.glyph}  ${mode.name}", 27f, TEXT, bold = true))
        addView(tv(mode.desc, 14.5f, MUTED))
        if (mode.note.isNotEmpty()) {
            addView(spacer(6))
            addView(tv("ℹ ${mode.note}", 13f, CYAN))
        }
        val best = store.bestScore(mode.id)
        val prev = store.forMode(mode.id, 1).firstOrNull()
        if (best != null || prev != null) {
            addView(spacer(8))
            addView(tv(buildString {
                if (best != null) append("Rekord: ${Fmt.score(mode.id, best)}")
                if (prev != null) append(if (best != null) "   •   " else "")
                    .append("Ostatnio: ${Fmt.score(mode.id, prev.score)}")
            }, 13.5f, mode.color, bold = true))
        }

        addView(sectionTitle("Poziom trudności"))
        val diffRow = chipRow()
        listOf("Łatwy", "Średni", "Trudny").forEachIndexed { i, label ->
            diffRow.addView(chip(label, cfgDifficulty == i) {
                cfgDifficulty = i; setScreen(configScreen())
            })
        }
        addView(diffRow)
        addView(tv(when (mode.id) {
            "tracking" -> "Czas rundy: ${listOf(20, 30, 45)[cfgDifficulty]} s, prędkość kulki rośnie z poziomem."
            "aim" -> "Wielkość celów maleje z poziomem i lekko w trakcie rundy."
            "reaction", "audio" -> "Losowy czas oczekiwania na sygnał rośnie z poziomem."
            else -> "Szybkość bodźców rośnie z poziomem trudności."
        }, 12.5f, MUTED))

        if (mode.id != "tracking") {
            addView(sectionTitle("Liczba prób"))
            val tRow = chipRow()
            trialOptions(mode.id).forEach { (value, label) ->
                tRow.addView(chip(label, cfgTrials == value) {
                    cfgTrials = value; setScreen(configScreen())
                })
            }
            addView(tRow)
            if (cfgTrials == 0) addView(tv(
                "Trening bez limitu — zakończysz go przyciskiem „Zakończ” podczas gry.", 12.5f, MUTED))
        }

        if (mode.id == "flick") {
            addView(sectionTitle("Tryb precyzyjny"))
            val pRow = chipRow()
            pRow.addView(chip("Wyłączony", !cfgPrecision) { cfgPrecision = false; setScreen(configScreen()) })
            pRow.addView(chip("Włączony (małe cele)", cfgPrecision) { cfgPrecision = true; setScreen(configScreen()) })
            addView(pRow)
        }

        if (mode.id == "choice") {
            addView(sectionTitle("Reguły bodźców"))
            addView(tv("Dotknij reguły, aby ją zmienić: kliknij → kliknij 2× → ignoruj.", 12.5f, MUTED))
            addView(spacer(8))
            ChoiceStimuli.LIST.forEachIndexed { i, stim ->
                val row = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    background = rounded(CARD, 14, 0xFF26263E.toInt())
                    setPadding(dp(14), dp(10), dp(14), dp(10))
                    layoutParams = lp(bottom = 8)
                }
                val dot = View(this@MainActivity).apply {
                    background = rounded(stim.color, 999)
                    layoutParams = LinearLayout.LayoutParams(dp(22), dp(22)).apply { rightMargin = dp(12) }
                }
                row.addView(dot)
                row.addView(tv(stim.name, 15f, TEXT).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                row.addView(chip(ChoiceStimuli.actionName(cfgRules[i]), true) {
                    cfgRules[i] = (cfgRules[i] + 1) % 3
                    settings.choiceRules = cfgRules.joinToString(",")
                    setScreen(configScreen())
                })
                addView(row)
            }
        }

        addView(spacer(22))
        addView(primaryButton("▶  Start — ${mode.name}", mode.color, VIOLET) {
            planSteps = null
            startGame(GameConfig(mode.id, cfgDifficulty, cfgTrials, cfgPrecision,
                settings.targetScale, cfgRules.toList()))
        })
        addView(spacer(10))
        addView(tv("Wielkość celów, dźwięk i wibracje zmienisz w zakładce Profil. " +
            "Pauza i anulowanie są dostępne podczas gry.", 12f, MUTED))
    }

    // ---------- gra ----------
    private fun startGame(config: GameConfig) {
        gameConfig = config
        inGame = true
        val mode = Modes.byId(config.mode)
        val root = FrameLayout(this).apply { setBackgroundColor(BG) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        // pasek HUD
        val hud = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0xFF10101A.toInt())
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        val hudText = tv(mode.name, 14f, TEXT, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val pauseBtn = ghostButton("⏸ Pauza") { pauseGame(showOverlay = true) }
        val finishBtn = ghostButton("Zakończ") { gameView?.finishNow() }
        hud.addView(hudText); hud.addView(pauseBtn); hud.addView(spacer(6)); hud.addView(finishBtn)
        col.addView(hud)

        val gv = GameView(this)
        gameView = gv
        gv.listener = object : GameView.Listener {
            override fun onHud(text: String) {
                hudText.text = "${mode.name}\n$text"
            }
            override fun onFeedback(kind: Int) = feedback(kind)
            override fun onFinish(outcome: GameOutcome) = onGameFinished(config, outcome)
        }
        col.addView(gv, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(col)

        // nakładka pauzy
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(0xB3000000.toInt()); visibility = View.GONE
            isClickable = true
        }
        val pauseCard = card(20).apply {
            layoutParams = FrameLayout.LayoutParams(dp(300), ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER)
        }
        pauseCard.addView(tv("Pauza", 24f, TEXT, bold = true).apply { gravity = Gravity.CENTER })
        pauseCard.addView(spacer(14))
        pauseCard.addView(primaryButton("▶  Wznów") { resumeGame() })
        pauseCard.addView(spacer(10))
        pauseCard.addView(ghostButton("↻  Zacznij od nowa") { startGame(config) })
        pauseCard.addView(spacer(10))
        pauseCard.addView(ghostButton("✕  Anuluj trening") {
            gameView?.cancel(); planSteps = null; showTab(currentTab)
        })
        overlay.addView(pauseCard)
        pauseOverlay = overlay
        root.addView(overlay)

        setScreen(root, showNav = false)
        gv.post { gv.start(config) }
    }

    private fun pauseGame(showOverlay: Boolean) {
        gameView?.pause()
        if (showOverlay) pauseOverlay?.visibility = View.VISIBLE
    }

    private fun resumeGame() {
        pauseOverlay?.visibility = View.GONE
        gameView?.resume()
    }

    private fun feedback(kind: Int) {
        if (settings.vibration) {
            try {
                val vib = getSystemService(VIBRATOR_SERVICE) as? Vibrator
                if (vib != null && vib.hasVibrator()) {
                    val ms = when (kind) { 0 -> 25L; 1 -> 70L; else -> 0L }
                    if (ms > 0) vib.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
                }
            } catch (e: Exception) { /* brak wibracji nie psuje gry */ }
        }
        // kind 2 to bodziec w Audio Reaction — gra zawsze, niezależnie od efektów
        if (settings.sound || kind == 2) {
            try {
                when (kind) {
                    0 -> tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 60)
                    1 -> tone?.startTone(ToneGenerator.TONE_PROP_NACK, 90)
                    2 -> tone?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 220)
                }
            } catch (e: Exception) { /* brak dźwięku nie psuje gry */ }
        }
    }

    private fun onGameFinished(config: GameConfig, outcome: GameOutcome) {
        inGame = false
        val mode = Modes.byId(config.mode)
        val avg = Stats.mean(outcome.timesMs)
        val accuracy = outcome.accuracyOverride
            ?: Stats.accuracy(outcome.hits, outcome.errors)
        val score = outcome.scoreOverride ?: avg
        val xp = Xp.forSession(outcome.hits, outcome.errors, accuracy,
            outcome.durationMs, outcome.completed)
        val previous = store.forMode(config.mode, 1).firstOrNull()
        val prevBest = store.bestScore(config.mode)
        val isRecord = prevBest != null && score > 0 &&
            (if (mode.lowerBetter) score < prevBest else score > prevBest)
        val badgesBefore = earnedBadges()
        val result = SessionResult(
            mode = config.mode, ts = System.currentTimeMillis(),
            durationMs = outcome.durationMs, score = score, avgMs = avg,
            medianMs = Stats.median(outcome.timesMs),
            bestMs = outcome.timesMs.minOrNull() ?: 0.0,
            worstMs = outcome.timesMs.maxOrNull() ?: 0.0,
            hits = outcome.hits, errors = outcome.errors, accuracy = accuracy,
            xp = xp, difficulty = listOf("Łatwy", "Średni", "Trudny")[config.difficulty],
            detail = outcome.detail
        )
        store.insert(result)
        if (isRecord) store.markRecord()
        val newBadges = earnedBadges() - badgesBefore
        setScreen(resultsScreen(result, previous, isRecord, newBadges, config))
    }

    private fun earnedBadges(): Set<String> = Badges.earned(
        totalHits = store.totalHits(), bestAccuracy = store.bestAccuracy(),
        bestReactionAvg = store.bestReactionAvg(), streak = store.streak(),
        sessions = store.sessionCount(), bestTracking = store.bestTracking(),
        modesPlayed = store.modesPlayed(), hasRecord = store.hasRecord()
    )

    // ---------- podsumowanie ----------
    private fun resultsScreen(result: SessionResult, previous: SessionResult?,
                              isRecord: Boolean, newBadges: Set<String>,
                              config: GameConfig): View = scrollPage {
        val mode = Modes.byId(result.mode)
        addView(tv("Podsumowanie", 15f, MUTED, bold = true))
        addView(tv("${mode.glyph}  ${mode.name}", 27f, TEXT, bold = true))
        addView(tv("${result.difficulty} • ${Fmt.duration(result.durationMs)}", 13.5f, MUTED))
        if (isRecord) {
            addView(spacer(10))
            addView(tv("🏆 Nowy rekord osobisty w tym trybie!", 16f, 0xFFFACC15.toInt(), bold = true))
        }
        newBadges.forEach { id ->
            val b = Badges.ALL.firstOrNull { it.id == id } ?: return@forEach
            addView(spacer(6))
            addView(tv("${b.glyph} Nowa odznaka: ${b.name}", 15f, CYAN, bold = true))
        }

        val scoreCard = card(20).apply { layoutParams = lp(top = 16) }
        scoreCard.addView(tv("Wynik główny", 13f, MUTED).apply { gravity = Gravity.CENTER })
        val scoreTv = tv("0", 54f, mode.color, bold = true).apply { gravity = Gravity.CENTER }
        scoreCard.addView(scoreTv)
        scoreCard.addView(tv(
            if (mode.lowerBetter) "średni czas (mniej = lepiej)" else "procent czasu kontaktu (więcej = lepiej)",
            12.5f, MUTED).apply { gravity = Gravity.CENTER })
        if (previous != null) {
            scoreCard.addView(spacer(6))
            scoreCard.addView(tv(Fmt.signedDelta(result.mode, result.score, previous.score),
                14f, TEXT, bold = true).apply { gravity = Gravity.CENTER })
        } else {
            scoreCard.addView(spacer(6))
            scoreCard.addView(tv("Pierwsza próba w tym trybie — to Twój punkt odniesienia.",
                13f, MUTED).apply { gravity = Gravity.CENTER })
        }
        addView(scoreCard)
        // animowany licznik wyniku
        val target = result.score
        ValueAnimator.ofFloat(0f, target.toFloat()).apply {
            duration = 750
            addUpdateListener { anim ->
                val v = anim.animatedValue as Float
                scoreTv.text = if (target <= 0) "—" else Fmt.score(result.mode, v.toDouble())
            }
            start()
        }

        val grid = card().apply { layoutParams = lp(top = 14) }
        fun statRow(label: String, value: String) {
            val r = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(6), 0, dp(6))
            }
            r.addView(tv(label, 14.5f, MUTED).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            r.addView(tv(value, 15.5f, TEXT, bold = true))
            grid.addView(r)
        }
        statRow("Średni czas", Fmt.ms(result.avgMs))
        statRow("Mediana", Fmt.ms(result.medianMs))
        statRow("Najlepszy czas", Fmt.ms(result.bestMs))
        statRow("Najgorszy czas", Fmt.ms(result.worstMs))
        statRow("Trafienia", result.hits.toString())
        statRow("Błędy", result.errors.toString())
        statRow("Celność", Fmt.pct(result.accuracy))
        statRow("Zdobyte XP", "+${result.xp} XP")
        val xpTotal = store.totalXp()
        statRow("Poziom", "${Xp.levelForXp(xpTotal)} • ${Xp.levelTitle(Xp.levelForXp(xpTotal))} ($xpTotal XP)")
        if (result.detail.isNotBlank()) {
            grid.addView(spacer(6))
            grid.addView(tv(result.detail, 13f, CYAN))
        }
        addView(grid)

        addView(spacer(18))
        val steps = planSteps
        if (steps != null && planIndex < steps.size - 1) {
            addView(primaryButton("▶  Następne ćwiczenie planu (${planIndex + 2}/${steps.size})",
                GREEN, CYAN) {
                planIndex++; startPlanStep()
            })
            addView(spacer(10))
        } else if (steps != null) {
            addView(primaryButton("✓  Zakończ plan treningowy", GREEN, CYAN) {
                planIndex++; startPlanStep()
            })
            addView(spacer(10))
        }
        addView(primaryButton("↻  Zagraj ponownie") { startGame(config) })
        addView(spacer(10))
        addView(ghostButton("Zmień ustawienia trybu") { planSteps = null; openConfig(result.mode) })
        addView(spacer(10))
        addView(ghostButton("Strona główna") { planSteps = null; showTab(0) })
    }

    // ---------- Postępy ----------
    private fun progressScreen(): View = scrollPage {
        addView(tv("Postępy", 28f, TEXT, bold = true))
        val all = store.all()
        if (all.isEmpty()) {
            addView(spacer(12))
            addView(tv("Brak zapisanych treningów. Zagraj pierwszą rundę, a tutaj pojawią się " +
                "historia, wykresy i rekordy — osobno dla każdego trybu.", 14.5f, MUTED))
            addView(spacer(16))
            addView(primaryButton("▶  Zacznij pierwszy trening") { openConfig("reaction") })
            return@scrollPage
        }
        val rangeRow = chipRow().apply { layoutParams = lp(top = 12) }
        listOf(7 to "7 dni", 30 to "30 dni", 3650 to "Wszystko").forEach { (days, label) ->
            rangeRow.addView(chip(label, progressRangeDays == days) {
                progressRangeDays = days; setScreen(progressScreen())
            })
        }
        addView(rangeRow)
        val since = System.currentTimeMillis() - progressRangeDays.toLong() * 86400000
        val inRange = all.filter { it.ts >= since }.sortedBy { it.ts }

        val summary = card()
        val r = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
        r.addView(statBox("Sesje", inRange.size.toString()),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        r.addView(statBox("Czas treningu", Fmt.duration(inRange.sumOf { it.durationMs })),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        r.addView(statBox("Śr. celność",
            if (inRange.isEmpty()) "—" else Fmt.pct(Stats.mean(inRange.map { it.accuracy }))),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        summary.addView(r)
        addView(summary)

        addView(sectionTitle("Czas reakcji (Reaction Time)"))
        val reactionPoints = inRange.filter { it.mode == "reaction" && it.avgMs > 0 }.map { it.avgMs }
        addView(ChartView(this@MainActivity).apply {
            points = reactionPoints; color = GREEN; unit = "ms"
            emptyText = "Brak sesji Reaction Time w tym okresie"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(170))
        })
        addView(tv("Każdy punkt to średnia jednej sesji. Niżej = szybciej.", 12f, MUTED))

        addView(sectionTitle("Celność (wszystkie tryby)"))
        addView(ChartView(this@MainActivity).apply {
            points = inRange.map { it.accuracy }; color = CYAN; unit = "%"
            emptyText = "Brak sesji w tym okresie"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(170))
        })

        // porównanie tygodni
        addView(sectionTitle("Ten tydzień vs poprzedni"))
        val now = System.currentTimeMillis()
        val week = 7L * 86400000
        fun weekStats(from: Long, to: Long): Triple<Int, Double, Double> {
            val rows = all.filter { it.ts in from until to }
            val react = rows.filter { it.mode == "reaction" && it.avgMs > 0 }.map { it.avgMs }
            return Triple(rows.size,
                if (react.isEmpty()) 0.0 else Stats.mean(react),
                if (rows.isEmpty()) 0.0 else Stats.mean(rows.map { it.accuracy }))
        }
        val cur = weekStats(now - week, now + 1)
        val prevW = weekStats(now - 2 * week, now - week)
        val cmp = card()
        cmp.addView(tv("Sesje: ${cur.first} (poprzednio ${prevW.first})", 14.5f, TEXT))
        cmp.addView(tv("Śr. reakcja: ${Fmt.ms(cur.second)} (poprzednio ${Fmt.ms(prevW.second)})" +
            if (cur.second > 0 && prevW.second > 0)
                " — ${Fmt.signedDelta("reaction", cur.second, prevW.second)}" else "", 14.5f, TEXT))
        cmp.addView(tv("Śr. celność: ${Fmt.pct(cur.third)} (poprzednio ${Fmt.pct(prevW.third)})", 14.5f, TEXT))
        addView(cmp)

        addView(sectionTitle("Rekordy osobiste"))
        val recCard = card()
        Modes.ALL.forEach { mode ->
            val best = store.bestScore(mode.id)
            val sessions = store.forMode(mode.id).size
            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, dp(6))
            }
            row.addView(tv("${mode.glyph}  ${mode.name}", 14.5f, TEXT).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(tv(
                if (best == null) "brak sesji" else "${Fmt.score(mode.id, best)}  •  $sessions sesji",
                14f, if (best == null) MUTED else mode.color, bold = best != null))
            recCard.addView(row)
        }
        addView(recCard)

        addView(sectionTitle("Historia treningów"))
        val fmt = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("pl", "PL"))
        inRange.reversed().take(40).forEach { s ->
            val mode = Modes.byId(s.mode)
            val rowCard = card(12).apply { layoutParams = lp(bottom = 8) }
            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            }
            val texts = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(tv("${mode.glyph}  ${mode.name} • ${s.difficulty}", 14.5f, TEXT, bold = true))
            texts.addView(tv("${fmt.format(Date(s.ts))} • celność ${Fmt.pct(s.accuracy)} • +${s.xp} XP",
                12f, MUTED))
            row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(tv(Fmt.score(s.mode, s.score), 16f, mode.color, bold = true))
            rowCard.addView(row)
            addView(rowCard)
        }
        if (inRange.size > 40) addView(tv("Pokazano 40 ostatnich sesji z wybranego okresu. " +
            "Pełne dane wyeksportujesz do CSV w Profilu.", 12f, MUTED))
    }

    // ---------- Profil ----------
    private fun profileScreen(): View = scrollPage {
        val xp = store.totalXp()
        val level = Xp.levelForXp(xp)
        addView(tv("Profil", 28f, TEXT, bold = true))
        val head = card().apply { layoutParams = lp(top = 12) }
        head.addView(tv(if (settings.userName.isBlank()) "Gracz ReflexX" else settings.userName,
            20f, TEXT, bold = true))
        head.addView(tv("Poziom $level • ${Xp.levelTitle(level)} • $xp XP", 14f, CYAN))
        val bar = ProgressBar(this@MainActivity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000; progress = (Xp.levelProgress(xp) * 1000).roundToInt()
            progressDrawable = gradientBg(VIOLET, CYAN, 999)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10)).apply {
                topMargin = dp(8)
            }
        }
        head.addView(bar)
        head.addView(spacer(8))
        val r = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
        r.addView(statBox("Sesje", store.sessionCount().toString()),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        r.addView(statBox("Trafienia", store.totalHits().toString()),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        r.addView(statBox("Seria dni", "${store.streak()} 🔥"),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(r)
        head.addView(spacer(10))
        head.addView(ghostButton("✎  Zmień imię") { editName() })
        addView(head)

        addView(sectionTitle("Odznaki"))
        val earned = earnedBadges()
        Badges.ALL.forEach { badge ->
            val got = badge.id in earned
            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = rounded(if (got) CARD else 0xFF11111B.toInt(), 14,
                    if (got) 0xFF3B2E63.toInt() else 0xFF1E1E2E.toInt())
                setPadding(dp(14), dp(10), dp(14), dp(10))
                layoutParams = lp(bottom = 8)
            }
            row.addView(tv(badge.glyph, 22f, if (got) TEXT else MUTED).apply {
                layoutParams = LinearLayout.LayoutParams(dp(42), ViewGroup.LayoutParams.WRAP_CONTENT)
            })
            val texts = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(tv(badge.name, 15f, if (got) TEXT else MUTED, bold = true))
            texts.addView(tv(badge.desc, 12.5f, MUTED))
            row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(tv(if (got) "✓" else "🔒", 16f, if (got) GREEN else MUTED))
            addView(row)
        }

        addView(sectionTitle("Ustawienia"))
        val setCard = card()
        fun switchRow(label: String, desc: String, value: Boolean, onChange: (Boolean) -> Unit) {
            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, dp(8))
            }
            val texts = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(tv(label, 15.5f, TEXT, bold = true))
            texts.addView(tv(desc, 12.5f, MUTED))
            row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(Switch(this@MainActivity).apply {
                isChecked = value
                setOnCheckedChangeListener { _, checked -> onChange(checked) }
            })
            setCard.addView(row)
        }
        switchRow("Dźwięki", "Efekty trafienia, błędu i sygnał w Audio Reaction", settings.sound) {
            settings.sound = it
        }
        switchRow("Wibracje", "Haptyczne potwierdzenie trafienia i błędu", settings.vibration) {
            settings.vibration = it
        }
        setCard.addView(spacer(8))
        val sizeLabel = tv("Wielkość celów: ${(settings.targetScale * 100).roundToInt()}%", 15.5f, TEXT, bold = true)
        setCard.addView(sizeLabel)
        setCard.addView(tv("Dotyczy Aim Trainera, Flicka i Trackingu.", 12.5f, MUTED))
        setCard.addView(SeekBar(this@MainActivity).apply {
            max = 70; progress = ((settings.targetScale - 0.7f) * 100).roundToInt().coerceIn(0, 70)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    settings.targetScale = 0.7f + p / 100f
                    sizeLabel.text = "Wielkość celów: ${70 + p}%"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })
        setCard.addView(spacer(8))
        val goalLabel = tv("Dzienny cel: ${settings.dailyGoalMin} min", 15.5f, TEXT, bold = true)
        setCard.addView(goalLabel)
        val goalRow = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
        goalRow.addView(ghostButton("− 5 min") {
            settings.dailyGoalMin = max(5, settings.dailyGoalMin - 5)
            goalLabel.text = "Dzienny cel: ${settings.dailyGoalMin} min"
        }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
        goalRow.addView(spacer(8))
        goalRow.addView(ghostButton("+ 5 min") {
            settings.dailyGoalMin = min(120, settings.dailyGoalMin + 5)
            goalLabel.text = "Dzienny cel: ${settings.dailyGoalMin} min"
        }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
        setCard.addView(goalRow)
        setCard.addView(spacer(12))
        val freqNames = listOf("Codziennie", "Co 2 dni", "3× w tygodniu")
        lateinit var freqBtn: Button
        freqBtn = ghostButton("Częstotliwość treningu: ${freqNames[settings.frequency]}") {
            settings.frequency = (settings.frequency + 1) % 3
            freqBtn.text = "Częstotliwość treningu: ${freqNames[settings.frequency]}"
        }
        setCard.addView(freqBtn)
        setCard.addView(tv("Preferencja zapisywana lokalnie — plan i seria dni pomagają jej pilnować.",
            12f, MUTED))
        addView(setCard)

        addView(sectionTitle("Dane"))
        val dataCard = card()
        dataCard.addView(ghostButton("⬇  Eksportuj wyniki do CSV") { exportCsv() })
        dataCard.addView(spacer(10))
        dataCard.addView(ghostButton("⚙  Kalibracja urządzenia") { setScreen(calibrationScreen()) })
        dataCard.addView(spacer(10))
        dataCard.addView(ghostButton("🗑  Usuń wszystkie dane") { confirmReset() })
        dataCard.addView(spacer(8))
        dataCard.addView(tv("Wszystkie dane zapisują się lokalnie na telefonie (SQLite). " +
            "Aplikacja działa offline i nie wymaga konta.", 12.5f, MUTED))
        addView(dataCard)

        addView(spacer(16))
        addView(tv("ReflexX 1.0 • Pomiar zegarem monotonicznym. Wyniki zależą też od opóźnień " +
            "ekranu i urządzenia. Peripheral Vision to trening uwagi przestrzennej, " +
            "nie badanie medyczne wzroku.", 11.5f, MUTED))
    }

    private fun editName() {
        val input = EditText(this).apply {
            setText(settings.userName)
            hint = "Twoje imię"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        }
        AlertDialog.Builder(this)
            .setTitle("Imię w powitaniu")
            .setView(input)
            .setPositiveButton("Zapisz") { _, _ ->
                settings.userName = input.text.toString().trim()
                setScreen(profileScreen())
            }
            .setNegativeButton("Anuluj", null)
            .show()
    }

    private fun confirmReset() {
        AlertDialog.Builder(this)
            .setTitle("Usunąć wszystkie dane?")
            .setMessage("Znikną wyniki, XP, odznaki i historia treningów. Tej operacji nie da się cofnąć.")
            .setPositiveButton("Usuń") { _, _ ->
                store.resetAll()
                Toast.makeText(this, "Dane usunięte.", Toast.LENGTH_SHORT).show()
                setScreen(profileScreen())
            }
            .setNegativeButton("Anuluj", null)
            .show()
    }

    private fun exportCsv() {
        if (store.sessionCount() == 0) {
            Toast.makeText(this, "Brak wyników do eksportu — zagraj najpierw rundę.",
                Toast.LENGTH_LONG).show()
            return
        }
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/csv"
            putExtra(Intent.EXTRA_TITLE, "reflexx-wyniki.csv")
        }
        try {
            @Suppress("DEPRECATION") startActivityForResult(intent, REQ_CSV)
        } catch (e: Exception) {
            Toast.makeText(this, "Nie udało się otworzyć zapisu pliku.", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_CSV && resultCode == RESULT_OK) {
            val uri: Uri = data?.data ?: return
            try {
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(store.exportCsv().toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(this, "Zapisano reflexx-wyniki.csv", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Błąd zapisu CSV: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    // ---------- kalibracja ----------
    private fun calibrationScreen(): View {
        var step = 0
        var greenAtNano = 0L
        var waiting = false
        val rts = mutableListOf<Double>()
        val inputDelays = mutableListOf<Double>()
        val refresh = try {
            @Suppress("DEPRECATION") windowManager.defaultDisplay.refreshRate
        } catch (e: Exception) { 0f }

        lateinit var status: TextView
        lateinit var area: TextView
        val page = scrollPage {
            addView(ghostButton("‹  Wróć") { showTab(currentTab) })
            addView(spacer(14))
            addView(tv("Kalibracja urządzenia", 26f, TEXT, bold = true))
            addView(tv("Dotknij pola, gdy zmieni kolor na zielony (5 prób). Zmierzmy Twój czas " +
                "reakcji oraz opóźnienie obsługi dotyku przez system. To pomaga interpretować " +
                "wyniki, ale nie jest pomiarem laboratoryjnym — nie da się oddzielić opóźnienia " +
                "ekranu od Twojej reakcji bez zewnętrznego sprzętu.", 13.5f, MUTED))
            addView(spacer(10))
            addView(tv("Odświeżanie ekranu: ${if (refresh > 0) "${refresh.roundToInt()} Hz" else "nieznane"}" +
                if (refresh > 0) " (jedna klatka ≈ ${String.format(Locale.US, "%.1f", 1000f / refresh)} ms)" else "",
                14f, CYAN, bold = true))
            status = tv("Próba 1/5 — dotknij pola, aby zacząć", 15f, TEXT, bold = true)
                .apply { layoutParams = lp(top = 14, bottom = 10) }
            addView(status)
            area = TextView(this@MainActivity).apply {
                text = "START"; textSize = 30f; gravity = Gravity.CENTER
                setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
                background = gradientBg(VIOLET, 0xFF6D28D9.toInt(), 22)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(300))
            }
            addView(area)
        }
        area.setOnTouchListener { _, event ->
            if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
                inputDelays += (SystemClock.uptimeMillis() - event.eventTime).toDouble()
                when {
                    step >= 5 -> { /* koniec */ }
                    waiting && greenAtNano > 0 -> {
                        val ms = (SystemClock.elapsedRealtimeNanos() - greenAtNano) / 1_000_000.0
                        rts += ms; step++; waiting = false; greenAtNano = 0
                        feedback(0)
                        if (step >= 5) {
                            area.text = "GOTOWE"
                            area.background = gradientBg(GREEN, CYAN, 22)
                            status.text = "Średnia reakcja: ${Fmt.ms(Stats.mean(rts))} • " +
                                "mediana: ${Fmt.ms(Stats.median(rts))}\n" +
                                "Śr. opóźnienie obsługi dotyku: " +
                                "${String.format(Locale.US, "%.1f", Stats.mean(inputDelays))} ms\n" +
                                "Wyniki w grze obejmują te opóźnienia — porównuj się głównie ze sobą " +
                                "na tym samym telefonie."
                        } else {
                            area.text = "START"
                            area.background = gradientBg(VIOLET, 0xFF6D28D9.toInt(), 22)
                            status.text = "${ms.roundToInt()} ms • Próba ${step + 1}/5 — dotknij, aby kontynuować"
                        }
                    }
                    waiting -> {
                        // falstart w kalibracji: restart oczekiwania
                        calibHandler.removeCallbacksAndMessages(null)
                        status.text = "Za wcześnie! Próba ${step + 1}/5 — dotknij, aby spróbować ponownie"
                        area.text = "START"
                        area.background = gradientBg(0xFF7F1D1D.toInt(), 0xFF991B1B.toInt(), 22)
                        waiting = false
                    }
                    else -> {
                        waiting = true; greenAtNano = 0
                        area.text = "CZEKAJ…"
                        area.background = gradientBg(0xFF7F1D1D.toInt(), 0xFF991B1B.toInt(), 22)
                        status.text = "Próba ${step + 1}/5 — czekaj na zielony"
                        calibHandler.postDelayed({
                            greenAtNano = SystemClock.elapsedRealtimeNanos()
                            area.text = "KLIKAJ!"
                            area.background = gradientBg(0xFF14532D.toInt(), GREEN, 22)
                        }, Random.nextLong(1200, 3500))
                    }
                }
            }
            true
        }
        return page
    }
}
