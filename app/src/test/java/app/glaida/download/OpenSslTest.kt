package app.glaida.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class OpenSslTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun `Python gets the settings without the app's environment`() {
        assumeTrue(runCatching { ProcessBuilder("python3", "--version").start().waitFor() == 0 }.getOrDefault(false))
        val packages = File(tmp.root, "usr/lib/python3.12/site-packages").also { it.mkdirs() }
        val conf = File(tmp.root, "openssl.cnf")
        // Twice, as on every start of the app.
        repeat(2) { configureOpenSsl(File(tmp.root, "usr"), conf) }
        val p = ProcessBuilder("python3", "-c", "import os; print(os.environ['OPENSSL_CONF'])").redirectErrorStream(true)
            .apply { environment().remove("OPENSSL_CONF"); environment()["PYTHONPATH"] = packages.path }.start()
        assertEquals(conf.absolutePath, p.inputStream.reader().readText().trim())
        assertEquals(OPENSSL_CONF, conf.readText())
    }

    @Test fun `without Python it says so`() {
        assertThrows(IllegalStateException::class.java) { configureOpenSsl(File(tmp.root, "usr"), File(tmp.root, "openssl.cnf")) }
    }
}
