package dev.anyplay.webview

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import dev.anyplay.webview.player.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PanelBehaviorTest {
    private val host = Robolectric.buildActivity(Activity::class.java).setup().get().apply {
        getSharedPreferences("library", 0).edit().putString("motion", "Off").commit()
    }

    @Test fun independentGroupsSurviveRefreshAndResetOnReopen() {
        val groups = MenuItems(listOf("A (720p)", "B (720p)", "C (720p)"), 1)
            .groups(emptyList(), null, 720)
        fun open() = PlayerChoices(host, "Qualities").apply { qualities(groups) {} }
        fun PlayerChoices.visibleGroups() = groups.indices.filter {
            rows.getChildAt(2 * it + 1).visibility == View.VISIBLE
        }
        val panel = open()
        check(groups.first().active)
        check(panel.visibleGroups() == listOf(0))
        panel.rows.getChildAt(2).performClick()
        check(panel.visibleGroups() == listOf(0, 1))
        panel.rows.getChildAt(0).performClick()
        panel.qualities(groups) {}
        check(panel.visibleGroups() == listOf(1))
        check(open().visibleGroups() == listOf(0))
    }

    @Test fun underlineFollowsActualTabBounds() {
        for (direction in listOf(View.LAYOUT_DIRECTION_LTR, View.LAYOUT_DIRECTION_RTL)) {
            val panel = PlayerChoices(host, "Tabs")
            panel.connectedTabs(listOf("Tracks", "Appearance")) {}
            val tabs = panel.pinned.getChildAt(0) as PanelTabs
            tabs.layoutDirection = direction
            val bar = tabs.getChildAt(0) as ViewGroup
            val indicator = tabs.getChildAt(2)
            for (width in listOf(801, 642)) {
                tabs.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(host.px(Ui.touch), View.MeasureSpec.EXACTLY))
                tabs.layout(0, 0, width, tabs.measuredHeight)
                check((bar.getChildAt(0).left == 0) == (direction == View.LAYOUT_DIRECTION_LTR))
                for (i in 0..1) {
                    val tab = bar.getChildAt(i)
                    tab.performClick()
                    check(tab.isSelected && tab.height >= host.px(Ui.touch))
                    check(indicator.x == tab.left.toFloat() && indicator.width == tab.width)
                }
            }
        }
    }

    @Test fun compactSliderFitsItsIconAndLabel() {
        val panel = PlayerChoices(host, "Subtitles")
        panel.adjustment(TrackAdjustment.SIZE, 100.0) {}
        val row = panel.rows.getChildAt(0) as LinearLayout
        for (width in listOf(272, 350)) {
            row.measure(View.MeasureSpec.makeMeasureSpec(host.px(width), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.UNSPECIFIED)
            check(row.orientation == if (width == 272) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL) { "width=$width orientation=${row.orientation} label=${row.getChildAt(0).measuredWidth}" }
        }
    }
}
