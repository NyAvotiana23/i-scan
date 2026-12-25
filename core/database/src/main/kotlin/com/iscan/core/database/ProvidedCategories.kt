package com.iscan.core.database

import android.content.Context
import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteConnection
import com.iscan.core.model.CategoryIcon
import com.iscan.core.model.CategorySettings
import com.iscan.core.model.Organization

/** Adds the provided categories to a new database, in the transaction that creates its tables. */
internal class ProvidedCategories(
    private val context: Context,
) : RoomDatabase.Callback() {
    override suspend fun onCreate(connection: SQLiteConnection) {
        settings().forEachIndexed { index, settings ->
            val id = index + 1L
            connection.insertCategory(settings.toEntity(position = index + 1, isBuiltIn = true).copy(id = id))
            connection.insertCounter(CounterEntity(id, settings.prefix, settings.folder))
        }
    }

    private fun settings() =
        listOf(
            CategorySettings(
                name = context.getString(R.string.category_seed_card),
                organization = Organization.FACES,
                prefix = "carte",
                folder = "cartes-de-visite",
                icon = CategoryIcon.CARD,
            ),
            CategorySettings(
                name = context.getString(R.string.category_seed_flyer),
                organization = Organization.FACES,
                prefix = "flyer",
                folder = "flyers",
                icon = CategoryIcon.FLYER,
            ),
            CategorySettings(
                name = context.getString(R.string.category_seed_book),
                organization = Organization.PAGES,
                prefix = "livre",
                folder = "livres",
                icon = CategoryIcon.BOOK,
            ),
        )
}

// The DAOs cannot be used here: they would wait for the end of this very creation.
private suspend fun SQLiteConnection.insertCategory(category: CategoryEntity) =
    insert(
        "INSERT INTO Category (id, name, comparableName, icon, organization, maxFaces, faceNames, " +
            "pagesPerSession, quality, isBuiltIn, isHidden, position) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
        category.id,
        category.name,
        category.comparableName,
        category.icon.name,
        category.organization.name,
        category.maxFaces.toLong(),
        category.faceNames,
        category.pagesPerSession.toLong(),
        category.quality.name,
        if (category.isBuiltIn) 1L else 0L,
        if (category.isHidden) 1L else 0L,
        category.position.toLong(),
    )

private suspend fun SQLiteConnection.insertCounter(counter: CounterEntity) =
    insert(
        "INSERT INTO Counter (categoryId, prefix, folder, lastNumber) VALUES (?, ?, ?, ?)",
        counter.categoryId,
        counter.prefix,
        counter.folder,
        counter.lastNumber.toLong(),
    )

internal suspend fun SQLiteConnection.insert(
    sql: String,
    vararg values: Any,
) {
    prepare(sql).use { statement ->
        values.forEachIndexed { index, value ->
            if (value is Long) statement.bindLong(index + 1, value) else statement.bindText(index + 1, value.toString())
        }
        statement.step()
    }
}
