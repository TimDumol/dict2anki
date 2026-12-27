package com.tim.d2a

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextRange
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tim.d2a.ui.FormTextField
import com.tim.d2a.ui.theme.DictAnkiTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FormTextFieldTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @OptIn(ExperimentalTestApi::class)
    @Test fun rapidInputBeforeRecompositionKeepsTextSelectionAndComposition() {
        val input = TextFieldState("Hoy salgo")
        rule.runOnUiThread { rule.activity.setContent {
            DictAnkiTheme { FormTextField(input, label = { Text("Context") }) }
        } }
        rule.onNodeWithText("Context").performClick().performTextInputSelection(TextRange(4))
        rule.runOnIdle {
            val editor = rule.activity.window.decorView.findFocus()
            val connection = editor.onCreateInputConnection(android.view.inputmethod.EditorInfo())
            assertNotNull("A focused state-based field must accept IME input", connection)
            connection!!
            connection.beginBatchEdit()
            "realmente ".forEach { connection.commitText(it.toString(), 1) }
            connection.setComposingText("sí ", 1)
            connection.endBatchEdit()
            assertEquals("Hoy realmente sí salgo", input.text.toString())
            assertEquals(TextRange(17), input.selection)
            assertEquals(TextRange(14, 17), input.composition)
        }
        rule.waitForIdle()
        rule.runOnIdle {
            assertEquals("Hoy realmente sí salgo", input.text.toString())
            assertEquals(TextRange(17), input.selection)
            assertEquals(TextRange(14, 17), input.composition)
        }
    }

    @Test fun fieldsKeepIndependentStateIncludingSecureInput() {
        val first = TextFieldState()
        val second = TextFieldState()
        val secret = TextFieldState()
        rule.runOnUiThread { rule.activity.setContent {
            DictAnkiTheme {
                Column {
                    FormTextField(first, Modifier.testTag("first"))
                    FormTextField(second, Modifier.testTag("second"))
                    FormTextField(secret, Modifier.testTag("secret"), secure = true)
                }
            }
        } }
        rule.onNodeWithTag("first").performTextInput("una frase")
        rule.onNodeWithTag("second").performTextInput("a phrase")
        rule.onNodeWithTag("secret").performTextInput("sk-test-key")
        rule.runOnIdle {
            assertEquals("una frase", first.text.toString())
            assertEquals("a phrase", second.text.toString())
            assertEquals("sk-test-key", secret.text.toString())
        }
    }
}
