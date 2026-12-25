package com.iscan.core.backup

import android.content.Context
import android.util.Log
import com.iscan.core.storage.children
import com.iscan.core.storage.createFolder
import com.iscan.core.storage.deleteOrLog
import com.iscan.core.storage.moveTo
import com.iscan.core.storage.sync
import com.iscan.core.storage.writeAtomically
import java.io.File
import java.io.IOException
import java.nio.file.Files

/** Where DataStore keeps its file, from the folder of the application as in a prepared library. */
internal const val SETTINGS_FILE = "datastore/$SETTINGS_ENTRY"

private const val STEP_PREFIX = "step-"

/**
 * Replaces the library of the application with the one of [prepared].
 *
 * It happens while the application starts, before anything has opened a file: no reading, import, export or cleaning
 * can be running. The files are moved, never copied, and [Step] is written after each group of moves. Whatever the
 * moment of an interruption, the next start goes on from there, and nothing uses the library before [finish] ends.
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

    private val former = File(root, "former")
    private val rejected = File(root, "rejected")

    /** Space for the first steps of the replacement, even if the phone fills up after the confirmation. */
    private val reserve = File(root, "reserve")

    /** Filled before [request]. Its files have the names of [live]. */
    val prepared = File(root, "new")

    /** The step is the name of an empty file: changing it needs no free space. */
    fun step(): Step? = root.stepFile()?.let { Step.valueOf(it.name.removePrefix(STEP_PREFIX)) }

    /** False when nothing was prepared, or when it has disappeared since. */
    val isPrepared: Boolean
        get() = File(prepared, DATABASE_ENTRY).exists()

    /** From now on, the next start replaces the library. */
    fun request() {
        check(step() == null) { "Another library is being replaced" }
        listOf(former, rejected).forEach { it.deleteRecursively() }
        check(isPrepared) { "Nothing to restore" }
        prepared.sync()
        beforeChange()
        reserve.writeAtomically { it.write(ByteArray(SWAP_RESERVE_BYTES)) }
        mark(Step.REQUESTED)
    }

    fun mark(step: Step) {
        beforeChange()
        val next = File(root, STEP_PREFIX + step.name)
        val current = root.stepFile()
        if (current == null) Files.createFile(next.toPath()) else current.moveTo(next)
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

    /**
     * [advance], and a way out when the phone refuses a change: the former library comes back.
     *
     * An exception means that it could not, and that no library is whole yet: the application must stop, and the
     * next start tries again.
     */
    fun finish() {
        reserve.deleteOrLog()
        try {
            if (step() == Step.REQUESTED && !isPrepared) {
                // What was confirmed has disappeared: moving the current library aside would only lose it.
                move(inside(former), live)
                abandon()
            }
            advance()
        } catch (e: IOException) {
            Log.e(TAG, "Library not replaced: ${e.javaClass.simpleName}")
            when (step()) {
                // The step stays: the application then says that nothing was replaced, and calls [abandon].
                Step.REQUESTED -> {
                    move(inside(former), live)
                }

                Step.FORMER_ASIDE -> {
                    mark(Step.REJECTED)
                    advance()
                }

                else -> {
                    throw e
                }
            }
        }
    }

    /** Forgets a request that moved nothing. The step goes first: without the rest, it would empty the library. */
    fun abandon() {
        beforeChange()
        root.stepFile()?.let { Files.delete(it.toPath()) }
        root.sync()
        clear()
    }

    /** Deletes what the replacement left, or a library that was prepared for nothing. */
    fun clear() {
        if (!root.exists()) return
        listOf(former, rejected, prepared, reserve).forEach {
            beforeChange()
            it.deleteOrLog()
        }
        // Last: until then, the next start deletes the rest.
        beforeChange()
        root.stepFile()?.deleteOrLog()
        root.sync()
    }

    private fun inside(folder: File) = live.mapValues { (name, _) -> File(folder, name) }

    /** Safe to repeat: a file already moved is no longer there to be moved. */
    private fun moveAll(
        from: Map<String, File>,
        to: Map<String, File>,
        next: Step,
    ) {
        move(from, to)
        mark(next)
    }

    private fun move(
        from: Map<String, File>,
        to: Map<String, File>,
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
    }

    companion object {
        private const val TAG = "LibrarySwap"
        private const val SWAP_RESERVE_BYTES = 1024 * 1024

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

private fun File.stepFile(): File? = children().firstOrNull { it.name.startsWith(STEP_PREFIX) }

/**
 * Ends the replacement of the library, if one was requested. Call it before anything else can open a file: before
 * the content providers, therefore before WorkManager.
 */
fun finishRestore(context: Context) {
    val swap = LibrarySwap.of(context)
    // Exports, thumbnails and imported files of the former library. First, to leave more space for the replacement.
    if (swap.step() in setOf(LibrarySwap.Step.REQUESTED, LibrarySwap.Step.FORMER_ASIDE)) {
        context.cacheDir
            .listFiles()
            .orEmpty()
            .forEach { it.deleteOrLog() }
    }
    swap.finish()
}
