package com.hy320.launcher

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** Feriados nacionais do Brasil e datas comemorativas, calculados para qualquer ano. */
object Holidays {

    class Day(val date: LocalDate, val name: String, val holiday: Boolean)

    private val cache = HashMap<Int, List<Day>>()

    fun of(year: Int): List<Day> = cache.getOrPut(year) {
        val easter = easter(year)
        fun fixed(m: Int, d: Int, name: String, holiday: Boolean = true) = Day(LocalDate.of(year, m, d), name, holiday)
        fun nthSunday(m: Int, n: Int) = LocalDate.of(year, m, 1)
            .with(TemporalAdjusters.dayOfWeekInMonth(n, DayOfWeek.SUNDAY))
        listOf(
            fixed(1, 1, "Confraternização Universal"),
            Day(easter.minusDays(48), "Carnaval (ponto facultativo)", false),
            Day(easter.minusDays(47), "Carnaval (ponto facultativo)", false),
            Day(easter.minusDays(46), "Quarta-feira de Cinzas", false),
            Day(easter.minusDays(2), "Sexta-feira Santa", true),
            Day(easter, "Páscoa", false),
            fixed(4, 21, "Tiradentes"),
            fixed(5, 1, "Dia do Trabalho"),
            Day(nthSunday(5, 2), "Dia das Mães", false),
            fixed(6, 12, "Dia dos Namorados", false),
            Day(easter.plusDays(60), "Corpus Christi (ponto facultativo)", false),
            Day(nthSunday(8, 2), "Dia dos Pais", false),
            fixed(9, 7, "Independência do Brasil"),
            fixed(10, 12, "Nossa Senhora Aparecida · Dia das Crianças"),
            fixed(11, 2, "Finados"),
            fixed(11, 15, "Proclamação da República"),
            fixed(11, 20, "Dia da Consciência Negra"),
            fixed(12, 24, "Véspera de Natal", false),
            fixed(12, 25, "Natal"),
            fixed(12, 31, "Véspera de Ano-Novo", false),
        ).sortedBy { it.date }
    }

    fun on(date: LocalDate): List<Day> = of(date.year).filter { it.date == date }

    fun inMonth(year: Int, month: Int): List<Day> = of(year).filter { it.date.monthValue == month }

    /** Próximo feriado (de folga) a partir de hoje, inclusive. */
    fun next(from: LocalDate): Day? =
        (of(from.year) + of(from.year + 1)).firstOrNull { it.holiday && !it.date.isBefore(from) }

    /** Domingo de Páscoa (algoritmo de Meeus/Jones/Butcher). */
    private fun easter(y: Int): LocalDate {
        val a = y % 19
        val b = y / 100
        val c = y % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31
        val day = (h + l - 7 * m + 114) % 31 + 1
        return LocalDate.of(y, month, day)
    }
}
