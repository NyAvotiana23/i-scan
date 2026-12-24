package com.iscan.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.iscan.feature.library.R as LibraryR

@RunWith(AndroidJUnit4::class)
class HomeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun homeShowsTheEmptyState() {
        val title = composeRule.activity.getString(LibraryR.string.library_empty_title)

        composeRule.onNodeWithText(title).assertIsDisplayed()
    }
}
