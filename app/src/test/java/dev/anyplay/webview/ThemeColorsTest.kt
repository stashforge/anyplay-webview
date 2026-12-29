package dev.anyplay.webview

import android.app.Activity
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class ThemeColorsTest {
    private val host=Robolectric.buildActivity(Activity::class.java).setup().get()
    private val palette=Appearance(host)
    private val theme=palette.activeTheme.copy(id="custom:rose",label="Rose",linked=true)

    @Test fun linkedBaseAndManualEditsSurviveSaving() {
        val seed=Color.rgb(187,222,251)
        val p=ThemeGenerator.changeBase(theme,seed,true)
        assertNotEquals(Color.WHITE,p.lightCard)
        assertTrue(Color.blue(p.lightCard)>Color.red(p.lightCard))
        assertEquals(seed,p.darkStyle.seed)
        val locked=ThemeGenerator.overrideColor(p,true,Role.CARD,Color.WHITE)
        val updated=ThemeGenerator.changeBase(locked,Color.RED,false)
        assertEquals(Color.WHITE,updated.lightCard)
        val store=CustomThemes(host)
        store.save(updated)
        assertEquals(updated,store.list().single())
        val reset=ThemeGenerator.reset(updated,true,Role.CARD)
        assertTrue(reset.lightStyle.overrides.isEmpty())
        assertNotEquals(Color.WHITE,reset.lightCard)
        assertEquals(reset.lightBg,ThemeGenerator.changeBase(reset.copy(linked=false),seed,false).lightBg)
    }

    @Test fun inactiveEditsAndLegacyStorage() {
        val store=CustomThemes(host)
        store.save(theme)
        val second=theme.copy(id="custom:two",label="Second")
        store.save(second)
        store.save(theme.copy(label="Renamed"))
        assertEquals(second,Appearance(host).activeTheme)
        val legacy=ThemeCodec.encode(theme).substringBefore(",{")+"]"
        assertEquals(theme.copy(linked=false),ThemeCodec.decode(theme.id,legacy))
    }

    @Test fun generatedTextAndAccentAreReadable() {
        for(color in listOf(Color.RED,Color.BLUE,Color.GREEN,Color.YELLOW,Color.BLACK,Color.WHITE,0xfff5e4dd.toInt())) {
            val p=ThemeGenerator.changeBase(theme,color,true)
            for(light in listOf(true,false)) {
                assertNull(ThemeGenerator.problem(p,light))
                assertTrue(ThemeContrast.minimum(p,light,p.readableAccent(light,color))>=4.5)
                assertNotEquals(p.value(light,Role.CARD),p.value(light,Role.BACKGROUND))
            }
        }
    }

    private fun View.walk():Sequence<View> = sequence {
        yield(this@walk)
        if(this@walk is ViewGroup) for(i in 0 until childCount) yieldAll(getChildAt(i).walk())
    }

    @Test fun rotateDirectlyAndRestorePreviewPosition() {
        val root=ThemeEditor(host,null,null) {}.view
        host.setContentView(root)
        fun layout() {
            fun exact(dp:Int)=View.MeasureSpec.makeMeasureSpec(host.px(dp),View.MeasureSpec.EXACTLY)
            root.measure(exact(393),exact(851))
            root.layout(0,0,root.measuredWidth,root.measuredHeight)
        }
        layout()
        val rotate=root.walk().first { it.contentDescription=="Rotate preview" }
        fun portrait()=root.walk().filterIsInstance<android.widget.ScrollView>().first()
        portrait().scrollTo(0,host.px(100))
        rotate.performClick()
        layout()
        assertTrue(root.walk().any { it is android.widget.HorizontalScrollView })
        rotate.performClick()
        layout()
        assertEquals(host.px(100),portrait().scrollY)
    }

    @Test fun savedCardOpensEditorAndUpdatesInPlace() {
        val store=CustomThemes(host)
        store.save(theme)
        val active=theme.copy(id="custom:other",label="Other")
        store.save(active)
        val rows=android.widget.LinearLayout(host)
        var opened:ThemePalette?=null
        AppearanceOptions(rows,Appearance(host),{}) { opened=it }
        rows.walk().first { it.contentDescription=="Edit Rose" }.performClick()
        assertEquals(theme,opened)
        var saved=false
        val editor=ThemeEditor(host,opened,null) { saved=it }
        editor.view.walk().filterIsInstance<EditText>().first().setText("Blush")
        editor.view.walk().filterIsInstance<TextView>().first { it.text.toString()=="Save" }.performClick()
        assertTrue(saved)
        assertEquals("Blush",store.list().single { it.id==theme.id }.label)
        assertEquals(active,Appearance(host).activeTheme)
    }

    @Test fun compactSwatchesKeepSixWithCustomAndEightInPicker() {
        fun checkRow(row:ViewGroup,width:Int,count:Int) {
            row.measure(View.MeasureSpec.makeMeasureSpec(host.px(width),View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
            row.layout(0,0,row.measuredWidth,row.measuredHeight)
            assertEquals(count,row.childCount)
            assertEquals(host.px(34),row.height)
            assertEquals(host.px(34),row.getChildAt(0).width)
        }
        val choices=(1..8).associate { "Colour $it" to Color.rgb(it,0,0) }
        val controls=colourControls(host,palette,"Accent",choices,"Custom",Color.BLUE) { _,_-> } as ViewGroup
        val dots=controls.getChildAt(0) as ViewGroup
        checkRow(dots,216,6)
        assertTrue(dots.getChildAt(5).isSelected)
        val picker=swatches(host,palette,"Presets",choices.toList(),null) { _,_-> }
        checkRow(picker,304,8)
    }

    @Test fun pickerNeverRewritesTypingOrRecordsRejectedValues() {
        var result=0
        ColorPicker(host,palette,Color.BLACK).show(validate={ if(it==Color.WHITE) "Too bright" else null }) { result=it }
        val root=ShadowDialog.getLatestDialog().window!!.decorView
        val input=root.walk().filterIsInstance<EditText>().first()
        val apply=root.walk().filterIsInstance<TextView>().first { it.text.toString()=="Apply" }
        input.setText("#1234")
        assertEquals("#1234",input.text.toString())
        input.append("56")
        assertEquals("#123456",input.text.toString())
        input.setText("#fff")
        assertFalse(apply.isEnabled)
        assertTrue(ColorHistory(host).colors.isEmpty())
        input.setText("#123456")
        apply.performClick()
        assertEquals(Color.rgb(18,52,86),result)
        val history=ColorHistory(host)
        assertEquals(listOf(result),history.colors)
        history.forget(result)
        assertTrue(ColorHistory(host).colors.isEmpty())
    }
}
