package com.iscan.feature.scan

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.Document
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.DocumentSource
import com.iscan.core.model.ImageUri
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.LoadingState
import com.iscan.core.ui.documentLabel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val STOP_DELAY_MS = 5_000L

/** What a document opened from the library leads to. */
class OverviewLinks(
    val onBack: () -> Unit,
    /** Scans the next document of [categoryId]. */
    val onNext: (categoryId: Long) -> Unit,
    val onScanFaces: (documentId: Long) -> Unit,
    val onView: (documentId: Long) -> Unit,
    val onCorrect: (documentId: Long, partId: Long?) -> Unit,
    val onPart: (documentId: Long, partId: Long) -> Unit,
)

/** The screen shown after a scan, for a document opened from the library. */
@Composable
internal fun OverviewScreen(
    links: OverviewLinks,
    viewModel: OverviewViewModel = hiltViewModel(),
) {
    val loaded by viewModel.document.collectAsStateWithLifecycle()
    val back by rememberUpdatedState(links.onBack)
    val current = loaded?.document
    when {
        loaded == null -> {
            Scaffold(topBar = { BackTopBar("", links.onBack) }) { LoadingState(Modifier.padding(it)) }
        }

        // Deleted from the detail.
        current == null -> {
            LaunchedEffect(Unit) { back() }
        }

        else -> {
            ConfirmationScreen(
                document = current,
                missingImages = emptyList(),
                actions =
                    ConfirmationActions(
                        onNext = { links.onNext(current.category.id) },
                        onOpen = { part ->
                            if (part ==
                                null
                            ) {
                                links.onView(current.id)
                            } else {
                                links.onPart(current.id, part)
                            }
                        },
                        onCorrect = { links.onCorrect(current.id, current.parts.firstOrNull()?.id) },
                        onFinish = links.onBack,
                        onScanFaces = { links.onScanFaces(current.id) },
                        onImportFaces = viewModel::addFaces,
                    ),
                title = documentLabel(current.label, current.ocrStatus),
            )
        }
    }
}

@HiltViewModel
internal class OverviewViewModel
    @Inject
    constructor(
        savedState: SavedStateHandle,
        private val documents: DocumentRepository,
    ) : ViewModel() {
        private val documentId: Long = checkNotNull(savedState["documentId"])

        /** Null while loading. */
        val document: StateFlow<Loaded?> =
            documents
                .observe(documentId)
                .map(::Loaded)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), null)

        // ponytail: a failure to copy the images is silent here; the detail screen reports it.
        fun addFaces(images: List<ImageUri>) {
            viewModelScope.launch { documents.addParts(documentId, images, DocumentSource.IMPORT) }
        }

        /** [document] is null once it no longer exists. */
        class Loaded(
            val document: Document?,
        )
    }
