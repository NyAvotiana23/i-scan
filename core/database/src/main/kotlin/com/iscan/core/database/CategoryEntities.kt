package com.iscan.core.database

import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import com.iscan.core.model.Category
import com.iscan.core.model.CategoryIcon
import com.iscan.core.model.CategoryRules
import com.iscan.core.model.CategorySettings
import com.iscan.core.model.ImageQuality
import com.iscan.core.model.Organization

private const val FACE_NAME_SEPARATOR = "\n"
private val LINE_BREAKS = Regex("\\R+")

@Entity(tableName = "Category", indices = [Index("comparableName", unique = true)])
internal data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** The name without case or accents, which must be unique. */
    val comparableName: String,
    val icon: CategoryIcon,
    val organization: Organization,
    val maxFaces: Int,
    /** One name per line. */
    val faceNames: String,
    val pagesPerSession: Int,
    val quality: ImageQuality,
    val isBuiltIn: Boolean,
    val isHidden: Boolean,
    val position: Int,
)

/**
 * Numbering and identifiers of a category.
 *
 * This row outlives its category on purpose, hence no foreign key: a prefix and a folder stay reserved
 * for life, and a number is never given twice.
 */
@Entity(
    tableName = "Counter",
    indices = [Index("prefix", unique = true), Index("folder", unique = true)],
)
internal data class CounterEntity(
    @PrimaryKey val categoryId: Long,
    val prefix: String,
    val folder: String,
    val lastNumber: Int = 0,
)

internal data class CategoryRow(
    @Embedded val category: CategoryEntity,
    val prefix: String,
    val folder: String,
    val lastNumber: Int,
    val documentCount: Int,
)

internal fun CategoryRow.toModel(): Category =
    Category(
        id = category.id,
        settings =
            CategorySettings(
                name = category.name,
                organization = category.organization,
                prefix = prefix,
                folder = folder,
                icon = category.icon,
                maxFaces = category.maxFaces,
                faceNames = category.faceNames.split(FACE_NAME_SEPARATOR).filterNot { category.faceNames.isEmpty() },
                pagesPerSession = category.pagesPerSession,
                quality = category.quality,
            ),
        isBuiltIn = category.isBuiltIn,
        isHidden = category.isHidden,
        documentCount = documentCount,
        usageCount = lastNumber,
    )

/** A category that is not saved yet. Every category goes through here, provided ones included. */
internal fun CategorySettings.toEntity(
    position: Int,
    isBuiltIn: Boolean = false,
): CategoryEntity =
    CategoryEntity(
        name = name.trim(),
        comparableName = CategoryRules.comparableName(name),
        icon = icon,
        organization = organization,
        maxFaces = maxFaces,
        faceNames = faceNames.joinToString(FACE_NAME_SEPARATOR) { it.replace(LINE_BREAKS, " ").trim() }.trimEnd(),
        pagesPerSession = pagesPerSession,
        quality = quality,
        isBuiltIn = isBuiltIn,
        isHidden = false,
        position = position,
    )
