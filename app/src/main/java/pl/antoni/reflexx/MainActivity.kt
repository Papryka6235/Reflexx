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
    private var planExercises: List<CustomExercise>? = null
    private var planName = ""
    private var planIndex = 0
    private val planResults = mutableListOf<SessionResult>()

    // edytor własnego treningu
    private var edPlanId = 0L
    private var edName = ""
    private var edExercises = mutableListOf<CustomExercise>()
    private var edMode = "reaction"
    private var edDifficulty = 1
    private var edTrials = 10
    private var edPrecision = false
    private var edNameField: EditText? = null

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
        val VIOLET = Palette.VIOLET
        val CYAN = Palette.CYAN
        val GREEN = Palette.GREEN
        val RED = Palette.RED
        val GOLD = Palette.GOLD
        val MAGENTA = Palette.MAGENTA
        val AMBER = Palette.AMBER
        val PINK = Palette.PINK
        val TEAL = Palette.TEAL
        val LIME = Palette.LIME
        val BLUE = Palette.BLUE
        val ORANGE = Palette.ORANGE
        val INDIGO = Palette.INDIGO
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

        val root = FrameLayout(this).apply { setBackgroundColor(BG) }
        content = FrameLayout(this)
        root.addView(content, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        navBar = buildNav()
        // Pływający pasek wyraźnie nad dolną krawędzią i gestem systemowym.
        root.addView(navBar, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM).apply {
            leftMargin = dp(14); rightMargin = dp(14); bottomMargin = dp(38)
        })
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

    private fun chip(text: String, selected: Boolean, color: Int = VIOLET,
                     onClick: () -> Unit): Button = Button(this).apply {
        this.text = text; textSize = 14f; isAllCaps = false
        setTextColor(if (selected) Color.WHITE else MUTED)
        if (selected) typeface = Typeface.DEFAULT_BOLD
        background = if (selected) gradientBg(color, INDIGO, 999)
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
            setPadding(dp(18), dp(18), dp(18), dp(148)) // miejsce na kompaktowy pływający pasek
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
            background = rounded(0xF2181828.toInt(), 22, 0xFF3A3A5C.toInt())
            elevation = dp(14).toFloat()
            setPadding(dp(6), dp(5), dp(6), dp(5))
        }
        val items = listOf("🏠" to "Start", "⚡" to "Trening", "🎯" to "Testy",
            "📈" to "Postępy", "👤" to "Profil")
        items.forEachIndexed { i, (icon, label) ->
            val b = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(2), dp(5), dp(2), dp(5))
                background = rounded(Color.TRANSPARENT, 14)
                isClickable = true; isFocusable = true
                contentDescription = label
                addView(tv(icon, 26f, MUTED).apply {
                    gravity = Gravity.CENTER; includeFontPadding = false
                }, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(30)))
                addView(tv(label, 11.5f, MUTED).apply {
                    gravity = Gravity.CENTER; includeFontPadding = false
                    setSingleLine(true)
                }, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                setOnClickListener { if (!inGame) showTab(i) }
            }
            bar.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        return bar
    }

    private val navColors = listOf(CYAN, VIOLET, MAGENTA, LIME, AMBER)
    private fun refreshNav() {
        for (i in 0 until navBar.childCount) {
            val b = navBar.getChildAt(i) as LinearLayout
            val selected = i == currentTab
            val icon = b.getChildAt(0) as TextView
            val label = b.getChildAt(1) as TextView
            icon.setTextColor(if (selected) Color.WHITE else MUTED)
            label.setTextColor(if (selected) Color.WHITE else MUTED)
            label.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            b.background = if (selected)
                gradientBg(navColors.getOrElse(i) { VIOLET }, INDIGO, 20)
            else rounded(Color.TRANSPARENT, 20)
        }
    }

    private fun showTab(tab: Int) {
        currentTab = tab
        inGame = false; gameView = null
        refreshNav()
        when (tab) {
            0 -> setScreen(homeScreen())
            1 -> setScreen(trainingScreen())
            2 -> setScreen(testsScreen())
            3 -> setScreen(progressScreen())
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

        // logo
        val logoRow = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        }
        val logoBadge = TextView(this@MainActivity).apply {
            text = "⚡"; textSize = 26f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            background = gradientBg(VIOLET, MAGENTA, 16)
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
            progressDrawable = gradientBg(GREEN, LIME, 999)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10)).apply {
                topMargin = dp(6)
            }
        }
        statsCard.addView(goalBar)
        addView(statsCard)

        addView(spacer(16))
        // szybki start ostatniego trybu (bez planu i listy treningów na Start)
        val quickMode = Modes.byId(last?.mode?.removeSuffix("_pro") ?: "reaction")
        addView(primaryButton(
            if (last == null) "▶  Szybki start — ${quickMode.name}"
            else "▶  Szybki start — ${quickMode.name} (ostatni tryb)",
            quickMode.color, quickMode.color2) {
            openConfig(quickMode.id)
        }.apply { layoutParams = lp() })

        addView(spacer(12))
        val shortcutRow = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val customCard = card(14).apply {
            background = gradientBg(0xFF2A1B4D.toInt(), 0xFF14324A.toInt(), 18)
            isClickable = true
            setOnClickListener { showTab(1) }
        }
        customCard.addView(tv("⚡", 24f, CYAN, bold = true))
        customCard.addView(tv("Mój trening", 16f, TEXT, bold = true))
        customCard.addView(tv("Utwórz własny, customowy plan ćwiczeń", 12.5f, MUTED))
        shortcutRow.addView(customCard,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = dp(6)
            })
        val premiumCard = card(14).apply {
            background = gradientBg(0xFF3D2E07.toInt(), 0xFF3B1030.toInt(), 18)
            isClickable = true
            setOnClickListener { showTab(1) }
        }
        premiumCard.addView(tv("👑", 24f, GOLD, bold = true))
        premiumCard.addView(tv("Premium", 16f, TEXT, bold = true))
        premiumCard.addView(tv(
            if (store.premiumActive())
                "Aktywne: ${Premium.remainingLabel(store.premiumUntil(), System.currentTimeMillis())}"
            else "Treningi Pro i statystyki na 12 h po reklamie", 12.5f, MUTED))
        shortcutRow.addView(premiumCard,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = dp(6)
            })
        addView(shortcutRow)

        addView(spacer(16))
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
        val c = card(14).apply {
            layoutParams = lp(bottom = 10)
            background = rounded(CARD, 18, mode.color)
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        }
        val badge = TextView(this).apply {
            text = mode.glyph; textSize = 20f; gravity = Gravity.CENTER
            setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
            background = gradientBg(mode.color, mode.color2, 14)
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

    // ---------- zakładka Trening: własne plany customowe, pod nimi Premium ----------
    private fun trainingScreen(): View = scrollPage {
        addView(tv("Trening", 28f, TEXT, bold = true))
        addView(tv("Twórz własne, customowe treningi z dowolnych ćwiczeń — " +
            "bez gotowych planów. Ty wybierasz tryby, poziomy i kolejność.", 14f, MUTED))

        // --- Własne plany ---
        addView(sectionTitle("⚡ Moje treningi (customowe)"))
        val plans = store.customPlans()
        if (plans.isEmpty()) {
            val empty = card(20).apply {
                background = gradientBg(0xFF1B1440.toInt(), 0xFF0E2A3A.toInt(), 18)
            }
            empty.addView(tv("Nie masz jeszcze własnego treningu", 17f, TEXT, bold = true)
                .apply { gravity = Gravity.CENTER })
            empty.addView(spacer(6))
            empty.addView(tv("Złóż plan z ulubionych ćwiczeń: wybierz tryby, poziomy " +
                "trudności, liczbę prób i kolejność. Możesz zapisać wiele planów.",
                13.5f, MUTED).apply { gravity = Gravity.CENTER })
            empty.addView(spacer(14))
            empty.addView(primaryButton("＋  Utwórz trening", VIOLET, CYAN) { openPlanEditor(null) })
            addView(empty)
        } else {
            plans.forEach { plan ->
                val c = card().apply { layoutParams = lp(bottom = 12) }
                c.addView(tv(plan.name, 18f, TEXT, bold = true))
                c.addView(tv(plan.summary() + " • " +
                    plan.exercises.joinToString(" → ") { Modes.byId(it.mode).name },
                    12.5f, MUTED))
                plan.exercises.forEachIndexed { i, ex ->
                    val m = Modes.byId(ex.mode)
                    c.addView(tv("${i + 1}. ${m.glyph}  ${ex.label()}", 13.5f, m.color))
                }
                c.addView(spacer(10))
                c.addView(primaryButton("▶  Start treningu", GREEN, TEAL) { startCustomPlan(plan) })
                c.addView(spacer(8))
                val btnRow = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                }
                btnRow.addView(ghostButton("✎  Edytuj") { openPlanEditor(plan) }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        .apply { rightMargin = dp(6) }
                })
                btnRow.addView(ghostButton("🗑  Usuń") { confirmDeletePlan(plan) }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        .apply { leftMargin = dp(6) }
                })
                c.addView(btnRow)
                addView(c)
            }
            addView(primaryButton("＋  Utwórz kolejny trening", VIOLET, MAGENTA) {
                openPlanEditor(null)
            })
        }

        // --- Premium ---
        addView(sectionTitle("👑 Treningi Premium"))
        val premiumActive = store.premiumActive()
        // Rekomendacja Premium — liczona z bieżących danych przy wejściu na ekran.
        // Jest w sekcji Premium, więc nie wypycha „Utwórz trening" pod Pro.
        val recCard = card().apply {
            layoutParams = lp(bottom = 12)
            background = gradientBg(0xFF241040.toInt(), 0xFF0E2A3A.toInt(), 18)
        }
        recCard.addView(tv("🧠 Rekomendacja Premium", 16f, GOLD, bold = true))
        recCard.addView(spacer(6))
        if (premiumActive) {
            val rec = Recommender.recommend(store.all(), System.currentTimeMillis())
            val recMode = Modes.byId(rec.modeId)
            recCard.addView(tv("${recMode.glyph}  ${recMode.name}", 19f, recMode.color, bold = true))
            recCard.addView(spacer(4))
            recCard.addView(tv(rec.reason, 13.5f, MUTED))
            recCard.addView(spacer(12))
            recCard.addView(primaryButton("▶  Ćwicz teraz: ${recMode.name}",
                recMode.color, recMode.color2) { openConfig(rec.modeId) })
        } else {
            recCard.addView(tv("🔒 Inteligentna rekomendacja ćwiczenia", 16f, TEXT, bold = true))
            recCard.addView(spacer(4))
            recCard.addView(tv("Premium analizuje Twoją historię i podpowiada, które " +
                "ćwiczenie warto robić częściej niż inne — na podstawie najsłabszych " +
                "wyników, spadku formy i dawno nie ćwiczonych trybów.", 13.5f, MUTED))
            recCard.addView(spacer(12))
            recCard.addView(primaryButton("👑  Odblokuj Premium na 12 h (reklama)", AMBER, PINK) {
                unlockPremium()
            })
        }
        addView(recCard)
        val pCard = card().apply {
            background = gradientBg(0xFF2E2305.toInt(), 0xFF2A1030.toInt(), 18)
        }
        if (premiumActive) {
            pCard.addView(tv("👑 Premium aktywne — " +
                Premium.remainingLabel(store.premiumUntil(), System.currentTimeMillis()),
                16f, GOLD, bold = true))
            pCard.addView(tv("Treningi Pro i dodatkowe statystyki w Postępach są odblokowane.",
                13f, MUTED))
        } else {
            pCard.addView(tv("Odblokuj na 12 godzin po obejrzeniu reklamy", 16f, GOLD, bold = true))
            pCard.addView(tv("6 treningów Pro o wyższym poziomie trudności oraz dodatkowe " +
                "statystyki w zakładce Postępy. Wszystko, co było darmowe, zostaje darmowe.",
                13f, MUTED))
            pCard.addView(spacer(10))
            pCard.addView(primaryButton("👑  Odblokuj Premium na 12 h (reklama)", AMBER, PINK) {
                unlockPremium()
            })
        }
        addView(pCard)
        addView(spacer(10))
        Premium.MODES.forEach { pm ->
            val base = Modes.byId(pm.baseMode)
            val c = card(14).apply {
                layoutParams = lp(bottom = 10)
                background = rounded(CARD, 18, if (premiumActive) GOLD else 0xFF4A3A10.toInt())
                isClickable = true
                setOnClickListener { startPremium(pm) }
            }
            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            }
            val badge = TextView(this@MainActivity).apply {
                text = if (premiumActive) base.glyph else "🔒"
                textSize = 19f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
                typeface = Typeface.DEFAULT_BOLD
                background = gradientBg(GOLD, base.color, 14)
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
            }
            row.addView(badge)
            val texts = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, dp(8), 0)
            }
            texts.addView(tv("👑 ${pm.name}", 16.5f, TEXT, bold = true))
            texts.addView(tv(pm.desc, 12.5f, MUTED))
            val best = store.bestScore(pm.id)
            if (best != null) texts.addView(
                tv("Rekord Pro: ${Fmt.score(pm.baseMode, best)}", 12.5f, GOLD, bold = true))
            row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(tv(if (premiumActive) "▶" else "👑", 20f, GOLD, bold = true))
            c.addView(row)
            addView(c)
        }
    }

    private fun confirmDeletePlan(plan: CustomPlan) {
        AlertDialog.Builder(this)
            .setTitle("Usunąć trening „${plan.name}”?")
            .setMessage("Plan zniknie z listy. Zapisane wyniki ćwiczeń zostaną w statystykach.")
            .setPositiveButton("Usuń") { _, _ ->
                store.deleteCustomPlan(plan.id)
                Toast.makeText(this, "Trening usunięty.", Toast.LENGTH_SHORT).show()
                setScreen(trainingScreen())
            }
            .setNegativeButton("Anuluj", null)
            .show()
    }

    private fun openPlanEditor(plan: CustomPlan?) {
        edPlanId = plan?.id ?: 0L
        edName = plan?.name ?: ""
        edExercises = plan?.exercises?.toMutableList() ?: mutableListOf()
        edMode = "reaction"; edDifficulty = 1; edTrials = 10; edPrecision = false
        setScreen(planEditorScreen())
    }

    private fun captureEditorName() {
        edNameField?.let { edName = it.text.toString() }
    }

    private fun styledEditText(hintText: String, initial: String, accent: Int): EditText =
        EditText(this).apply {
            setText(initial)
            hint = hintText
            setHintTextColor(0xFF6E6E8C.toInt())
            setTextColor(TEXT); textSize = 17f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            isSingleLine = true
            background = rounded(0xFF141422.toInt(), 16, accent)
            setPadding(dp(18), dp(15), dp(18), dp(15))
            layoutParams = lp()
        }

    private fun planEditorScreen(): View = scrollPage {
        addView(ghostButton("‹  Wróć do Treningu") { showTab(1) })
        addView(spacer(14))
        addView(tv(if (edPlanId == 0L) "＋ Nowy trening" else "✎ Edycja treningu",
            26f, TEXT, bold = true))
        addView(tv("Nazwij plan i dodaj ćwiczenia w wybranej kolejności.", 13.5f, MUTED))
        addView(sectionTitle("Nazwa treningu"))
        val nameField = styledEditText("np. Poranny refleks", edName, VIOLET)
        edNameField = nameField
        addView(nameField)

        addView(sectionTitle("Dodaj ćwiczenie"))
        // wybór trybu: 2 w rzędzie, każdy w swoim kolorze
        Modes.ALL.chunked(2).forEach { pair ->
            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            pair.forEach { mode ->
                row.addView(chip("${mode.glyph} ${mode.name}", edMode == mode.id, mode.color) {
                    captureEditorName()
                    edMode = mode.id
                    edTrials = defaultTrials(mode.id).coerceAtLeast(1)
                    edPrecision = false
                    setScreen(planEditorScreen())
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        .apply { rightMargin = dp(8); bottomMargin = dp(8) }
                })
            }
            if (pair.size == 1) row.addView(View(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
            })
            addView(row)
        }
        val diffRow = chipRow().apply { layoutParams = lp(top = 6) }
        listOf("Łatwy", "Średni", "Trudny").forEachIndexed { i, label ->
            diffRow.addView(chip(label, edDifficulty == i, Palette.DIFFICULTY[i]) {
                captureEditorName(); edDifficulty = i; setScreen(planEditorScreen())
            })
        }
        addView(diffRow)
        if (edMode != "tracking") {
            val tRow = chipRow()
            trialOptions(edMode).filter { it.first > 0 }.forEach { (value, label) ->
                tRow.addView(chip(label, edTrials == value, Modes.byId(edMode).color) {
                    captureEditorName(); edTrials = value; setScreen(planEditorScreen())
                })
            }
            addView(tRow)
        } else {
            addView(tv("Tracking: jedna runda ${listOf(20, 30, 45)[edDifficulty]} s " +
                "(długość zależy od poziomu).", 12.5f, MUTED))
        }
        if (edMode == "flick") {
            val pRow = chipRow()
            pRow.addView(chip("Cele normalne", !edPrecision, CYAN) {
                captureEditorName(); edPrecision = false; setScreen(planEditorScreen())
            })
            pRow.addView(chip("Precyzyjny (małe cele)", edPrecision, MAGENTA) {
                captureEditorName(); edPrecision = true; setScreen(planEditorScreen())
            })
            addView(pRow)
        }
        val selMode = Modes.byId(edMode)
        addView(primaryButton("＋  Dodaj: ${selMode.name}", selMode.color, selMode.color2) {
            captureEditorName()
            edExercises += CustomExercise(edMode, edDifficulty,
                if (edMode == "tracking") 1 else edTrials, edPrecision)
            setScreen(planEditorScreen())
        }.apply { layoutParams = lp(top = 8) })

        addView(sectionTitle("Kolejność ćwiczeń (${edExercises.size})"))
        if (edExercises.isEmpty()) {
            addView(tv("Brak ćwiczeń — dodaj pierwsze powyżej.", 14f, MUTED))
        }
        edExercises.forEachIndexed { i, ex ->
            val m = Modes.byId(ex.mode)
            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = rounded(CARD, 16, m.color)
                setPadding(dp(14), dp(10), dp(10), dp(10))
                layoutParams = lp(bottom = 8)
            }
            row.addView(tv("${i + 1}.", 16f, m.color, bold = true).apply {
                layoutParams = LinearLayout.LayoutParams(dp(30), ViewGroup.LayoutParams.WRAP_CONTENT)
            })
            row.addView(tv("${m.glyph}  ${ex.label()}", 14.5f, TEXT).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            fun smallBtn(label: String, enabled: Boolean, action: () -> Unit) = Button(this@MainActivity).apply {
                text = label; textSize = 16f; isAllCaps = false
                setTextColor(if (enabled) TEXT else 0xFF55556E.toInt())
                background = rounded(CARD2, 12, 0xFF33334F.toInt())
                stateListAnimator = null
                setPadding(dp(10), dp(6), dp(10), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { leftMargin = dp(6) }
                isEnabled = enabled
                setOnClickListener { action() }
            }
            row.addView(smallBtn("↑", i > 0) {
                captureEditorName()
                edExercises = CustomPlans.move(edExercises, i, -1).toMutableList()
                setScreen(planEditorScreen())
            })
            row.addView(smallBtn("↓", i < edExercises.size - 1) {
                captureEditorName()
                edExercises = CustomPlans.move(edExercises, i, 1).toMutableList()
                setScreen(planEditorScreen())
            })
            row.addView(smallBtn("✕", true) {
                captureEditorName()
                edExercises.removeAt(i)
                setScreen(planEditorScreen())
            })
            addView(row)
        }

        addView(spacer(18))
        addView(primaryButton("💾  Zapisz trening", GREEN, TEAL) {
            captureEditorName()
            val name = edName.trim()
            when {
                name.isBlank() -> {
                    Toast.makeText(this@MainActivity,
                        "Podaj nazwę treningu.", Toast.LENGTH_LONG).show()
                    edNameField?.requestFocus()
                }
                edExercises.isEmpty() -> Toast.makeText(this@MainActivity,
                    "Dodaj co najmniej jedno ćwiczenie.", Toast.LENGTH_LONG).show()
                else -> {
                    val id = if (edPlanId == 0L) System.currentTimeMillis() else edPlanId
                    store.upsertCustomPlan(CustomPlan(id, name, edExercises.toList()))
                    Toast.makeText(this@MainActivity,
                        "Zapisano trening „$name”.", Toast.LENGTH_SHORT).show()
                    showTab(1)
                }
            }
        })
        if (edPlanId != 0L) {
            addView(spacer(10))
            addView(ghostButton("🗑  Usuń ten trening") {
                store.customPlans().firstOrNull { it.id == edPlanId }?.let { confirmDeletePlan(it) }
            })
        }
    }

    private fun startCustomPlan(plan: CustomPlan) {
        if (plan.exercises.isEmpty()) {
            Toast.makeText(this, "Ten trening nie ma ćwiczeń — edytuj go i dodaj ćwiczenia.",
                Toast.LENGTH_LONG).show()
            return
        }
        planExercises = plan.exercises
        planName = plan.name
        planIndex = 0
        planResults.clear()
        startPlanStep()
    }

    private fun startPlanStep() {
        val exercises = planExercises ?: return
        if (planIndex >= exercises.size) {
            setScreen(planSummaryScreen())
            return
        }
        val ex = exercises[planIndex]
        startGame(GameConfig(ex.mode, ex.difficulty, ex.trials, ex.precision,
            targetScale = settings.targetScale, choiceRules = savedRules()))
    }

    private fun planSummaryScreen(): View = scrollPage {
        addView(tv("✓ Trening ukończony", 15f, GREEN, bold = true))
        addView(tv(planName.ifBlank { "Mój trening" }, 28f, TEXT, bold = true))
        val totalXp = planResults.sumOf { it.xp }
        val totalMs = planResults.sumOf { it.durationMs }
        addView(tv("${planResults.size} ćwiczeń • ${Fmt.duration(totalMs)} • +$totalXp XP",
            14.5f, CYAN, bold = true))
        addView(spacer(14))
        if (planResults.isEmpty()) {
            addView(tv("Brak zapisanych wyników z tego treningu.", 14f, MUTED))
        }
        planResults.forEachIndexed { i, r ->
            val m = Modes.byId(r.mode)
            val c = card(14).apply {
                layoutParams = lp(bottom = 10)
                background = rounded(CARD, 18, m.color)
            }
            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            }
            val texts = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(tv("${i + 1}. ${m.glyph}  ${m.name} • ${r.difficulty}",
                15.5f, TEXT, bold = true))
            texts.addView(tv("Celność ${Fmt.pct(r.accuracy)} • trafienia ${r.hits} • " +
                "błędy ${r.errors} • +${r.xp} XP", 12.5f, MUTED))
            row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(tv(Fmt.score(r.mode, r.score), 18f, m.color, bold = true))
            c.addView(row)
            addView(c)
        }
        addView(spacer(8))
        addView(primaryButton("⚡  Wróć do Treningu", VIOLET, CYAN) {
            planExercises = null; planResults.clear(); showTab(1)
        })
        addView(spacer(10))
        addView(ghostButton("📈  Zobacz Postępy") {
            planExercises = null; planResults.clear(); showTab(3)
        })
    }

    // ---------- Premium: odblokowanie reklamą ----------
    private fun startPremium(pm: PremiumMode) {
        if (!store.premiumActive()) {
            unlockPremium { startPremium(pm) }
            return
        }
        planExercises = null
        startGame(GameConfig(pm.baseMode, 2, pm.trials,
            precision = pm.baseMode == "flick",
            targetScale = settings.targetScale, choiceRules = savedRules(), pro = true))
    }

    private fun unlockPremium(onUnlocked: () -> Unit = { showTab(currentTab) }) {
        if (store.premiumActive()) {
            Toast.makeText(this, "👑 Premium aktywne — " +
                Premium.remainingLabel(store.premiumUntil(), System.currentTimeMillis()),
                Toast.LENGTH_LONG).show()
            onUnlocked()
            return
        }
        if (!AdsConfig.adsActive) {
            showInfoDialog("👑 Premium wkrótce",
                "Treningi Premium będą dostępne po aktywacji reklam w aplikacji. " +
                "Wszystkie darmowe tryby i własne treningi działają bez zmian.")
            return
        }
        if (settings.adsConsent < 0) {
            showAdsConsentDialog { unlockPremium(onUnlocked) }
            return
        }
        Toast.makeText(this, "Ładowanie reklamy…", Toast.LENGTH_SHORT).show()
        StartIoRewardedProvider.show(this,
            personalized = settings.adsConsent == 1,
            onReward = {
                store.setPremiumUntil(Premium.unlockUntil(System.currentTimeMillis()))
                Toast.makeText(this,
                    "👑 Premium odblokowane na 12 godzin!", Toast.LENGTH_LONG).show()
                onUnlocked()
            },
            onUnavailable = {
                showInfoDialog("Reklama niedostępna",
                    "Nie udało się załadować reklamy (brak sieci albo brak reklamy " +
                    "dla Twojego regionu). Premium nie zostało odblokowane — " +
                    "spróbuj ponownie za chwilę.")
            },
            onClosedWithoutReward = {
                Toast.makeText(this,
                    "Reklama zamknięta przed końcem — Premium nie zostało odblokowane.",
                    Toast.LENGTH_LONG).show()
            })
    }

    private fun showInfoDialog(title: String, message: String) {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(CARD, 22, GOLD)
            setPadding(dp(22), dp(20), dp(22), dp(20))
        }
        col.addView(tv(title, 20f, TEXT, bold = true))
        col.addView(spacer(8))
        col.addView(tv(message, 14.5f, MUTED))
        col.addView(spacer(16))
        lateinit var dialog: AlertDialog
        col.addView(primaryButton("Rozumiem", VIOLET, CYAN) { dialog.dismiss() })
        dialog = AlertDialog.Builder(this).setView(col).create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
    }

    private fun showAdsConsentDialog(onChosen: () -> Unit) {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(CARD, 22, VIOLET)
            setPadding(dp(22), dp(20), dp(22), dp(20))
        }
        col.addView(tv("👑 Reklamy Premium", 20f, TEXT, bold = true))
        col.addView(spacer(8))
        col.addView(tv("Premium odblokowujesz, oglądając reklamę Start.io. Reklama może " +
            "być spersonalizowana (dopasowana do Twoich zainteresowań, z użyciem " +
            "identyfikatora reklamowego) albo niespersonalizowana. Wybór możesz " +
            "zmienić w Profilu. Treningi i wyniki zawsze zostają na telefonie.",
            14f, MUTED))
        col.addView(spacer(16))
        lateinit var dialog: AlertDialog
        col.addView(primaryButton("Zgadzam się na spersonalizowane", VIOLET, MAGENTA) {
            settings.adsConsent = 1; dialog.dismiss(); onChosen()
        })
        col.addView(spacer(10))
        col.addView(ghostButton("Tylko niespersonalizowane") {
            settings.adsConsent = 0; dialog.dismiss(); onChosen()
        })
        col.addView(spacer(10))
        col.addView(ghostButton("Anuluj") { dialog.dismiss() })
        dialog = AlertDialog.Builder(this).setView(col).create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
    }

    /** Ładny dialog z polem tekstowym w kolorystyce aplikacji. */
    private fun showStyledTextDialog(
        title: String, hint: String, initial: String, accent: Int,
        saveLabel: String = "Zapisz", onSave: (String) -> Unit
    ) {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(CARD, 24, accent)
            setPadding(dp(22), dp(20), dp(22), dp(20))
        }
        col.addView(tv(title, 21f, TEXT, bold = true))
        col.addView(spacer(14))
        val input = styledEditText(hint, initial, accent)
        input.setSelection(input.text.length)
        col.addView(input)
        val error = tv("", 13f, RED, bold = true).apply { visibility = View.GONE }
        col.addView(error)
        col.addView(spacer(16))
        lateinit var dialog: AlertDialog
        col.addView(primaryButton(saveLabel, accent, INDIGO) {
            val value = input.text.toString().trim()
            if (value.isBlank()) {
                error.text = "Pole nie może być puste."
                error.visibility = View.VISIBLE
                input.requestFocus()
            } else {
                dialog.dismiss()
                onSave(value)
            }
        })
        col.addView(spacer(10))
        col.addView(ghostButton("Anuluj") { dialog.dismiss() })
        dialog = AlertDialog.Builder(this).setView(col).create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        input.requestFocus()
        dialog.window?.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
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
            diffRow.addView(chip(label, cfgDifficulty == i, Palette.DIFFICULTY[i]) {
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
                tRow.addView(chip(label, cfgTrials == value, mode.color) {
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
            pRow.addView(chip("Wyłączony", !cfgPrecision, CYAN) { cfgPrecision = false; setScreen(configScreen()) })
            pRow.addView(chip("Włączony (małe cele)", cfgPrecision, MAGENTA) { cfgPrecision = true; setScreen(configScreen()) })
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
                row.addView(chip(ChoiceStimuli.actionName(cfgRules[i]), true, stim.color) {
                    cfgRules[i] = (cfgRules[i] + 1) % 3
                    settings.choiceRules = cfgRules.joinToString(",")
                    setScreen(configScreen())
                })
                addView(row)
            }
        }

        addView(spacer(22))
        addView(primaryButton("▶  Start — ${mode.name}", mode.color, mode.color2) {
            planExercises = null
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
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Bezpieczny odstęp od paska statusu — HUD wyraźnie widoczny i wygodny do tapnięcia.
            setPadding(0, dp(32), 0, 0)
        }
        // pasek HUD
        val hud = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0xFF10101A.toInt())
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        val hudText = tv(if (config.pro) "👑 ${mode.name} Pro" else mode.name, 14f, TEXT, bold = true).apply {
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
                hudText.text = "${if (config.pro) "👑 " else ""}${mode.name}${if (config.pro) " Pro" else ""}\n$text"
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
            gameView?.cancel(); planExercises = null; planResults.clear(); showTab(currentTab)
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
        val sessionMode = if (config.pro) "${config.mode}_pro" else config.mode
        val previous = store.forMode(sessionMode, 1).firstOrNull()
        val prevBest = store.bestScore(sessionMode)
        val isRecord = prevBest != null && score > 0 &&
            (if (mode.lowerBetter) score < prevBest else score > prevBest)
        val badgesBefore = earnedBadges()
        val result = SessionResult(
            mode = sessionMode, ts = System.currentTimeMillis(),
            durationMs = outcome.durationMs, score = score, avgMs = avg,
            medianMs = Stats.median(outcome.timesMs),
            bestMs = outcome.timesMs.minOrNull() ?: 0.0,
            worstMs = outcome.timesMs.maxOrNull() ?: 0.0,
            hits = outcome.hits, errors = outcome.errors, accuracy = accuracy,
            xp = xp, difficulty = if (config.pro) "Premium Pro"
                else listOf("Łatwy", "Średni", "Trudny")[config.difficulty],
            detail = outcome.detail
        )
        store.insert(result)
        if (planExercises != null) planResults += result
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
        addView(tv("${if (config.pro) "👑 " else ""}${mode.glyph}  ${mode.name}${if (config.pro) " Pro" else ""}", 27f, TEXT, bold = true))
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
        val exercises = planExercises
        if (exercises != null && planIndex < exercises.size - 1) {
            addView(primaryButton("▶  Następne ćwiczenie (${planIndex + 2}/${exercises.size})",
                GREEN, TEAL) {
                planIndex++; startPlanStep()
            })
            addView(spacer(10))
        } else if (exercises != null) {
            addView(primaryButton("✓  Podsumowanie treningu", GREEN, TEAL) {
                planIndex++; startPlanStep()
            })
            addView(spacer(10))
        }
        addView(primaryButton("↻  Zagraj ponownie") { startGame(config) })
        addView(spacer(10))
        addView(ghostButton("Zmień ustawienia trybu") { planExercises = null; openConfig(result.mode.removeSuffix("_pro")) })
        addView(spacer(10))
        addView(ghostButton("Start") { planExercises = null; planResults.clear(); showTab(0) })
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
        listOf(7 to "7 dni", 30 to "30 dni", 3650 to "Wszystko").forEachIndexed { i, (days, label) ->
            rangeRow.addView(chip(label, progressRangeDays == days,
                listOf(CYAN, MAGENTA, AMBER)[i]) {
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
            points = inRange.map { it.accuracy }; color = MAGENTA; unit = "%"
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

        // --- dodatkowe statystyki Premium ---
        addView(sectionTitle("👑 Statystyki Premium"))
        if (!store.premiumActive()) {
            val locked = card().apply {
                background = gradientBg(0xFF2E2305.toInt(), 0xFF2A1030.toInt(), 18)
            }
            locked.addView(tv("🔒 Odblokuj dodatkowe statystyki na 12 h", 16f, GOLD, bold = true))
            locked.addView(spacer(6))
            locked.addView(tv("Spójność wyników, trend 7 vs 30 dni, najlepsze i najgorsze " +
                "sesje, rozkład celności, skuteczność wg poziomu trudności, najdłuższa " +
                "seria i aktywność wg dni tygodnia — wyłącznie z Twoich realnych danych.",
                13.5f, MUTED))
            locked.addView(spacer(12))
            locked.addView(primaryButton("👑  Odblokuj Premium (reklama)", AMBER, PINK) {
                unlockPremium { setScreen(progressScreen()) }
            })
            addView(locked)
        } else {
            val ps = card().apply {
                background = rounded(CARD, 18, GOLD)
            }
            ps.addView(tv("👑 Premium aktywne — " +
                Premium.remainingLabel(store.premiumUntil(), System.currentTimeMillis()),
                14.5f, GOLD, bold = true))
            // spójność per tryb
            ps.addView(spacer(10))
            ps.addView(tv("Spójność wyników (rozrzut)", 15.5f, TEXT, bold = true))
            var anyConsistency = false
            Modes.ALL.forEach { mode ->
                val scores = all.filter { it.mode == mode.id }.map { it.score }
                if (scores.size >= 2) {
                    anyConsistency = true
                    val pct = PremiumStats.consistencyPct(scores)
                    ps.addView(tv("${mode.glyph} ${mode.name}: ±${pct.roundToInt()}% — " +
                        PremiumStats.consistencyLabel(pct), 13.5f, mode.color))
                }
            }
            if (!anyConsistency) ps.addView(tv(
                "Zagraj co najmniej 2 sesje w jednym trybie, aby zobaczyć spójność.",
                13f, MUTED))
            // trend 7 vs 30 dni
            ps.addView(spacer(12))
            ps.addView(tv("Trend: ostatnie 7 dni vs wcześniejsze 23 dni", 15.5f, TEXT, bold = true))
            var anyTrend = false
            Modes.ALL.forEach { mode ->
                val recent = PremiumStats.avgInRange(all, mode.id, now - week, now + 1)
                val earlier = PremiumStats.avgInRange(all, mode.id, now - 30L * 86400000, now - week)
                if (recent > 0 && earlier > 0) {
                    anyTrend = true
                    ps.addView(tv("${mode.glyph} ${mode.name}: ${Fmt.score(mode.id, recent)} " +
                        "vs ${Fmt.score(mode.id, earlier)} — " +
                        Fmt.signedDelta(mode.id, recent, earlier), 13.5f, mode.color))
                }
            }
            if (!anyTrend) ps.addView(tv(
                "Brak danych z obu okresów w tym samym trybie.", 13f, MUTED))
            // najlepsze / najgorsze sesje
            ps.addView(spacer(12))
            ps.addView(tv("Najlepsze i najgorsze sesje", 15.5f, TEXT, bold = true))
            val fmtDay = SimpleDateFormat("dd.MM.yyyy", Locale("pl", "PL"))
            var anyBest = false
            Modes.ALL.forEach { mode ->
                val bestS = PremiumStats.bestSession(all, mode.id)
                val worstS = PremiumStats.worstSession(all, mode.id)
                if (bestS != null && worstS != null && bestS.ts != worstS.ts) {
                    anyBest = true
                    ps.addView(tv("${mode.glyph} ${mode.name}: najlepsza " +
                        "${Fmt.score(mode.id, bestS.score)} (${fmtDay.format(Date(bestS.ts))}), " +
                        "najgorsza ${Fmt.score(mode.id, worstS.score)} " +
                        "(${fmtDay.format(Date(worstS.ts))})", 13.5f, mode.color))
                }
            }
            if (!anyBest) ps.addView(tv("Zagraj więcej sesji, aby porównać skrajne wyniki.",
                13f, MUTED))
            // rozkład celności
            ps.addView(spacer(12))
            ps.addView(tv("Rozkład celności sesji", 15.5f, TEXT, bold = true))
            val dist = PremiumStats.accuracyDistribution(all)
            val distLabels = listOf("<50%", "50–69%", "70–84%", "85–94%", "95–100%")
            val distColors = listOf(RED, ORANGE, AMBER, LIME, GREEN)
            val maxDist = max(1, dist.maxOrNull() ?: 1)
            dist.forEachIndexed { i, count ->
                val bar = "█".repeat((count * 18 / maxDist).coerceAtLeast(if (count > 0) 1 else 0))
                ps.addView(tv("${distLabels[i]}  $bar $count", 13.5f, distColors[i]))
            }
            // skuteczność wg trudności
            ps.addView(spacer(12))
            ps.addView(tv("Celność wg poziomu trudności", 15.5f, TEXT, bold = true))
            val byDiff = PremiumStats.byDifficulty(all)
            listOf("Łatwy", "Średni", "Trudny", "Premium Pro").forEachIndexed { i, label ->
                val v = byDiff[label]
                if (v != null) ps.addView(tv(
                    "$label: ${Fmt.pct(v.first)} (${v.second} sesji)", 13.5f,
                    if (label == "Premium Pro") GOLD else Palette.DIFFICULTY[i]))
            }
            // serie i dni tygodnia
            ps.addView(spacer(12))
            ps.addView(tv("Regularność", 15.5f, TEXT, bold = true))
            ps.addView(tv("Najdłuższa seria: ${PremiumStats.longestStreak(store.dayKeys())} dni " +
                "• bieżąca: ${store.streak()} dni", 13.5f, ORANGE))
            val offset = java.util.TimeZone.getDefault()
                .getOffset(System.currentTimeMillis()).toLong()
            val weekday = PremiumStats.weekdayActivity(
                all.map { Streaks.dayKey(it.ts, offset) })
            val dayNames = listOf("pon", "wt", "śr", "czw", "pt", "sob", "niedz")
            val maxDay = max(1, weekday.maxOrNull() ?: 1)
            weekday.forEachIndexed { i, count ->
                val bar = "█".repeat((count * 18 / maxDay).coerceAtLeast(if (count > 0) 1 else 0))
                ps.addView(tv("${dayNames[i]}  $bar $count sesji", 13.5f,
                    Palette.CHART[i % Palette.CHART.size]))
            }
            addView(ps)
        }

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

        addView(sectionTitle("👑 Premium"))
        val premCard = card().apply { background = rounded(CARD, 18, GOLD) }
        if (store.premiumActive()) {
            premCard.addView(tv("👑 Premium aktywne — " +
                Premium.remainingLabel(store.premiumUntil(), System.currentTimeMillis()),
                15.5f, GOLD, bold = true))
            premCard.addView(tv("Treningi Pro w zakładce Trening i dodatkowe statystyki " +
                "w Postępach są odblokowane.", 13f, MUTED))
        } else {
            premCard.addView(tv("Treningi Pro i dodatkowe statystyki na 12 h po reklamie.",
                14.5f, TEXT))
            premCard.addView(spacer(10))
            premCard.addView(primaryButton("👑  Odblokuj Premium (reklama)", AMBER, PINK) {
                unlockPremium { setScreen(profileScreen()) }
            })
        }
        premCard.addView(spacer(10))
        premCard.addView(ghostButton("Zgoda na reklamy: " + when (settings.adsConsent) {
            1 -> "spersonalizowane"; 0 -> "niespersonalizowane"; else -> "nie wybrano"
        }) {
            showAdsConsentDialog { setScreen(profileScreen()) }
        })
        addView(premCard)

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
        dataCard.addView(tv("Wyniki i plany zapisują się lokalnie na telefonie (SQLite). " +
            "Trening działa offline i nie wymaga konta; internet jest używany tylko " +
            "do reklam Premium (Start.io).", 12.5f, MUTED))
        addView(dataCard)

        addView(spacer(16))
        addView(tv("ReflexX 1.1 • Pomiar zegarem monotonicznym. Wyniki zależą też od opóźnień " +
            "ekranu i urządzenia. Peripheral Vision to trening uwagi przestrzennej, " +
            "nie badanie medyczne wzroku. Reklamy Premium obsługuje Start.io.", 11.5f, MUTED))
    }

    private fun editName() {
        showStyledTextDialog(
            title = "✎ Twoje imię",
            hint = "Wpisz imię do powitania",
            initial = settings.userName,
            accent = VIOLET,
            saveLabel = "💾  Zapisz imię"
        ) { value ->
            settings.userName = value
            Toast.makeText(this, "Cześć, $value!", Toast.LENGTH_SHORT).show()
            setScreen(profileScreen())
        }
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
