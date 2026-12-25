package com.iscan.core.backup

import android.content.Context
import com.iscan.core.storage.createFolder
import com.iscan.core.storage.deleteOrLog
import com.iscan.core.storage.moveTo
import com.iscan.core.storage.sync
import com.iscan.core.storage.writeAtomically
import java.io.File

/** Where DataStore keeps its file, from the folder of the application as in a prepared library. */
internal const val SETTINGS_FILE = "datastore/$SETTINGS_ENTRY"

/**
 * Replaces the library of the application with the one of [prepared].
 *
 * It happens while the application starts, before anything has opened a file: no reading, import, export or cleaning
 * can be running. The files are moved, never copied, and [Step] is written after each group of moves. Whatever the
 * moment of an interruption, the next start goes on from there, and nothing uses the library before [advance] ends.
 * The former library is only deleted by [clear].
 */
internal class LibrarySwap(
    private val live: Map<String, File>,
    private val root: File,
    /** Lets a test stop everything before any change on the disk. */
    private val beforeChange: () -> Unit = {},
) {
    enum class Step {
        /** The user confirmed. The former library leaves its place. */
        REQUESTED,

        /** Its place is free for the new one. */
        FORMER_ASIDE,

        /** The new library is in place, and has never been opened. */
        IN_PLACE,

        /** Being opened. Found at startup, it means that the application did not survive it. */
        OPENING,

        /** It works: the former one can be deleted. */
        OPENED,

        /** It does not work. */
        REJECTED,

        /** The new library left its place: the former one can come back. */
        REJECTED_ASIDE,

        /** The former library is back. */
        REVERTED,
    }

    private val file = File(root, "step")
    private val former = File(root, "former")
    private val rejected = File(root, "rejected")

    /** Filled before [request]. Its files have the names of [live]. */
    val prepared = File(root, "new")

    fun step(): Step? = if (file.exists()) Step.valueOf(file.readText()) else null

    /** From now on, the next start replaces the library. */
    fun request() {
        check(step() == null) { "Another library is being replaced" }
        listOf(former, rejected).forEach { it.deleteRecursively() }
        check(File(prepared, DATABASE_ENTRY).exists()) { "Nothing to restore" }
        prepared.sync()
        mark(Step.REQUESTED)
    }

    fun mark(step: Step) {
        beforeChange()
        file.writeAtomically { it.write(step.name.toByteArray()) }
        root.sync()
    }

    /**
     * Moves the files until a complete library is in place. Does nothing without a request.
     *
     * An exception must stop the application: half a library must never be opened.
     */
    fun advance() {
        while (true) {
            when (step()) {
                Step.REQUESTED -> moveAll(live, inside(former), next = Step.FORMER_ASIDE)
                Step.FORMER_ASIDE -> moveAll(inside(prepared), live, next = Step.IN_PLACE)
                Step.OPENING, Step.REJECTED -> moveAll(live, inside(rejected), next = Step.REJECTED_ASIDE)
                Step.REJECTED_ASIDE -> moveAll(inside(former), live, next = Step.REVERTED)
                Step.IN_PLACE, Step.OPENED, Step.REVERTED, null -> return
            }
        }
    }

    /** Deletes what the replacement left, or a library that was prepared for nothing. */
    fun clear() {
        listOf(former, rejected, prepared).forEach {
            beforeChange()
            it.deleteRecursively()
        }
        // Last: until then, the next start deletes the rest.
        beforeChange()
        file.deleteOrLog()
    }

    private fun inside(folder: File) = live.mapValues { (name, _) -> File(folder, name) }

    /** Safe to repeat: a file already moved is no longer there to be moved. */
    private fun moveAll(
        from: Map<String, File>,
        to: Map<String, File>,
        next: Step,
    ) {
        from.forEach { (name, source) ->
            if (source.exists()) {
                val target = to.getValue(name)
                target.parentFile?.createFolder()
                beforeChange()
                source.moveTo(target)
            }
        }
        (from.values + to.values)
            .mapNotNull { it.parentFile }
            .distinct()
            .filter { it.exists() }
            .forEach { it.sync() }
        mark(next)
    }

    companion object {
        fun of(context: Context) = LibrarySwap(filesOf(context), File(context.filesDir, "restore"))

        /**
         * Everything that belongs to a library, unfinished work included: applied to another one, the batches, the
         * export and the journal of SQLite would damage it.
         */
        internal fun filesOf(context: Context): Map<String, File> {
            val database = context.getDatabasePath(DATABASE_ENTRY)
            val databases = listOf("", "-journal", "-wal", "-shm").map { File(database.path + it) }
            val images = listOf(IMAGES, THUMBNAILS, "staging", "quarantine")
            val others = images + listOf("import-drafts", "export.json", "datastore")
            return databases.associateBy { it.name } + others.associateWith { File(context.filesDir, it) }
        }
    }
}

/**
 * Ends the replacement of the library, if one was requested. Call it before anything else can open a file: before
 * the content providers, therefore before WorkManager.
 */
fun finishRestore(context: Context) {
    val swap = LibrarySwap.of(context)
    val isReplacing = swap.step() in setOf(LibrarySwap.Step.REQUESTED, LibrarySwap.Step.FORMER_ASIDE)
    swap.advance()
    // Exports, thumbnails and imported files of the former library.
    if (isReplacing) {
        context.cacheDir
            .listFiles()
            .orEmpty()
            .forEach { it.deleteOrLog() }
    }
}
