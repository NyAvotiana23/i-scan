package com.iscan.app

import android.app.UiAutomation
import android.content.Context
import android.content.res.Configuration
import android.os.ParcelFileDescriptor
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider

private const val TIMEOUT_MS = 15_000L
private val VERTICAL_LIST =
    hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

/** Waits for a node: saving images and reading the database take a moment. */
fun ComposeTestRule.await(matcher: SemanticsMatcher): SemanticsNodeInteraction {
    waitUntil(TIMEOUT_MS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() || scrollsTo(matcher) }
    return onNode(matcher)
}

/** In landscape, few items of a list are on screen: the others do not exist until it scrolls. */
private fun ComposeTestRule.scrollsTo(matcher: SemanticsMatcher): Boolean {
    val configuration = ApplicationProvider.getApplicationContext<Context>().resources.configuration
    if (configuration.orientation != Configuration.ORIENTATION_LANDSCAPE) return false
    val lists = onAllNodes(VERTICAL_LIST)
    return lists.fetchSemanticsNodes().indices.any { index ->
        // Fails when the list does not hold it, or not yet.
        runCatching { lists[index].performScrollToNode(matcher) }.isSuccess
    }
}

/** Brings a node on screen when what holds it scrolls. */
fun SemanticsNodeInteraction.reveal(): SemanticsNodeInteraction {
    val parents = generateSequence(fetchSemanticsNode().parent) { it.parent }
    return if (parents.any { SemanticsActions.ScrollBy in it.config }) performScrollTo() else this
}

fun ComposeTestRule.awaitText(
    text: String,
    substring: Boolean = false,
): SemanticsNodeInteraction = await(hasText(text, substring = substring))

/** Never a text field: the one of a form being closed can hold the same text as the next screen. */
fun ComposeTestRule.tap(text: String) {
    await(hasText(text) and !hasSetTextAction()).reveal().performClick()
}

fun ComposeTestRule.tapIcon(description: String) {
    await(hasContentDescription(description)).reveal().performClick()
}

/** The name is the only text field of a new category while the advanced options are closed. */
fun ComposeTestRule.typeCategory(name: String) {
    await(hasSetTextAction()).performTextInput(name)
}

/** Scrolls the only vertical list of the screen. */
fun ComposeTestRule.scrollTo(matcher: SemanticsMatcher) {
    await(VERTICAL_LIST).performScrollToNode(matcher)
}

/** Taps the image of the detail, at a [position] given from 0 to 1 in an image of this [aspectRatio]. */
fun ComposeTestRule.tapImage(
    position: Offset,
    aspectRatio: Float,
) {
    await(hasContentDescription("Face 1, image 1", substring = true)).performTouchInput {
        val shownWidth = minOf(width.toFloat(), height * aspectRatio)
        val shown = Offset(shownWidth, shownWidth / aspectRatio)
        click(center + Offset((position.x - 0.5f) * shown.x, (position.y - 0.5f) * shown.y))
    }
}

/** Runs a command on the device and waits for its end. */
fun UiAutomation.shell(command: String) {
    ParcelFileDescriptor.AutoCloseInputStream(executeShellCommand(command)).use { it.readBytes() }
}
