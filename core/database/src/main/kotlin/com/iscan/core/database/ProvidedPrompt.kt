package com.iscan.core.database

import android.content.Context
import android.content.res.Resources
import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteConnection
import com.iscan.core.model.CategoryRules

/**
 * Adds the prompt shipped with the application, in a new database as in one of an earlier version.
 *
 * It runs each time the database is opened, and does nothing once the prompt is there: it cannot be deleted.
 */
internal class ProvidedPrompt(
    private val context: Context,
) : RoomDatabase.Callback() {
    override suspend fun onOpen(connection: SQLiteConnection) {
        val name = context.getString(R.string.prompt_seed_name)
        connection.insert(
            "INSERT OR IGNORE INTO Prompt (id, name, comparableName) VALUES (?, ?, ?)",
            PROVIDED_PROMPT_ID,
            name,
            CategoryRules.comparableName(name),
        )
    }
}

/** The research prompt shipped with the application, which « Rétablir l'original » brings back. */
internal fun Resources.defaultResearchPrompt(): String =
    openRawResource(R.raw.research_prompt).bufferedReader().use { it.readText() }.trimEnd()
