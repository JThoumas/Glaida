package app.glaida.update

import android.util.Log
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File

/** What yt-dlp can't do by itself. It reads these plugins from the folder [dir]. Without them it still runs. */
internal class EnginePlugins(private val dir: File) {
    /** yt-dlp stops with an error if the folder it should read plugins from, or a step it should run, is missing. */
    private val ready by lazy {
        runCatching {
            write("extractor/glaida_cache.py", CACHE)
            write("postprocessor/glaida_keep_both.py", KEEP_BOTH)
        }.onFailure { Log.w("EnginePlugins", "No plugins", it) }.isSuccess
    }

    private fun write(path: String, text: String) {
        val f = File(dir, "glaida/yt_dlp_plugins/$path")
        if (!f.exists() || f.readText() != text) { f.parentFile!!.mkdirs(); f.writeText(text) }
    }

    /** With [keepBoth], a song or video whose file is there already gets its quality in the name, such as "Song (Opus 61 kbps)". */
    fun addTo(r: YoutubeDLRequest, keepBoth: Boolean) {
        if (!ready) return
        r.addOption("--plugin-dirs", dir.path)
        // Before yt-dlp makes the name of the file.
        if (keepBoth) r.addOption("--use-postprocessor", "GlaidaKeepBoth:when=video")
    }

    private companion object {
        /**
         * Turns on what [EngineCache] is about. A new yt-dlp may prepare scripts in another way, so each version has its own. If
         * yt-dlp changes too much for this, it runs without.
         */
        val CACHE = """
            try:
                from yt_dlp.extractor.youtube.jsc._builtin.ejs import EJSBaseJCP
                from yt_dlp.version import __version__
                EJSBaseJCP._CACHE_SECTION += '-' + __version__
                EJSBaseJCP._ENABLE_PREPROCESSED_PLAYER_CACHE = True
            except Exception:
                pass
        """.trimIndent() + "\n"

        /**
         * Only for a single song or video. It works out the ending that the file will have, because yt-dlp only looks for the one it
         * downloads. If there's a file with the quality in its name too, that is told like a finished download, and nothing is
         * loaded. If anything goes wrong here, or the quality isn't known, yt-dlp goes on as if this wasn't there.
         */
        val KEEP_BOTH = """
            import os
            import re

            from yt_dlp.postprocessor.common import PostProcessor
            from yt_dlp.utils import DownloadCancelled, replace_extension, sanitize_filename

            ENDING = '.%(ext)s'
            SOUND = (
                ('mp4a|aac', 'M4A', 'm4a'), ('opus', 'Opus', 'opus'), ('vorbis', 'Vorbis', 'ogg'), ('mp3', 'MP3', 'mp3'),
                ('flac', 'FLAC', 'flac'), ('alac', 'ALAC', 'm4a'),
            )
            PICTURE = (('avc|h264', 'H.264'), ('hev|hvc|h265', 'H.265'), ('vp0?9', 'VP9'), ('vp0?8', 'VP8'), ('av0?1', 'AV1'))


            def find(table, codec):
                return next((row[1:] for row in table if re.match(row[0], (codec or '').lower())), None)


            class GlaidaKeepBothPP(PostProcessor):
                def run(self, info):
                    there = None
                    try:
                        there = self.rename(info)
                    except Exception as e:
                        self.write_debug(f'Keep both: {e!r}')
                    if there:
                        self._downloader.params['break_per_url'] = True
                        raise DownloadCancelled('Already there')
                    return [], info

                def rename(self, info):
                    # Adds the quality to the name if the file exists. Returns the path if that one exists too.
                    ydl = self._downloader
                    template = ydl.params['outtmpl']['default']
                    if info.get('playlist_index') is not None or not template.endswith(ENDING):
                        return None
                    ext, quality = self.song(info) if self.extracts() else self.video(info)
                    if not ext or not quality or not os.path.exists(self.path(info, ext)):
                        return None
                    if ydl.params.get('restrictfilenames'):
                        name = '_' + sanitize_filename(quality, restricted=True)
                    else:
                        name = f' ({quality})'
                    ydl.params['outtmpl']['default'] = template[:-len(ENDING)] + name.replace('%', '%%') + ENDING
                    path = self.path(info, ext)
                    if not os.path.exists(path):
                        return None
                    for line in ydl.params['forceprint'].get('before_dl', ()):
                        ydl.to_stdout(ydl.evaluate_outtmpl(line, {**info, 'filename': path}))
                    ydl.to_stdout(path)
                    return path

                def path(self, info, ext):
                    return replace_extension(self._downloader.prepare_filename(info), ext, info.get('ext'))

                def step(self, name):
                    return next((pp for pp in self._downloader._pps['post_process'] if pp.pp_key() == name), None)

                def extracts(self):
                    return self.step('ExtractAudio') is not None

                def song(self, info):
                    # What ExtractAudio makes of it.
                    name, ext = find(SOUND, info.get('acodec')) or (None, None)
                    wanted = self.step('ExtractAudio').mapping
                    if wanted == 'best' and info.get('ext') in self.step('ExtractAudio').COMMON_AUDIO_EXTS:
                        ext = info['ext']
                        name = name or ext.upper()
                    elif wanted not in ('best', ext):
                        # Converted, so what the stream had doesn't count.
                        kbps = self.step('ExtractAudio')._preferredquality
                        return wanted, f'{wanted.upper()} {kbps:.0f} kbps' if kbps and kbps > 10 else f'{wanted.upper()} best'
                    rate = info.get('abr') or (info.get('tbr') if info.get('vcodec') == 'none' else None)
                    return ext, f'{name} {rate:.0f} kbps' if name and rate else name

                def video(self, info):
                    ext = info.get('ext')
                    if (ext == 'webm' and info.get('requested_formats') and info.get('thumbnails')
                            and self.get_param('merge_output_format') is None and self.step('EmbedThumbnail')):
                        ext = 'mkv'
                    lines = re.match(r'\d+p\d*', next((f.get('format_note') or '' for f in info.get('requested_formats') or [info]), ''))
                    size = min((n for n in (info.get('width'), info.get('height')) if n), default=0)
                    fps = round(info.get('fps') or 0)
                    codec = find(PICTURE, info.get('vcodec'))
                    return ext, ' '.join(filter(None, (
                        lines[0] if lines else f'{size}p{fps if fps > 30 else ""}' if size else None,
                        'HDR' if info.get('dynamic_range') not in (None, 'SDR') else None,
                        codec[0] if codec else None,
                    )))
        """.trimIndent() + "\n"
    }
}
