package app.glaida.update

/** The Python that youtubedl-android brings, which itself can only run yt-dlp with it. [program] is run with [env]. */
internal class Python(private val program: String, private val env: Map<String, String>) {
    /** Its errors come with its output. */
    fun start(vararg args: String): Process =
        ProcessBuilder(listOf(program) + args).redirectErrorStream(true).apply { environment().putAll(env) }.start()
}
