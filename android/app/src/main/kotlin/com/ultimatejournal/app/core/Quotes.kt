package com.ultimatejournal.app.core

import java.time.LocalDate

/** Port of backend/app/core/quotes.py: which quote a check-in shows. Checked against fixtures/quotes.json. */
object Quotes {
    /** One the user added. It counts from [startDate], so adding one never changes an earlier day. */
    data class Own(val id: String, val startDate: String, val createdAt: String)

    /** The id of the quote for [date]: one added that day, else the next in turn. */
    fun pick(builtin: List<String>, own: List<Own>, date: String): String? {
        val mine = own.filter { it.startDate <= date }.sortedWith(compareBy({ it.startDate }, { it.createdAt }, { it.id }))
        mine.lastOrNull()?.takeIf { it.startDate == date }?.let { return it.id }
        val pool = builtin + mine.map { it.id }
        if (pool.isEmpty()) return null
        return pool[Math.floorMod(LocalDate.parse(date).toEpochDay(), pool.size.toLong()).toInt()]
    }
}
