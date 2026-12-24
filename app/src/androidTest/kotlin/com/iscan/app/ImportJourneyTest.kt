package com.iscan.app

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertArrayEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Import with the real files and database; only the picker of Android is replaced. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class ImportJourneyTest {
    @get:Rule(order = 0)
    val emptyDatabase = EmptyDatabaseRule()

    @get:Rule(order = 1)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 2)
    val picker = FakePicker()

    @get:Rule(order = 3)
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun importsCardsFrontAndBackThenFindsThemAgain() {
        val scans = context.filesOf(*Array(4) { SamplePage("Carte ${it + 1}") })
        val broken = File(context.cacheDir, "notes.txt").apply { writeText("not an image") }
        val before = scans.map { it.readBytes() }
        picker.files = scans.reversed() + broken
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.tap("Scanner")
            compose.tap("Importer des scans existants")
            compose.tap("Choisir des fichiers ou des PDF")
            compose.tap("Carte de visite")
            compose.awaitText("Importer 4 documents")
            compose.tap("Changer le regroupement")
            compose.tap("Plusieurs images = un document")
            compose.tap("Appliquer")
            compose.awaitText("scan 1.jpg, scan 2.jpg").assertIsDisplayed()
            compose.tap("Importer 2 documents")

            compose.awaitText("2 documents importés", substring = true).assertIsDisplayed()
            compose.awaitText("notes.txt", substring = true).assertIsDisplayed()
            compose.tap("Terminer")
            compose.awaitText("carte-001", substring = true).assertIsDisplayed()
            compose.awaitText("carte-002", substring = true).assertIsDisplayed()

            // The same files are now duplicates.
            picker.files = scans
            compose.tapIcon("Plus d’options")
            compose.tap("Importer")
            compose.tap("Choisir des fichiers ou des PDF")
            compose.tap("Carte de visite")
            compose.awaitText("4 fichiers non repris", substring = true).assertIsDisplayed()
        }
        scans.zip(before).forEach { (file, bytes) -> assertArrayEquals(bytes, file.readBytes()) }
    }
}
