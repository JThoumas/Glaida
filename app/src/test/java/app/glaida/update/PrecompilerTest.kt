package app.glaida.update

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Runs the real script with the computer's own Python, on a small program packed like yt-dlp. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class PrecompilerTest {
    @get:Rule val tmp = TemporaryFolder()
    private val out by lazy { File(tmp.root, "compiled") }

    @Before fun python() = assumeTrue(runCatching { ProcessBuilder("python3", "--version").start().waitFor() == 0 }.getOrDefault(false))

    private fun precompiler(id: String = "1") = Precompiler(Python("python3", emptyMap()), id)

    private fun program(version: String = "__version__ = '2026.12.22'"): File = tmp.newFile().apply {
        outputStream().use { file ->
            file.write("#!/usr/bin/env python3\n".toByteArray())
            ZipOutputStream(file).use { zip ->
                mapOf("__main__.py" to "from app.version import __version__\nprint(__version__)\n", "app/__init__.py" to "", "app/version.py" to version, "app/data.txt" to "data")
                    .forEach { (name, text) -> zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry() }
            }
        }
    }

    private fun run(f: File) = ProcessBuilder("python3", f.path, "--version").redirectErrorStream(true).start().inputStream.reader().readText().trim()

    @Test fun `the result runs, and has the compiled files next to the others`() {
        assertTrue(precompiler().compile(program(), out))
        assertEquals("2026.12.22", run(out))
        val names = ZipFile(out).use { zip -> zip.entries().asSequence().map { it.name }.toSet() }
        assertEquals(setOf("__main__.py", "app/__init__.py", "app/__init__.pyc", "app/version.py", "app/version.pyc", "app/data.txt"), names)
    }

    @Test fun `files compiled by another Python are passed over`() {
        assertTrue(precompiler().compile(program(), out))
        val other = tmp.newFile()
        ZipFile(out).use { zip ->
            ZipOutputStream(other.outputStream()).use { to ->
                zip.entries().asSequence().forEach { e ->
                    val bytes = zip.getInputStream(e).readBytes()
                    // They start with a number that stands for the version of Python.
                    if (e.name.endsWith(".pyc")) { bytes[0] = 1; bytes[1] = 1 }
                    to.putNextEntry(ZipEntry(e.name)); to.write(bytes); to.closeEntry()
                }
            }
        }
        assertEquals("2026.12.22", run(other))
    }

    @Test fun `it knows its own results, until the app is updated`() {
        val plain = program()
        assertFalse(precompiler().isDone(plain))
        assertTrue(precompiler().compile(plain, out))
        assertTrue(precompiler().isDone(out))
        assertFalse(precompiler("12").isDone(out))
        assertFalse(precompiler("2").isDone(out))
        assertFalse(precompiler().isDone(File(tmp.root, "missing")))
    }

    @Test fun `compiling a result again doesn't add the files twice`() {
        assertTrue(precompiler().compile(program(), out))
        val again = File(tmp.root, "again")
        assertTrue(precompiler("2").compile(out, again))
        assertTrue(precompiler("2").isDone(again))
        assertEquals("2026.12.22", run(again))
        ZipFile(again).use { assertEquals(6, it.size()) }
    }

    @Test fun `a result that doesn't run is not kept`() {
        assertFalse(precompiler().compile(program(version = "raise SystemExit(1)"), out))
        assertFalse(out.exists())
    }

    @Test fun `a file that can't be compiled or a missing Python leaves nothing`() {
        assertFalse(precompiler().compile(program(version = "this is not Python"), out))
        assertFalse(precompiler().compile(tmp.newFile().apply { writeText("no zip") }, out))
        assertFalse(Precompiler(Python("/none/python", emptyMap()), "1").compile(program(), out))
        assertFalse(out.exists())
    }
}
