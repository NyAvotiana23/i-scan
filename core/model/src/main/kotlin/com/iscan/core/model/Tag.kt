package com.iscan.core.model

/**
 * « Libellé » chosen by the user to sort documents, whatever their category. A document can have several.
 *
 * Not to be confused with [Document.label], which is the name of one document.
 */
data class Tag(
    val id: Long,
    /** Unique, without case or accents: a tag is recognized by its name alone. */
    val name: String,
    /** The tag that holds this one, or null at the top. */
    val parentId: Long?,
)

/** A tag with its depth, from 0, in the order of a tree. */
data class TagNode(
    val tag: Tag,
    val depth: Int,
)

/** Every tag, each followed by its children, by name. */
fun List<Tag>.tree(): List<TagNode> {
    val children = sortedBy { CategoryRules.comparableName(it.name) }.groupBy { it.parentId }

    fun below(
        parentId: Long?,
        depth: Int,
    ): List<TagNode> =
        children[parentId].orEmpty().flatMap { tag -> listOf(TagNode(tag, depth)) + below(tag.id, depth + 1) }
    return below(parentId = null, depth = 0)
}

/** [id] and everything under it: a document sorted in a child is also found from its parent. */
fun List<Tag>.withDescendants(id: Long): Set<Long> {
    val children = groupBy { it.parentId }

    fun below(parent: Long): List<Long> = listOf(parent) + children[parent].orEmpty().flatMap { below(it.id) }
    return below(id).toSet()
}

/** Name of [tag] after those of its parents. */
fun List<Tag>.pathOf(tag: Tag): String {
    val byId = associateBy { it.id }
    return generateSequence(tag) { byId[it.parentId] }
        .map { it.name }
        .toList()
        .reversed()
        .joinToString(" › ")
}

/** Why a change to a tag was refused. */
sealed interface TagError {
    data object NotFound : TagError

    data object NameBlank : TagError

    data object NameTaken : TagError

    /** The parent chosen is the tag itself, or under it. */
    data object ParentInvalid : TagError

    /** The phone could not save the change. */
    data class Storage(
        val cause: StorageError,
    ) : TagError
}
