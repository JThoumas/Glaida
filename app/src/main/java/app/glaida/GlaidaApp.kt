package app.glaida

import android.app.Application
import android.content.res.Configuration
import android.util.Log
import app.glaida.data.AppLanguage
import app.glaida.data.P
import app.glaida.data.SettingsRepository
import app.glaida.data.UiText
import app.glaida.data.db.AppDatabase
import app.glaida.data.uiText
import app.glaida.download.DownloadManager
import app.glaida.download.Notifications
import app.glaida.download.configureOpenSsl
import app.glaida.update.AppUpdater
import app.glaida.update.EngineNotReadyException
import app.glaida.update.YtDlpEngine
import app.glaida.update.YtDlpUpdater
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class GlaidaApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var settings: SettingsRepository; private set
    lateinit var db: AppDatabase; private set
    lateinit var downloads: DownloadManager; private set
    lateinit var updater: AppUpdater; private set

    /** Becomes true once yt-dlp, ffmpeg and aria2c have been unpacked. */
    val ready = MutableStateFlow(false)
    val initError = MutableStateFlow<UiText?>(null)

    /** The paths of files that were just deleted, for the play queue and the lists that show them. */
    val deletedFiles = MutableSharedFlow<Set<String>>()

    /** The old and new paths of files that were just moved. Empty after a copy, when only the lists have to look again. */
    val movedFiles = MutableSharedFlow<Map<String, String>>()

    /** The paths of files that just got other tags or another cover. */
    val changedFiles = MutableSharedFlow<Set<String>>()

    override fun onCreate() {
        super.onCreate()
        AppLanguage.update(this)
        settings = SettingsRepository(this)
        db = AppDatabase.create(this)
        downloads = DownloadManager(this, settings, db)
        updater = AppUpdater(this, settings, appScope).also { it.deleteOld() }
        Notifications.createChannels(this)

        appScope.launch(Dispatchers.IO) {
            runCatching {
                YoutubeDL.getInstance().init(this@GlaidaApp)
                // Only some sites need it, so the engine starts without it too.
                runCatching { configureOpenSsl(this@GlaidaApp) }.onFailure { Log.w("GlaidaApp", "OpenSSL stays as it is", it) }
                FFmpeg.getInstance().init(this@GlaidaApp)
                Aria2c.getInstance().init(this@GlaidaApp)
            }.onSuccess {
                ready.value = true
                // A download can start meanwhile. Without this it only takes longer.
                runCatching { YtDlpEngine.precompile(this@GlaidaApp) }.onFailure { Log.w("GlaidaApp", "yt-dlp stays as it is", it) }
            }.onFailure { initError.value = it.uiText ?: UiText(R.string.engine_failed) }
        }

        appScope.launch {
            settings.flow
                .map { it[P.ytdlpAutoUpdate] to it[P.ytdlpInterval] }
                .distinctUntilChanged()
                .collect { (on, interval) -> YtDlpUpdater.schedule(this@GlaidaApp, on, interval) }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        AppLanguage.update(this)
        languageChanged()
    }

    /** Texts that Android keeps: the names of the notification channels in its settings, and the notification of running downloads. */
    fun languageChanged() {
        Notifications.createChannels(this)
        if (Notifications.isRunningShown(this)) Notifications.updateProgress(this, downloads)
    }

    suspend fun awaitReady() {
        ready.first { it || initError.value != null }
        initError.value?.let { throw EngineNotReadyException(it) }
    }
}
