package pl.antoni.reflexx

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Prosty wykres liniowy na Canvas (bez zewnętrznych bibliotek). */
class ChartView(context: Context) : View(context) {
    var points: List<Double> = emptyList()
    var color: Int = 0xFF8B5CF6.toInt()
    var unit: String = "ms"
    var emptyText: String = "Brak danych — zagraj pierwszą rundę"

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = resources.displayMetrics.density
    private fun dp(v: Float) = v * d

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paint.color = 0xFF14141F.toInt(); paint.style = Paint.Style.FILL
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), dp(16f), dp(16f), paint)
        val data = points.filter { it > 0 || unit == "%" }
        if (data.isEmpty()) {
            text.color = 0xFF8E8EA8.toInt(); text.textSize = dp(14f); text.textAlign = Paint.Align.CENTER
            canvas.drawText(emptyText, width / 2f, height / 2f, text)
            return
        }
        val padL = dp(46f); val padR = dp(14f); val padT = dp(16f); val padB = dp(22f)
        val w = width - padL - padR; val h = height - padT - padB
        var minV = data.minOrNull() ?: 0.0; var maxV = data.maxOrNull() ?: 1.0
        if (maxV - minV < 1.0) { maxV += 0.5; minV = max(0.0, minV - 0.5) }
        val span = maxV - minV
        minV -= span * 0.12; maxV += span * 0.12
        // siatka + etykiety
        text.textSize = dp(11f); text.textAlign = Paint.Align.RIGHT
        for (i in 0..3) {
            val v = minV + (maxV - minV) * i / 3
            val y = padT + h - (h * i / 3)
            paint.color = 0xFF26263A.toInt(); paint.strokeWidth = 1f; paint.style = Paint.Style.STROKE
            canvas.drawLine(padL, y, width - padR, y, paint)
            paint.style = Paint.Style.FILL
            text.color = 0xFF8E8EA8.toInt()
            canvas.drawText("${v.roundToInt()}", padL - dp(6f), y + dp(4f), text)
        }
        fun px(i: Int) = if (data.size == 1) padL + w / 2 else padL + w * i / (data.size - 1)
        fun py(v: Double) = padT + h - ((v - minV) / (maxV - minV) * h).toFloat()
        // wypełnienie pod linią
        val fill = Path()
        data.forEachIndexed { i, v ->
            if (i == 0) fill.moveTo(px(i), py(v)) else fill.lineTo(px(i), py(v))
        }
        fill.lineTo(px(data.size - 1), padT + h); fill.lineTo(px(0), padT + h); fill.close()
        paint.color = color; paint.alpha = 36; paint.style = Paint.Style.FILL
        canvas.drawPath(fill, paint); paint.alpha = 255
        // linia
        val line = Path()
        data.forEachIndexed { i, v ->
            if (i == 0) line.moveTo(px(i), py(v)) else line.lineTo(px(i), py(v))
        }
        paint.color = color; paint.strokeWidth = dp(2.5f); paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
        canvas.drawPath(line, paint)
        paint.style = Paint.Style.FILL
        data.forEachIndexed { i, v ->
            paint.color = 0xFF0B0B12.toInt(); canvas.drawCircle(px(i), py(v), dp(4.5f), paint)
            paint.color = color; canvas.drawCircle(px(i), py(v), dp(3f), paint)
        }
        // ostatnia wartość
        text.textAlign = Paint.Align.RIGHT; text.textSize = dp(12f); text.color = color
        text.isFakeBoldText = true
        canvas.drawText("ostatnio: ${data.last().roundToInt()} $unit", width - padR, dp(14f), text)
        text.isFakeBoldText = false
        min(1, 1) // no-op, unika ostrzeżeń o nieużytym imporcie w starszych kompilatorach
    }
}
