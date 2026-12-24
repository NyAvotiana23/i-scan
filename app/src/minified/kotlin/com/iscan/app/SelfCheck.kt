package com.iscan.app

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.os.Bundle
import android.util.Log
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.ScanPreparation
import com.iscan.core.model.ScannerProblem
import com.iscan.core.scanner.DocumentScanner
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.minutes

private const val TAG = "SelfCheck"
private val PROVIDED_CATEGORIES = setOf("carte", "flyer", "livre")

/**
 * Checks the application as R8 leaves it: start, database and preparation of the real scanner.
 *
 * It is part of the application, not of a separate test package: a test package would need rules that keep code
 * R8 removes from the published version.
 */
class SelfCheck : Instrumentation() {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun categories(): CategoryRepository

        fun scanner(): DocumentScanner
    }

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        super.onStart()
        // Any failure, of any kind, must reach the output read by the CI.
        val result = runCatching { check() }
        result.exceptionOrNull()?.let { Log.e(TAG, "Failed", it) }
        val message = result.fold({ "SELF_CHECK_OK, scanner: $it" }, { "SELF_CHECK_FAILED: $it" })
        finish(Activity.RESULT_OK, Bundle().apply { putString(REPORT_KEY_STREAMRESULT, message) })
    }

    /** Returns how the preparation of the scanner ended. */
    private fun check(): String {
        val intent = Intent(targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = startActivitySync(intent)
        val dependencies = EntryPointAccessors.fromApplication<Dependencies>(targetContext.applicationContext)
        return runBlocking {
            withTimeout(3.minutes) {
                val prefixes =
                    dependencies
                        .categories()
                        .observeAll()
                        .first()
                        .map { it.settings.prefix }
                check(prefixes.toSet() == PROVIDED_CATEGORIES) { "Categories $prefixes" }
                val steps = dependencies.scanner().prepare(activity, pageLimit = 2)
                val end = steps.onEach { Log.i(TAG, "Scanner: ${it.name()}") }.last()
                // The scanner turns any exception into UNKNOWN: that is how a class removed by R8 shows.
                check(end != ScanPreparation.Unavailable(ScannerProblem.UNKNOWN)) { "Scanner failed" }
                end.name()
            }
        }
    }

    // R8 renames the classes.
    private fun ScanPreparation.name(): String =
        when (this) {
            is ScanPreparation.Downloading -> "downloading $percent"
            is ScanPreparation.Ready -> "ready"
            is ScanPreparation.Unavailable -> "unavailable, $problem"
        }
}
