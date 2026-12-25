package app.glaida.update

import android.util.Log
import java.io.File
import java.io.RandomAccessFile

/**
 * Compiles yt-dlp. It comes as Python source, which Python otherwise compiles again on every run. [python] is run with [env].
 * Results are marked with [id], so that they are made again when it changes, because the app may then have another Python.
 */
internal class Precompiler(private val python: String, private val env: Map<String, String>, id: String) {
    private val mark = "glaida-compiled-$id"

    /** The mark is the comment of the zip file, which is at its end. */
    fun isDone(f: File): Boolean = runCatching {
        RandomAccessFile(f, "r").use { file ->
            val end = ByteArray(mark.length)
            file.seek(file.length() - end.size)
            file.readFully(end)
            String(end, Charsets.ISO_8859_1) == mark
        }
    }.getOrDefault(false)

    /** Writes a compiled copy of [from] to [to]. False, and no file, if that fails or the copy doesn't run. */
    fun compile(from: File, to: File): Boolean {
        val done = runCatching {
            run("-c", SCRIPT, from.path, to.path, mark)
            check(run(to.path, "--version").isNotBlank()) { "The compiled file printed no version" }
        }.onFailure { Log.w("Precompiler", "Couldn't compile $from", it) }.isSuccess
        if (!done) to.delete()
        return done
    }

    private fun run(vararg args: String): String {
        val p = ProcessBuilder(listOf(python) + args).redirectErrorStream(true).apply { environment().putAll(env) }.start()
        val out = p.inputStream.bufferedReader().use { it.readText() }
        val code = p.waitFor()
        check(code == 0) { "Python ended with $code: ${out.takeLast(500)}" }
        return out
    }

    private companion object {
        /**
         * The source stays next to the compiled files, for a Python that can't read them. The flag 1 tells Python not to
         * compare them with the source.
         */
        val SCRIPT = """
            import importlib.util, marshal, struct, sys, zipfile
            src, dst, mark = sys.argv[1:]
            with zipfile.ZipFile(src) as a, open(dst, 'wb') as f:
                f.write(b'#!/usr/bin/env python3\n')
                with zipfile.ZipFile(f, 'w', zipfile.ZIP_DEFLATED) as b:
                    b.comment = mark.encode()
                    for i in a.infolist():
                        if i.filename.endswith('.pyc'):
                            continue
                        data = a.read(i)
                        b.writestr(i.filename, data)
                        if i.filename.endswith('.py') and i.filename != '__main__.py':
                            code = compile(data, i.filename, 'exec', dont_inherit=True)
                            b.writestr(i.filename + 'c', importlib.util.MAGIC_NUMBER + struct.pack('<I', 1)
                                       + importlib.util.source_hash(data) + marshal.dumps(code))
        """.trimIndent()
    }
}
