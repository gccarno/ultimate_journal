package com.ultimatejournal.app.data

import android.content.Context
import com.ultimatejournal.app.core.ContentParser
import com.ultimatejournal.app.core.Distortion
import com.ultimatejournal.app.core.Prompt
import com.ultimatejournal.app.core.Quote
import com.ultimatejournal.app.core.WorksheetTemplate
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Built-in CBT prompts, thinking traps, worksheets and quotes, loaded once from assets. */
@Singleton
class ContentRepository @Inject constructor(@ApplicationContext private val context: Context) {
    val prompts: List<Prompt> by lazy { ContentParser.prompts(read("prompts.json")) }
    val distortions: List<Distortion> by lazy { ContentParser.distortions(read("distortions.json")) }
    val worksheets: List<WorksheetTemplate> by lazy { ContentParser.worksheets(read("worksheets.json")) }
    val quotes: List<Quote> by lazy { ContentParser.quotes(read("quotes.json")) }

    private fun read(name: String): String = context.assets.open(name).bufferedReader().use { it.readText() }
}
