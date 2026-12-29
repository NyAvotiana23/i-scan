package com.iscan.feature.document

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/** What the detail shows. A book starts with its list of pages, the others with their first face. */
internal enum class DocumentView { PAGES, IMAGES, REORDER }

/** Where the user is inside the detail. */
internal class DocumentViewState(
    private val isBook: Boolean,
    /** Opened on one face or page: the list of pages is not where it started. */
    private val startsOnPart: Boolean,
    private val startsCorrecting: Boolean,
    private val onLeave: () -> Unit,
    states: SavedStates,
) {
    class SavedStates(
        val view: MutableState<DocumentView?>,
        val openedPage: MutableState<Long?>,
        val isCorrecting: MutableState<Boolean>,
        val dialog: MutableState<DocumentDialog?>,
    )

    private var chosenView by states.view
    var isCorrecting by states.isCorrecting
        private set
    var dialog by states.dialog
    var openedPage by states.openedPage
        private set

    private val firstView = if (isBook && !startsOnPart) DocumentView.PAGES else DocumentView.IMAGES

    var view: DocumentView
        // The category can change while the screen is open: only a book has a list of pages.
        get() = chosenView?.takeIf { isBook || it != DocumentView.PAGES } ?: firstView
        set(value) {
            chosenView = value
        }

    /** Whether « back » stays in the detail. */
    val canGoBack: Boolean
        get() = !startsCorrecting && (isCorrecting || view != firstView)

    fun openPage(partId: Long) {
        openedPage = partId
        view = DocumentView.IMAGES
    }

    fun correct() {
        isCorrecting = true
    }

    fun back() {
        when {
            !canGoBack -> onLeave()
            isCorrecting && view == DocumentView.IMAGES -> isCorrecting = false
            else -> view = firstView
        }
    }
}

@Composable
internal fun rememberDocumentNavigation(
    isBook: Boolean,
    correction: CorrectionRoute?,
    onLeave: () -> Unit,
    startPart: Long? = null,
): DocumentViewState {
    val startsCorrecting = correction != null
    val states =
        DocumentViewState.SavedStates(
            view = rememberSaveable { mutableStateOf(DocumentView.IMAGES.takeIf { startsCorrecting }) },
            openedPage = rememberSaveable { mutableStateOf(correction?.partId ?: startPart) },
            isCorrecting = rememberSaveable { mutableStateOf(startsCorrecting) },
            dialog = rememberSaveable { mutableStateOf(null) },
        )
    return DocumentViewState(isBook, startPart != null, startsCorrecting, onLeave, states)
}
