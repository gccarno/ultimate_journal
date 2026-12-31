package com.ultimatejournal.app.ui.quotes

/** Pure helpers for the Quotes screen; the wording matches the web's. */
object QuoteLogic {
    val SLOTS = listOf("both", "morning", "evening")

    fun whenLabel(slot: String): String = when (slot) {
        "morning" -> "Morning"
        "evening" -> "Evening"
        else -> "Morning and evening"
    }

    /** The line under one of your quotes: "Seneca. Evening. Paused". */
    fun detail(author: String, slot: String, active: Boolean): String =
        listOfNotNull(author.ifEmpty { null }, whenLabel(slot), if (active) null else "Paused").joinToString(". ")
}
