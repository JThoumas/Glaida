package app.glaida.ui.common

import android.app.Application
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** Swipes on a sheet as Material handles them. The screen is 800 dp high, and one dp is one pixel. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], qualifiers = "w360dp-h800dp-mdpi")
class SheetSwipeTest {
    private var closed = false

    private fun pass(ms: Long) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)

    private fun show(height: Int) {
        Robolectric.buildActivity(ComponentActivity::class.java).setup().get().setContent {
            MaterialTheme { GlaidaSheet({ closed = true }) { Box(Modifier.fillMaxWidth().height(height.dp)) } }
        }
        pass(1000)
    }

    /** A finger that gets to the next of these places every 10 ms, and lets go at the last one. */
    private fun swipe(places: List<Float>) {
        val view = ShadowDialog.getLatestDialog().window!!.decorView
        // Its own clock, because the one of the test also moves on while the sheet is drawn.
        val down = SystemClock.uptimeMillis()
        var now = down
        fun send(action: Int, y: Float) {
            val event = MotionEvent.obtain(down, now, action, 180f, y, 0)
            view.dispatchTouchEvent(event)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, places.first())
        places.drop(1).forEach {
            now += 10
            pass(10)
            send(MotionEvent.ACTION_MOVE, it)
        }
        send(MotionEvent.ACTION_UP, places.last())
        pass(1000)
    }

    private fun line(from: Float, to: Float, steps: Int) = (0..steps).map { from + (to - from) * it / steps }

    /** Pulls a sheet with this much in it down [by] so much, and stops. No finger is quite still, so it [trembles] a little at the end. */
    private fun pullAndStop(height: Int, by: Float, trembles: Float = -0.2f): Boolean {
        show(height)
        val top = 800f - height + 20
        swipe(line(top, top + by, 30) + List(15) { top + by } + listOf(top + by + trembles, top + by + 2 * trembles))
        return closed
    }

    @Test fun `a short sheet that is pulled far enough closes, also if the finger trembles up`() = assertEquals(true, pullAndStop(300, 205f))

    @Test fun `so does a tall one`() = assertEquals(true, pullAndStop(600, 260f))

    @Test fun `a short sheet that isn't pulled far enough stays open`() = assertEquals(false, pullAndStop(300, 120f))

    @Test fun `neither does a tall one`() = assertEquals(false, pullAndStop(600, 150f))

    @Test fun `half of a short sheet is half of all of it, with the handle`() = assertEquals(false, pullAndStop(200, 132f, trembles = 0.2f))

    @Test fun `a hard flick closes the sheet, and a small swipe doesn't`() {
        show(600)
        swipe(line(220f, 320f, 10))
        assertEquals(false, closed)
        swipe(line(220f, 400f, 3))
        assertEquals(true, closed)
    }

    @Test fun `a swipe back up opens the sheet again, however far it was pulled`() {
        show(600)
        swipe(line(220f, 560f, 30) + line(540f, 420f, 6))
        assertEquals(false, closed)
    }
}
