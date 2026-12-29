package com.iscan.feature.document

/** What is chosen in the menu of the detail. */
internal sealed interface MenuAction {
    class Scan(
        val start: (DocumentScans) -> Unit,
    ) : MenuAction

    class Ask(
        val dialog: DocumentDialog,
    ) : MenuAction

    data object Reorder : MenuAction

    class Crop(
        val partId: Long,
    ) : MenuAction

    data object ChangeLabel : MenuAction
}
