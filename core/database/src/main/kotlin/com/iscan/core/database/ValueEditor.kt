package com.iscan.core.database

import com.iscan.core.model.CorrectionError
import com.iscan.core.model.FieldRef
import com.iscan.core.model.Organization
import com.iscan.core.model.Outcome
import com.iscan.core.model.ValueId

private val SAVED = Outcome.Success(Unit)
private val NOT_FOUND = Outcome.Failure(CorrectionError.NotFound)

/**
 * Changes to the values of one document, loaded in [content]. Use it once, inside a transaction.
 *
 * Every change is a new state of one correction: it can be cancelled on its own.
 */
internal class ValueEditor(
    private val content: ContentSnapshot,
    private val rules: ReadingRules,
    private val log: CorrectionLog,
    private val now: Long = System.currentTimeMillis(),
) {
    /** Page whose values changed; null in faces. */
    var changedPart: Long? = null
        private set

    private val isInFaces = content.organization == Organization.FACES

    /** @param partId face or page the value comes from. */
    suspend fun add(
        partId: Long?,
        field: FieldRef,
        text: String,
    ): Outcome<Unit, CorrectionError> {
        val value = text.trim()
        val source = content.parts.firstOrNull { it.part.id == partId }
        if (partId != null && source == null) return NOT_FOUND
        val scope = if (isInFaces) null else (source ?: content.parts.first()).part.id
        changedPart = scope
        val key = rules.keyOf(field, value)
        val existing = content.correctionsOf(scope, field.storageKey())
        val single = existing.firstOrNull().takeIf { isInFaces && field == FieldRef.Company }
        val same = single ?: existing.firstOrNull { it.state.currentKey == key }
        val automatic = content.replaceable(scope, field).firstOrNull { it.key == key || field.isProposed(scope) }
        when {
            same != null -> replace(same, value, key)
            else -> log.insert(newState(scope, field, automatic, source?.part?.id).with(value, key, now))
        }
        return SAVED
    }

    suspend fun change(
        id: ValueId,
        text: String,
    ): Outcome<Unit, CorrectionError> {
        val value = text.trim()
        return edit(
            id,
            onAutomatic = { automatic, state ->
                val key = rules.keyOf(fieldRefOf(state.field), value)
                val isSame = automatic.raw == value && state.field != FieldRef.Company.storageKey()
                when {
                    isSame -> Unit
                    content.alreadyShows(state, key) -> log.insert(state.copy(isRemoved = true))
                    else -> log.insert(state.with(value, key, now))
                }
            },
            onCorrected = {
                val key = rules.keyOf(fieldRefOf(it.state.field), value)
                if (content.alreadyShows(it.state, key, except = it.id)) hide(it) else replace(it, value, key)
            },
        )
    }

    suspend fun remove(id: ValueId): Outcome<Unit, CorrectionError> =
        edit(
            id,
            onAutomatic = { _, state -> log.insert(state.copy(isRemoved = true)) },
            onCorrected = ::hide,
        )

    private suspend fun hide(correction: CorrectionEntity) =
        log.update(correction, correction.state.copy(isRemoved = true, needsReview = false, modifiedAt = now))

    suspend fun confirm(id: ValueId): Outcome<Unit, CorrectionError> =
        edit(
            id,
            onAutomatic = { automatic, state -> log.insert(state.with(automatic.raw, automatic.key, now)) },
            onCorrected = { log.update(it, it.state.copy(needsReview = false, modifiedAt = now)) },
        )

    suspend fun restore(id: ValueId.Corrected): Outcome<Unit, CorrectionError> =
        edit(id, onAutomatic = { _, _ -> }) { correction ->
            val state = correction.state
            val original = state.originalRaw
            val field = fieldRefOf(state.field)
            val isStillFound = content.replaceable(state.partId, field).any(state::covers)
            when {
                state.isRemoved && state.value != null -> {
                    log.update(correction, state.copy(isRemoved = false, modifiedAt = now))
                }

                isStillFound || field.isProposed(state.partId) -> {
                    log.delete(correction)
                }

                // A later reading no longer finds the original value: showing nothing would lose it.
                original != null -> {
                    log.update(correction, state.with(original, state.originalKey.orEmpty(), now))
                }
            }
        }

    /** Every value of the free field on the same page follows. The one of [id] becomes [text]. */
    suspend fun rename(
        id: ValueId.Corrected,
        name: String,
        text: String,
    ): Outcome<Unit, CorrectionError> {
        val correction = content.findCorrected(id)?.takeIf { fieldRefOf(it.state.field) is FieldRef.Free }
        if (correction == null) return NOT_FOUND
        changedPart = correction.state.partId
        val field = FieldRef.Free(name.trim())
        val value = text.trim()
        content.correctionsOf(correction.state.partId, correction.state.field).forEach {
            val renamed = it.state.copy(field = field.storageKey(), modifiedAt = now)
            // A value left as it was keeps its « à vérifier » mark.
            val isNewValue = it.id == correction.id && value != it.state.value
            val key = rules.keyOf(field, value)
            val state =
                when {
                    !isNewValue -> renamed
                    content.alreadyShows(it.state, key, except = it.id) -> renamed.copy(isRemoved = true)
                    else -> renamed.with(value, key, now)
                }
            log.update(it, state)
        }
        return SAVED
    }

    private suspend fun edit(
        id: ValueId,
        onAutomatic: suspend (AutomaticValue, CorrectionState) -> Unit,
        onCorrected: suspend (CorrectionEntity) -> Unit,
    ): Outcome<Unit, CorrectionError> {
        val corrected = content.findCorrection(id)
        when {
            corrected != null -> {
                changedPart = corrected.state.partId
                onCorrected(corrected)
            }

            id is ValueId.Automatic && id.partId in content.scopes() -> {
                changedPart = id.partId
                // The text may have been read again since the screen was shown: the decision still counts.
                val automatic = content.findShown(id) ?: AutomaticValue(id.value, id.key, partId = null)
                onAutomatic(automatic, newState(id.partId, id.field, automatic, automatic.partId))
            }

            else -> {
                return NOT_FOUND
            }
        }
        return SAVED
    }

    private suspend fun replace(
        current: CorrectionEntity,
        value: String,
        key: String,
    ) = log.update(current, current.state.with(value, key, now))

    private fun newState(
        scope: Long?,
        field: FieldRef,
        automatic: AutomaticValue?,
        sourcePartId: Long?,
    ) = CorrectionState(
        documentId = content.document.id,
        partId = scope,
        sourcePartId = sourcePartId ?: automatic?.partId,
        field = field.storageKey(),
        originalRaw = automatic?.raw,
        originalKey = automatic?.key,
        modifiedAt = now,
    )
}

