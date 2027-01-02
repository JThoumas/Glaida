package app.glaida.ui.common

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import java.util.concurrent.TimeUnit

/** Rows that are dragged in a sheet, with real touches. The screen is 800 dp high, and one dp is one pixel. */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], qualifiers = "w360dp-h800dp-mdpi")
class SheetDragTest {
    private lateinit var state: GlaidaSheetState
    private var order by mutableStateOf(listOf(1, 2))

    private fun pass(ms: Long) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)

    /** Two rows of 100 dp at the bottom of a sheet, with a handle at their left. */
    private fun show() {
        Robolectric.buildActivity(ComponentActivity::class.java).setup().get().setContent {
            MaterialTheme {
                state = rememberGlaidaSheetState()
                GlaidaSheet({}, state = state) {
                    val rows = rememberLazyListState()
                    val drag = rememberReorderableLazyListState(rows) { from, to -> order = order.toMutableList().apply { add(to.index, removeAt(from.index)) } }
                    LazyColumn(Modifier.weight(1f, fill = false), rows) {
                        items(order, key = { it }) {
                            ReorderableItem(drag, key = it) {
                                Box(Modifier.fillMaxWidth().height(100.dp)) { Box(Modifier.keepDrag().draggableHandle().size(48.dp, 100.dp)) }
                            }
                        }
                    }
                }
            }
        }
        pass(1000)
    }

    /** A finger on the handle that gets to the next of these places every 10 ms. Returns how far the sheet moved at most. */
    private fun drag(places: List<Float>): Float {
        val view = ShadowDialog.getLatestDialog().window!!.decorView
        val before = state.material.requireOffset()
        val down = SystemClock.uptimeMillis()
        var now = down
        fun send(action: Int, y: Float) {
            val event = MotionEvent.obtain(down, now, action, 24f, y, 0)
            view.dispatchTouchEvent(event)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, places.first())
        val moved = places.drop(1).maxOf {
            now += 10
            pass(10)
            send(MotionEvent.ACTION_MOVE, it)
            state.material.requireOffset() - before
        }
        send(MotionEvent.ACTION_UP, places.last())
        pass(1000)
        return moved
    }

    private fun line(from: Float, to: Float) = (0..20).map { from + (to - from) * it / 20 }

    @Test fun `the sheet stays where it is while a row is dragged, also after the finger held still`() {
        show()
        assertEquals(0f, drag(line(650f, 710f) + List(10) { 710f } + line(710f, 790f)))
        assertEquals(listOf(2, 1), order)
    }

    @Test fun `a row is drawn inside its list`() {
        assertEquals(0f, pastEdge(40f, row = 100, list = 300))
        assertEquals(-60f, pastEdge(260f, row = 100, list = 300))
        assertEquals(30f, pastEdge(-30f, row = 100, list = 300))
        assertEquals("one that doesn't fit", 0f, pastEdge(-30f, row = 400, list = 300))
    }

    /** From where to where a row of 100 dp is red, in a list that goes from 100 to 400. */
    private fun drawn(at: Int, lifted: Boolean): Pair<Int, Int> {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            var list by remember { mutableStateOf<LayoutCoordinates?>(null) }
            Box(Modifier.fillMaxSize().padding(top = 100.dp)) {
                Box(Modifier.fillMaxWidth().height(300.dp).onGloballyPositioned { list = it }) {
                    Box(Modifier.offset(y = at.dp).keptIn({ list }, lifted).fillMaxWidth().height(100.dp).background(Color.Red))
                }
            }
        }
        pass(1000)
        val view = activity.window.decorView
        val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(picture))
        val red = (0 until picture.height).filter { picture.getPixel(180, it) == android.graphics.Color.RED }
        return red.first() to red.last() + 1
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun `a lifted row is drawn whole at the edge`() {
        assertEquals(300 to 400, drawn(260, lifted = true))
        assertEquals(100 to 200, drawn(-30, lifted = true))
        assertEquals("only while it's dragged", 360 to 460, drawn(260, lifted = false))
    }
}
