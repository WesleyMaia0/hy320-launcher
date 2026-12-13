package com.hy320.launcher

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.GridLayout
import android.widget.TextView
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Calendário do mês com feriados nacionais e datas comemorativas. Setas ‹ › (ou CH+/CH−) trocam o mês. */
class CalendarActivity : Activity() {

    private val locale = Locale("pt", "BR")
    private val today = LocalDate.now()
    private var month = YearMonth.from(today)

    private lateinit var grid: GridLayout
    private lateinit var title: TextView
    private lateinit var dayTitle: TextView
    private lateinit var dayInfo: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_calendar)
        grid = findViewById(R.id.calGrid)
        title = findViewById(R.id.calTitle)
        dayTitle = findViewById(R.id.calDayTitle)
        dayInfo = findViewById(R.id.calDayInfo)

        val prev = findViewById<View>(R.id.calPrev)
        val next = findViewById<View>(R.id.calNext)
        prev.setOnClickListener { changeMonth(-1, focusArrow = prev) }
        next.setOnClickListener { changeMonth(1, focusArrow = next) }
        FocusAnim.attach(prev, 1.15f)
        FocusAnim.attach(next, 1.15f)

        buildWeekdays()
        val holiday = Holidays.next(today)
        findViewById<TextView>(R.id.calNextHoliday).text = if (holiday == null) "" else {
            val days = ChronoUnit.DAYS.between(today, holiday.date)
            val whenText = when (days) {
                0L -> "é hoje!"
                1L -> "é amanhã"
                else -> "em $days dias (${holiday.date.format(DateTimeFormatter.ofPattern("d/MM", locale))})"
            }
            "Próximo feriado: ${holiday.name} $whenText"
        }
        render(focusDate = today)
    }

    private fun changeMonth(delta: Long, focusArrow: View? = null) {
        month = month.plusMonths(delta)
        render(focusDate = if (focusArrow == null) month.atDay(1) else null)
        focusArrow?.requestFocus()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_MEDIA_REWIND -> {
            changeMonth(-1); true
        }
        KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
            changeMonth(1); true
        }
        else -> super.onKeyDown(keyCode, event)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildWeekdays() {
        val row = findViewById<GridLayout>(R.id.calWeekdays)
        for (name in listOf("dom", "seg", "ter", "qua", "qui", "sex", "sáb")) {
            row.addView(TextView(this).apply {
                text = name
                gravity = Gravity.CENTER
                setTextColor(getColor(R.color.branco_70))
                textSize = 13f
                layoutParams = GridLayout.LayoutParams().apply { width = dp(60); height = dp(26); setMargins(dp(3), 0, dp(3), 0) }
            })
        }
    }

    private fun render(focusDate: LocalDate?) {
        val monthName = month.month.getDisplayName(TextStyle.FULL_STANDALONE, locale)
        title.text = "${monthName.replaceFirstChar { it.titlecase(locale) }} ${month.year}"

        grid.removeAllViews()
        val first = month.atDay(1)
        val offset = first.dayOfWeek.value % 7 // domingo = 0
        var focusView: View? = null
        for (i in 0 until 42) {
            val date = first.plusDays((i - offset).toLong())
            val inMonth = YearMonth.from(date) == month
            if (i >= 35 && !inMonth && i % 7 == 0) break // sem sexta linha vazia
            val cell = dayCell(date, inMonth)
            grid.addView(cell)
            if (date == focusDate) focusView = cell
        }
        (focusView ?: grid.getChildAt(offset))?.requestFocus()

        val list = Holidays.inMonth(month.year, month.monthValue)
        findViewById<TextView>(R.id.calMonthLabel).text = "Feriados e datas de $monthName"
        findViewById<TextView>(R.id.calList).text = if (list.isEmpty()) "Nenhum feriado neste mês" else
            list.joinToString("\n") { d ->
                val day = d.date.format(DateTimeFormatter.ofPattern("dd EEE", locale))
                (if (d.holiday) "● " else "○ ") + "$day  ${d.name}"
            }
        showDay(focusDate ?: first)
    }

    private fun dayCell(date: LocalDate, inMonth: Boolean): TextView {
        val holidays = Holidays.on(date)
        val isHoliday = holidays.any { it.holiday }
        val isToday = date == today
        return TextView(this).apply {
            text = date.dayOfMonth.toString()
            gravity = Gravity.CENTER
            textSize = 18f
            if (isToday || isHoliday) setTypeface(typeface, Typeface.BOLD)
            setTextColor(
                when {
                    !inMonth -> getColor(R.color.branco_20)
                    isHoliday -> 0xFFFF7AB6.toInt()
                    holidays.isNotEmpty() -> getColor(R.color.roxo_vivo)
                    else -> getColor(R.color.branco)
                }
            )
            background = cellBackground(isToday && inMonth)
            isFocusable = inMonth
            isClickable = inMonth
            layoutParams = GridLayout.LayoutParams().apply { width = dp(60); height = dp(48); setMargins(dp(3), dp(3), dp(3), dp(3)) }
            if (inMonth) {
                FocusAnim.attach(this, 1.12f)
                val base = onFocusChangeListener
                setOnFocusChangeListener { v, has ->
                    base?.onFocusChange(v, has)
                    if (has) showDay(date)
                }
            }
        }
    }

    private fun cellBackground(today: Boolean): StateListDrawable {
        fun shape(fill: Int, stroke: Int) = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(fill)
            if (stroke != 0) setStroke(dp(3), stroke)
        }
        val normal = if (today) getColor(R.color.azul) else Color.TRANSPARENT
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), shape(getColor(R.color.roxo), Color.WHITE))
            addState(intArrayOf(), shape(normal, 0))
        }
    }

    private fun showDay(date: LocalDate) {
        val text = date.format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM 'de' yyyy", locale))
        dayTitle.text = text.replaceFirstChar { it.titlecase(locale) }
        val names = Holidays.on(date)
        val info = mutableListOf<String>()
        if (date == today) info += "Hoje"
        names.forEach { info += if (it.holiday) "Feriado: ${it.name}" else it.name }
        dayInfo.text = info.joinToString(" · ")
    }
}
