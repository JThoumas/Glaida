package app.glaida.data

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PickedCoverTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun picture(w: Int, h: Int, color: Int = Color.RED) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
    private fun size(b: Bitmap) = b.width to b.height

    @Test fun `a large picture is scaled down and a small one isn't scaled up`() {
        assertEquals(1080 to 540, size(PickedCover.finish(picture(4000, 2000), Matrix())))
        assertEquals(300 to 200, size(PickedCover.finish(picture(300, 200), Matrix())))
    }

    @Test fun `a turned photo gets upright`() = assertEquals(200 to 300, size(PickedCover.finish(picture(300, 200), Matrix().apply { postRotate(90f) })))

    @Test fun `see-through parts become white`() = assertEquals(Color.WHITE, PickedCover.finish(picture(10, 10, Color.TRANSPARENT), Matrix()).getPixel(5, 5))

    @Test fun `a picture is saved as JPEG, and something else is refused`() = runBlocking {
        val ctx = RuntimeEnvironment.getApplication()
        val png = File(tmp.root, "a.png").apply { outputStream().use { picture(2400, 1200).compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val cover = PickedCover.load(ctx, Uri.fromFile(png))!!
        assertEquals(1080 to 540, cover.width to cover.height)
        assertEquals(listOf<Byte>(-1, -40), cover.jpeg.readBytes().take(2))
        assertNull(PickedCover.load(ctx, Uri.fromFile(File(tmp.root, "b.png").apply { writeText("no picture") })))
        assertNull(PickedCover.load(ctx, Uri.fromFile(File(tmp.root, "gone.png"))))
    }
}
