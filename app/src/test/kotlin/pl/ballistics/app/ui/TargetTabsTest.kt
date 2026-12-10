package pl.ballistics.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.ballistics.app.data.SavedTarget
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TargetTabsTest {
    @get:Rule val rule = createComposeRule()

    private var targets = listOf(SavedTarget(id = "a", name = "Gong 300"), SavedTarget(id = "b", name = "Steel 600"))

    private fun tabs() = rule.setContent {
        var list by remember { mutableStateOf(targets) }
        var active by remember { mutableStateOf<String?>("a") }
        TargetTabs(
            targets = list,
            activeId = active,
            onSelect = { active = it },
            onAdd = {},
            onRename = { id, name -> list = list.map { if (it.id == id) it.copy(name = name) else it }; targets = list },
            onDelete = { id -> list = list.filterNot { it.id == id }; targets = list; active = null },
        )
    }

    // The strip is a popup window; Robolectric does not place its window, so press its buttons directly.
    private fun tap(label: String) = rule.onNodeWithText(label).performSemanticsAction(SemanticsActions.OnClick)

    private fun step() = repeat(5) {
        rule.mainClock.advanceTimeByFrame()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
    }

    @Test
    fun tappingTheOpenTargetRenamesItInPlace() {
        tabs()
        rule.onNodeWithText("Gong 300").performClick()
        tap("Rename")
        rule.onNodeWithTag("targetRename", useUnmergedTree = true).performTextReplacement("Plate 350")
        rule.onNodeWithTag("targetRename", useUnmergedTree = true).performImeAction()
        assertEquals("Plate 350", targets.first().name)
        rule.onNodeWithText("Plate 350").assertExists()
    }

    @Test
    fun deleteAsksAgainInPlaceAndCancelKeepsTheTarget() {
        tabs()
        rule.onNodeWithText("Gong 300").performClick()
        tap("Delete")
        rule.onNodeWithText("Rename").assertDoesNotExist()
        tap("Cancel")
        assertEquals(2, targets.size)
        tap("Delete")
        tap("Delete")
        rule.waitForIdle()
        assertEquals(listOf("b"), targets.map { it.id })
        rule.onAllNodesWithText("Gong 300").assertCountEquals(0)
    }

    @Test
    fun tappingAnotherTargetOnlySelectsIt() {
        tabs()
        rule.onNodeWithText("Steel 600").performClick()
        rule.onNodeWithText("Rename").assertDoesNotExist()
    }
}
