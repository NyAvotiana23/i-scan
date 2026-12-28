package com.iscan.core.database

import com.iscan.core.model.DetectedCode
import com.iscan.core.model.Document
import com.iscan.core.model.DocumentContent
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldType
import com.iscan.core.model.OcrQueue
import com.iscan.core.model.OcrTask
import com.iscan.core.model.ReadingSettings
import com.iscan.core.model.RecognizedText
import com.iscan.core.model.RelativeBox
import com.iscan.core.model.SearchScope
import com.iscan.core.model.SettingsRepository
import com.iscan.core.model.TextLine
import com.iscan.core.model.ValueId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update

internal val PHONE = FieldRef.BuiltIn(FieldType.PHONE)

internal class CountingQueue : OcrQueue {
    var starts = 0

    override fun start() {
        starts++
    }
}

internal class FakeSettings : SettingsRepository {
    private val saved = MutableStateFlow(ReadingSettings())

    /** Runs each time the settings are read. */
    var onRead: suspend () -> Unit = {}

    override val reading = saved.onStart { onRead() }

    override suspend fun setPhoneRegion(region: String) = saved.update { it.copy(phoneRegion = region) }

    override suspend fun setLabelLength(length: Int) = saved.update { it.copy(labelLength = length) }
}

/** Repositories of the content, and what the engine would have read. */
internal class ReadingFixture(
    database: IScanDatabase,
    rules: RulesProvider,
    queue: OcrQueue,
    documents: RoomDocumentRepository,
) {
    val contents = RoomContentRepository(database, rules, queue)
    val values = RoomValueRepository(database, rules)
    val fields = RoomFieldRepository(database, rules, queue)
    val search = RoomSearchRepository(database, documents)
    val drafts = RoomDraftRepository(database)
    val tasks = RoomOcrTaskStore(database, rules)

    /** Saves one text per part, on its first image. */
    suspend fun read(
        document: Document,
        vararg texts: String,
    ) = document.parts.zip(texts.toList()).forEach { (part, text) -> read(part.images.first().id, text) }

    suspend fun read(
        imageId: Long,
        text: String,
        vararg codes: String,
    ) = tasks.saveReading(imageId, recognized(text), codes.map { DetectedCode("QR_CODE", it) })

    /** Applies the waiting rules, as the queue would. */
    suspend fun extractAll() {
        while (true) {
            when (val task = tasks.next() ?: break) {
                is OcrTask.Extract -> tasks.extract(task.imageId)
                is OcrTask.Reduce -> tasks.saveReduction(task.imageId, image = null)
                is OcrTask.Read -> error("Nothing to read is expected here")
            }
        }
    }

    suspend fun content(id: Long): DocumentContent = checkNotNull(contents.observe(id).first())

    suspend fun shown(
        id: Long,
        field: FieldRef,
        sheet: Int = 0,
    ): List<String> = valuesOf(id, field, sheet).map { it.value }

    suspend fun firstId(
        id: Long,
        field: FieldRef,
        sheet: Int = 0,
    ): ValueId = valuesOf(id, field, sheet).first().id

    suspend fun find(
        query: String,
        scope: SearchScope = SearchScope.EVERYTHING,
    ): List<String> = search.search(query, scope = scope).first().map { it.code }

    private suspend fun valuesOf(
        id: Long,
        field: FieldRef,
        sheet: Int,
    ) = content(id).sheets[sheet].let { found ->
        if (field == FieldRef.Company) {
            found.companies
        } else {
            (found.fields + found.freeFields).filter { it.field == field }.flatMap { it.values }
        }
    }
}

/** One block per text, one line per line. */
internal fun recognized(text: String): RecognizedText {
    val lines = text.lines().filter(String::isNotEmpty)
    return RecognizedText(
        lines.mapIndexed { index, line -> TextLine(0, index, line, null, RelativeBox(0f, index / 100f, 1f, 0.01f)) },
        engine = "test",
    )
}
