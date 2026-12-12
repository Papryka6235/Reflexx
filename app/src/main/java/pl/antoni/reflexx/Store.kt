package pl.antoni.reflexx

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Lokalna baza wyników (SQLite) + ustawienia. Offline, bez konta. */
class Store(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "reflexx.db", null, 1) {

    val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("reflexx_prefs", Context.MODE_PRIVATE)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE sessions(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                mode TEXT NOT NULL, ts INTEGER NOT NULL, duration_ms INTEGER NOT NULL,
                score REAL NOT NULL, avg_ms REAL NOT NULL, median_ms REAL NOT NULL,
                best_ms REAL NOT NULL, worst_ms REAL NOT NULL,
                hits INTEGER NOT NULL, errors INTEGER NOT NULL, accuracy REAL NOT NULL,
                xp INTEGER NOT NULL, difficulty TEXT NOT NULL, detail TEXT NOT NULL)"""
        )
        db.execSQL("CREATE INDEX idx_sessions_mode_ts ON sessions(mode, ts)")
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) { /* v1 */ }

    fun insert(r: SessionResult): Long {
        val v = ContentValues().apply {
            put("mode", r.mode); put("ts", r.ts); put("duration_ms", r.durationMs)
            put("score", r.score); put("avg_ms", r.avgMs); put("median_ms", r.medianMs)
            put("best_ms", r.bestMs); put("worst_ms", r.worstMs)
            put("hits", r.hits); put("errors", r.errors); put("accuracy", r.accuracy)
            put("xp", r.xp); put("difficulty", r.difficulty); put("detail", r.detail)
        }
        return writableDatabase.insert("sessions", null, v)
    }

    private fun readAll(where: String?, args: Array<String>?, limit: Int): List<SessionResult> {
        val out = mutableListOf<SessionResult>()
        readableDatabase.query(
            "sessions", null, where, args, null, null, "ts DESC",
            if (limit > 0) limit.toString() else null
        ).use { c ->
            while (c.moveToNext()) {
                out += SessionResult(
                    mode = c.getString(c.getColumnIndexOrThrow("mode")),
                    ts = c.getLong(c.getColumnIndexOrThrow("ts")),
                    durationMs = c.getLong(c.getColumnIndexOrThrow("duration_ms")),
                    score = c.getDouble(c.getColumnIndexOrThrow("score")),
                    avgMs = c.getDouble(c.getColumnIndexOrThrow("avg_ms")),
                    medianMs = c.getDouble(c.getColumnIndexOrThrow("median_ms")),
                    bestMs = c.getDouble(c.getColumnIndexOrThrow("best_ms")),
                    worstMs = c.getDouble(c.getColumnIndexOrThrow("worst_ms")),
                    hits = c.getInt(c.getColumnIndexOrThrow("hits")),
                    errors = c.getInt(c.getColumnIndexOrThrow("errors")),
                    accuracy = c.getDouble(c.getColumnIndexOrThrow("accuracy")),
                    xp = c.getInt(c.getColumnIndexOrThrow("xp")),
                    difficulty = c.getString(c.getColumnIndexOrThrow("difficulty")),
                    detail = c.getString(c.getColumnIndexOrThrow("detail"))
                )
            }
        }
        return out
    }

    fun all(limit: Int = 0): List<SessionResult> = readAll(null, null, limit)
    fun forMode(mode: String, limit: Int = 0): List<SessionResult> =
        readAll("mode=?", arrayOf(mode), limit)
    fun last(): SessionResult? = all(1).firstOrNull()
    fun previousOf(mode: String, beforeTs: Long): SessionResult? =
        readAll("mode=? AND ts<?", arrayOf(mode, beforeTs.toString()), 1).firstOrNull()

    fun bestScore(mode: String): Double? {
        val rows = forMode(mode)
        if (rows.isEmpty()) return null
        return if (Modes.byId(mode).lowerBetter)
            rows.map { it.score }.filter { it > 0 }.minOrNull()
        else rows.map { it.score }.maxOrNull()
    }

    fun totalXp(): Int = all().sumOf { it.xp }
    fun totalHits(): Int = all().sumOf { it.hits }
    fun sessionCount(): Int = all().size
    fun modesPlayed(): Int = all().map { it.mode.removeSuffix("_pro") }.toSet().size
    fun bestAccuracy(): Double = all().maxOfOrNull { it.accuracy } ?: 0.0
    fun bestTracking(): Double = forMode("tracking").maxOfOrNull { it.score } ?: 0.0
    fun bestReactionAvg(): Double =
        forMode("reaction").map { it.avgMs }.filter { it > 0 }.minOrNull() ?: 0.0

    fun todayDurationMs(): Long {
        val start = startOfDay(System.currentTimeMillis())
        return all().filter { it.ts >= start }.sumOf { it.durationMs }
    }
    fun durationSince(sinceTs: Long): Long = all().filter { it.ts >= sinceTs }.sumOf { it.durationMs }

    fun dayKeys(): Set<Long> {
        val offset = TimeZone.getDefault().getOffset(System.currentTimeMillis()).toLong()
        return all().map { Streaks.dayKey(it.ts, offset) }.toSet()
    }
    fun streak(): Int {
        val now = System.currentTimeMillis()
        val offset = TimeZone.getDefault().getOffset(now).toLong()
        return Streaks.currentStreak(dayKeys(), Streaks.dayKey(now, offset))
    }

    /** mode -> (średnia celność, średni czas, liczba sesji) z ostatnich 30 dni. */
    fun perModeRecent(): Map<String, Triple<Double, Double, Int>> {
        val since = System.currentTimeMillis() - 30L * 86400000
        return all().filter { it.ts >= since }.groupBy { it.mode }.mapValues { (_, rows) ->
            Triple(
                Stats.mean(rows.map { it.accuracy }),
                Stats.mean(rows.map { it.avgMs }.filter { v -> v > 0 }),
                rows.size
            )
        }
    }

    fun hasRecord(): Boolean = prefs.getBoolean("has_record", false)
    fun markRecord() { prefs.edit().putBoolean("has_record", true).apply() }

    fun resetAll() {
        writableDatabase.delete("sessions", null, null)
        // Premium i zgoda reklam zostają (odblokowanie nie jest danymi treningowymi).
        prefs.edit().remove("has_record").remove("badges_seen")
            .remove("custom_plans").apply()
    }

    // --- własne plany treningowe (customowe, tworzone przez użytkownika) ---
    fun customPlans(): List<CustomPlan> =
        CustomPlans.decode(prefs.getString("custom_plans", "") ?: "")
    fun saveCustomPlans(plans: List<CustomPlan>) {
        prefs.edit().putString("custom_plans", CustomPlans.encode(plans)).apply()
    }
    fun upsertCustomPlan(plan: CustomPlan) {
        val plans = customPlans().toMutableList()
        val idx = plans.indexOfFirst { it.id == plan.id }
        if (idx >= 0) plans[idx] = plan else plans += plan
        saveCustomPlans(plans)
    }
    fun deleteCustomPlan(id: Long) =
        saveCustomPlans(customPlans().filter { it.id != id })

    // --- premium (12 h po reklamie z nagrodą) ---
    fun premiumUntil(): Long = prefs.getLong("premium_until", 0L)
    fun setPremiumUntil(untilMs: Long) {
        prefs.edit().putLong("premium_until", untilMs).apply()
    }
    fun premiumActive(nowMs: Long = System.currentTimeMillis()): Boolean =
        Premium.isActive(premiumUntil(), nowMs)

    fun exportCsv(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val sb = StringBuilder()
        sb.append("data;tryb;poziom;czas_trwania_s;wynik;jednostka;srednia_ms;mediana_ms;najlepszy_ms;najgorszy_ms;trafienia;bledy;celnosc_proc;xp;szczegoly\n")
        for (r in all().reversed()) {
            sb.append(
                listOf(
                    fmt.format(Date(r.ts)), Modes.byId(r.mode).name, r.difficulty,
                    (r.durationMs / 1000).toString(),
                    String.format(Locale.US, "%.1f", r.score), Modes.byId(r.mode).scoreUnit,
                    String.format(Locale.US, "%.1f", r.avgMs),
                    String.format(Locale.US, "%.1f", r.medianMs),
                    String.format(Locale.US, "%.1f", r.bestMs),
                    String.format(Locale.US, "%.1f", r.worstMs),
                    r.hits.toString(), r.errors.toString(),
                    String.format(Locale.US, "%.1f", r.accuracy),
                    r.xp.toString(), Fmt.csvEscape(r.detail).replace(';', ',')
                ).joinToString(";")
            ).append("\n")
        }
        return sb.toString()
    }

    companion object {
        fun startOfDay(ts: Long): Long {
            val cal = java.util.Calendar.getInstance()
            cal.timeInMillis = ts
            cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
            cal.set(java.util.Calendar.MINUTE, 0)
            cal.set(java.util.Calendar.SECOND, 0)
            cal.set(java.util.Calendar.MILLISECOND, 0)
            return cal.timeInMillis
        }
    }
}

/** Ustawienia użytkownika (SharedPreferences). */
class Settings(private val prefs: SharedPreferences) {
    var sound: Boolean
        get() = prefs.getBoolean("sound", true); set(v) = prefs.edit().putBoolean("sound", v).apply()
    var vibration: Boolean
        get() = prefs.getBoolean("vibration", true); set(v) = prefs.edit().putBoolean("vibration", v).apply()
    /** Mnożnik wielkości celów 0.7–1.4. */
    var targetScale: Float
        get() = prefs.getFloat("target_scale", 1.0f); set(v) = prefs.edit().putFloat("target_scale", v).apply()
    var dailyGoalMin: Int
        get() = prefs.getInt("daily_goal_min", 15); set(v) = prefs.edit().putInt("daily_goal_min", v).apply()
    /** 0=codziennie, 1=co 2 dni, 2=3× w tygodniu */
    var frequency: Int
        get() = prefs.getInt("frequency", 0); set(v) = prefs.edit().putInt("frequency", v).apply()
    var userName: String
        get() = prefs.getString("user_name", "") ?: ""; set(v) = prefs.edit().putString("user_name", v).apply()
    /** Zgoda reklam: -1 nie pytano, 0 tylko niespersonalizowane, 1 spersonalizowane. */
    var adsConsent: Int
        get() = prefs.getInt("ads_consent", -1); set(v) = prefs.edit().putInt("ads_consent", v).apply()
    var choiceRules: String
        get() = prefs.getString("choice_rules", "") ?: ""
        set(v) = prefs.edit().putString("choice_rules", v).apply()
}
