package com.iscan.core.model

/** How the images of a document are divided. */
enum class Organization {
    /** A limited number of faces. */
    FACES,

    /** Unlimited pages, scanned in sessions. */
    PAGES,
}

/** How much an image is reduced once its text has been read. */
enum class ImageQuality { LIGHT, STANDARD, MAXIMUM }

/** Icons offered for a category. The stored value is the constant name: never rename one. */
enum class CategoryIcon {
    CARD,
    FLYER,
    BOOK,
    DOCUMENT,
    BROCHURE,
    RECEIPT,
    LETTER,
    PHOTO,
    PLACE,
    LABEL,
}

/** Everything the user can choose about a category. [CategoryRules] checks it. */
data class CategorySettings(
    val name: String,
    val organization: Organization,
    val prefix: String,
    /** Folder of this category in the exports. */
    val folder: String,
    val icon: CategoryIcon = CategoryIcon.DOCUMENT,
    /** Only used with [Organization.FACES]. */
    val maxFaces: Int = CategoryRules.DEFAULT_MAX_FACES,
    /** Optional names, in face order. A missing or blank entry means that the face has no name. */
    val faceNames: List<String> = emptyList(),
    /** Only used with [Organization.PAGES]. */
    val pagesPerSession: Int = CategoryRules.DEFAULT_PAGES_PER_SESSION,
    val quality: ImageQuality = ImageQuality.STANDARD,
) {
    /** Page limit to give to the scanner for a new document. */
    val scanLimit: Int
        get() =
            when (organization) {
                Organization.FACES -> maxFaces
                Organization.PAGES -> pagesPerSession
            }
}

data class Category(
    val id: Long,
    val settings: CategorySettings,
    /** Provided categories follow the same rules, but cannot be deleted. */
    val isBuiltIn: Boolean,
    /** Hidden from the scan panel only. */
    val isHidden: Boolean,
    /** Documents present now. The category can only be deleted when this is zero. */
    val documentCount: Int,
    /** Numbers given since the category exists, deleted documents included. */
    val usageCount: Int,
) {
    /** Organization, prefix and folder can no longer change, so that exports stay consistent. */
    val isIdentityFrozen: Boolean
        get() = usageCount > 0
}

/** Prefix and folder proposed for a new category. */
data class CategoryIdentifiers(
    val prefix: String,
    val folder: String,
)

/** Why a change to a category was refused. */
sealed interface CategoryError {
    data object NotFound : CategoryError

    data object NameBlank : CategoryError

    /** Names are compared without case or accents. */
    data object NameTaken : CategoryError

    /** Only `a-z`, `0-9` and `-` are allowed, with a letter or a digit at both ends,
     * at most [CategoryRules.MAX_IDENTIFIER_LENGTH] characters, and no name reserved by Windows. */
    data object PrefixInvalid : CategoryError

    /** Also returned for the prefix of a deleted category, which stays reserved. */
    data object PrefixTaken : CategoryError

    data object FolderInvalid : CategoryError

    data object FolderTaken : CategoryError

    data class MaxFacesOutOfRange(
        val allowed: IntRange,
    ) : CategoryError

    data class PagesPerSessionOutOfRange(
        val allowed: IntRange,
    ) : CategoryError

    /** Organization, prefix or folder changed after the first document. */
    data object IdentityFrozen : CategoryError

    /** The new face limit is lower than what these documents contain. */
    data class FaceLimitExceeded(
        val limit: Int,
        val documents: List<DocumentReference>,
    ) : CategoryError

    data class NotEmpty(
        val documentCount: Int,
    ) : CategoryError

    data object BuiltIn : CategoryError

    /** Scans of [ScanRecovery.pending] must first be saved in this category, or given up. */
    data object PendingScans : CategoryError

    /** The phone could not save the change. */
    data class Storage(
        val cause: StorageError,
    ) : CategoryError
}
