package com.iscan.feature.category

import com.iscan.core.model.Category
import com.iscan.core.model.CategoryIcon
import com.iscan.core.model.CategoryIdentifiers
import com.iscan.core.model.CategoryRules
import com.iscan.core.model.CategorySettings
import com.iscan.core.model.ImageQuality
import com.iscan.core.model.Organization
import java.io.Serializable

/** Values being typed. Serializable, so that they survive if Android kills the application. */
internal data class CategoryForm(
    val name: String = "",
    val organization: Organization = Organization.FACES,
    val maxFaces: Int = CategoryRules.DEFAULT_MAX_FACES,
    val icon: CategoryIcon = CategoryIcon.DOCUMENT,
    /** Always one entry per possible face, so that lowering the limit and raising it back loses nothing. */
    val faceNames: List<String> = List(CategoryRules.MAX_FACES_RANGE.last) { "" },
    val pagesPerSession: Int = CategoryRules.DEFAULT_PAGES_PER_SESSION,
    val quality: ImageQuality = ImageQuality.STANDARD,
    val prefix: String = "",
    val folder: String = "",
    val isVisible: Boolean = true,
    /** Until the user types their own prefix or folder, both follow the name. */
    val hasOwnIdentifiers: Boolean = false,
) : Serializable {
    fun toSettings(): CategorySettings =
        CategorySettings(
            name = name.trim(),
            organization = organization,
            prefix = prefix.trim(),
            folder = folder.trim(),
            icon = icon,
            maxFaces = maxFaces,
            faceNames = faceNames.take(maxFaces).map { it.trim() }.dropLastWhile { it.isEmpty() },
            pagesPerSession = pagesPerSession,
            quality = quality,
        )

    fun withIdentifiers(identifiers: CategoryIdentifiers): CategoryForm =
        copy(prefix = identifiers.prefix, folder = identifiers.folder)

    fun withFaceName(
        index: Int,
        name: String,
    ): CategoryForm = copy(faceNames = faceNames.mapIndexed { i, current -> if (i == index) name else current })

    /** Resets the advanced options that exports do not depend on. */
    fun withDefaultOptions(): CategoryForm {
        val defaults = CategoryForm()
        return copy(
            icon = defaults.icon,
            faceNames = defaults.faceNames,
            pagesPerSession = defaults.pagesPerSession,
            quality = defaults.quality,
        )
    }

    companion object {
        private const val serialVersionUID = 1L

        fun of(category: Category): CategoryForm =
            with(category.settings) {
                CategoryForm(
                    name = name,
                    organization = organization,
                    maxFaces = maxFaces,
                    icon = icon,
                    faceNames = List(CategoryRules.MAX_FACES_RANGE.last) { faceNames.getOrElse(it) { "" } },
                    pagesPerSession = pagesPerSession,
                    quality = quality,
                    prefix = prefix,
                    folder = folder,
                    isVisible = !category.isHidden,
                    hasOwnIdentifiers = true,
                )
            }
    }
}
