package pl.ballistics.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WindRangeSliderTest {
    @get:Rule val rule = createComposeRule()

    /** The two thumbs' values, light then strong, as the slider reports them to accessibility. */
    private fun thumbs(): List<Float> =
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
            .fetchSemanticsNodes()
            .map { it.config[SemanticsProperties.ProgressBarRangeInfo].current }

    private fun check(from: Pair<String, String>, to: Pair<String, String>) {
        var range by mutableStateOf(from)
        rule.setContent { WindRangeSlider(range.first, range.second, 0.0) { lo, hi -> range = lo to hi } }
        rule.waitForIdle()
        assertEquals(listOf(from.first.toFloat(), from.second.toFloat()), thumbs())
        // A fresh forecast fills both ends at once.
        range = to
        rule.waitForIdle()
        assertEquals(listOf(to.first.toFloat(), to.second.toFloat()), thumbs())
    }

    @Test
    fun aStrongerForecastMovesBothThumbs() = check("1.0" to "3.0", "5.0" to "9.0")

    @Test
    fun aLighterForecastMovesBothThumbs() = check("5.0" to "9.0", "1.0" to "3.0")

    @Test
    fun aWiderForecastMovesBothThumbs() = check("4.0" to "5.0", "2.0" to "11.0")
}