/** Key of the value shown to the user, or shown before its removal. */
private val CorrectionState.currentKey: String?
    get() = if (value == null) originalKey else valueKey

private fun CorrectionState.with(
    value: String,
    key: String,
    now: Long,
) = copy(value = value, valueKey = key, isRemoved = false, needsReview = false, modifiedAt = now)

/** The company of a document in faces is proposed, whatever its text. */
private fun FieldRef.isProposed(scope: Long?) = this == FieldRef.Company && scope == null

/** Another correction already shows the value of this [key]: a second one would repeat it. */
private fun ContentSnapshot.alreadyShows(
    state: CorrectionState,
    key: String,
    except: Long? = null,
): Boolean =
    correctionsOf(state.partId, state.field).any {
        it.id != except && !it.state.isRemoved && it.state.valueKey == key
    }

/** The correction named by [id], or the one that already stands for this automatic value. */
private fun ContentSnapshot.findCorrection(id: ValueId): CorrectionEntity? =
    when (id) {
        is ValueId.Corrected -> {
            findCorrected(id)
        }

        is ValueId.Automatic -> {
            val shown = AutomaticValue(id.value, id.key, partId = null)
            correctionsOf(id.partId, id.field.storageKey()).firstOrNull {
                id.field.isProposed(id.partId) || it.state.covers(shown)
            }
        }
    }

private fun ContentSnapshot.findShown(id: ValueId.Automatic): AutomaticValue? {
    val shown =
        when {
            id.partId !in scopes() -> emptyList()
            id.field == FieldRef.Company -> companies(id.partId)
            else -> merged(id.partId, id.field.storageKey())
        }
    return shown.firstOrNull { it.correction == null && it.automatic?.key == id.key }?.automatic
}

/** Finds a corrected value, which is neither a text nor a label. */
private fun ContentSnapshot.findCorrected(id: ValueId.Corrected): CorrectionEntity? =
    corrections.firstOrNull {
        it.id == id.correctionId && it.state.field != TEXT_FIELD && it.state.field != LABEL_FIELD
    }

/** What a correction of [field] can replace. */
private fun ContentSnapshot.replaceable(
    scope: Long?,
    field: FieldRef,
): List<AutomaticValue> =
    if (field.isProposed(scope)) {
        listOfNotNull(proposedCompany())
    } else {
        automaticValues(scope, field.storageKey())
    }
