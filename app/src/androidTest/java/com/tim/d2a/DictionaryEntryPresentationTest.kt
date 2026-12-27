package com.tim.d2a

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.tim.d2a.data.DictionaryEntry
import com.tim.d2a.ui.DefinitionCard
import com.tim.d2a.ui.theme.DictAnkiTheme
import org.junit.Rule
import org.junit.Test

class DictionaryEntryPresentationTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun entriesCollapseIndependentlyAndKeepTheirSourcesVisible() {
        rule.activity.setContent {
            DictAnkiTheme {
                var firstExpanded by rememberSaveable { mutableStateOf(true) }
                var secondExpanded by rememberSaveable { mutableStateOf(false) }
                Column {
                    DefinitionCard(DictionaryEntry("banco", "noun", "A financial institution.", source = "First dictionary"),
                        firstExpanded, { firstExpanded = !firstExpanded }, 0)
                    DefinitionCard(DictionaryEntry("banco", "noun", "A bench for sitting.", source = "Other dictionary"),
                        secondExpanded, { secondExpanded = !secondExpanded }, 1)
                }
            }
        }
        rule.onNodeWithText("A financial institution.").assertIsDisplayed()
        rule.onNodeWithText("A bench for sitting.").assertDoesNotExist()
        rule.onNodeWithTag("dictionary-entry-toggle:0").performClick()
        rule.onNodeWithText("A financial institution.").assertDoesNotExist()
        rule.onNodeWithText("First dictionary").assertIsDisplayed()
        rule.onNodeWithText("Other dictionary").assertIsDisplayed()
        rule.onNodeWithTag("dictionary-entry-toggle:1").performClick()
        rule.onNodeWithText("A bench for sitting.").assertIsDisplayed()
        rule.onNodeWithText("A financial institution.").assertDoesNotExist()
        rule.onNodeWithTag("dictionary-entry-toggle:0").performClick()
        rule.onNodeWithText("A financial institution.").assertIsDisplayed()
        rule.onNodeWithText("A bench for sitting.").assertIsDisplayed()
    }
}
