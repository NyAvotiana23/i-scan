package com.iscan.feature.settings

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldRepository
import com.iscan.core.model.FieldType
import com.iscan.core.model.StorageError
import com.iscan.core.model.errorOrNull
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val TYPE = "type"
internal const val FIELD_ID = "fieldId"

internal data class CategorySwitch(
    val categoryId: Long,
    val name: String,
    val isEnabled: Boolean,
)

/** Categories that use a field, built-in or personal. Each change is saved at once. */
@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
internal class FieldCategoriesViewModel
    @Inject
    constructor(
        savedState: SavedStateHandle,
        categories: CategoryRepository,
        private val fields: FieldRepository,
    ) : ViewModel() {
        val type: FieldType? = savedState.get<String>(TYPE)?.let(FieldType::valueOf)
        private val field: FieldRef? =
            type?.let(FieldRef::BuiltIn) ?: savedState.get<Long>(FIELD_ID)?.let(FieldRef::Custom)

        private val mutableFailure = MutableStateFlow<StorageError?>(null)

        /** The last change could not be saved. Nothing has changed. */
        val failure: StateFlow<StorageError?> = mutableFailure.asStateFlow()

        val switches: StateFlow<List<CategorySwitch>> =
            categories
                .observeAll()
                .flatMapLatest { all ->
                    combine(all.map { fields.observeDisabledFields(it.id) }) { disabled ->
                        all.mapIndexed { index, category ->
                            CategorySwitch(category.id, category.settings.name, field !in disabled[index])
                        }
                    }
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), emptyList())

        fun dismissFailure() {
            mutableFailure.value = null
        }

        fun setEnabled(
            categoryId: Long,
            isEnabled: Boolean,
        ) {
            val changed = field ?: return
            viewModelScope.launch {
                fields.setEnabled(categoryId, changed, isEnabled).errorOrNull()?.let { mutableFailure.value = it }
            }
        }

        /** Every field is on in every category by default. */
        fun restore() = switches.value.filterNot { it.isEnabled }.forEach { setEnabled(it.categoryId, true) }
    }
