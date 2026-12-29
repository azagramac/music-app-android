package dev.azagra.music.playback

import dev.azagra.music.tools.ArtworkContentProvider
import dev.azagra.music.tools.MusicService
import dev.azagra.music.tools.PlaybackManager
import dev.azagra.music.tools.SettingsManager
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

@OptIn(UnstableApi::class)
class MusicAudioPlayerAdapter(
    private val service: MusicService
) : SimpleBasePlayer(Looper.getMainLooper()) {

    private val mainHandler = Handler(Looper.getMainLooper())
    var currentArtworkData: ByteArray? = null

    private val availableCommands = Player.Commands.Builder()
        .addAll(
            Player.COMMAND_PLAY_PAUSE,
            Player.COMMAND_PREPARE,
            Player.COMMAND_STOP,
            Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_BACK,
            Player.COMMAND_SEEK_FORWARD,
            Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
            Player.COMMAND_GET_TIMELINE,
            Player.COMMAND_GET_METADATA,
            Player.COMMAND_SET_MEDIA_ITEM,
            Player.COMMAND_CHANGE_MEDIA_ITEMS,
            Player.COMMAND_SET_REPEAT_MODE,
            Player.COMMAND_SET_SHUFFLE_MODE,
            Player.COMMAND_SET_SPEED_AND_PITCH,
        )
        .build()

    override fun getState(): State {
        val pm = PlaybackManager.getInstance(service)
        val settings = SettingsManager.getInstance(service)
        val currentSong = service.currentSong() ?: pm.currentSong ?: pm.playbackStateSaver.restore()?.savedSong
        val playWhenReady = service.playWhenReadyState()
        val playbackState = service.sessionPlaybackState(hasSong = currentSong != null)
        val playbackParameters = service.effectivePlaybackParameters()
        val isActivelyAdvancing = playWhenReady && playbackState == Player.STATE_READY

        val playWhenReadyReason = if (service.wasPlayingBeforeLoss) {
            Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS
        } else {
            Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
        }

        val stateBuilder = State.Builder()
            .setAvailableCommands(availableCommands)
            .setPlayWhenReady(playWhenReady, playWhenReadyReason)
            .setPlaybackState(playbackState)
            .setPlaybackParameters(playbackParameters)
            .setSeekBackIncrementMs(SEEK_INCREMENT_MS)
            .setSeekForwardIncrementMs(SEEK_INCREMENT_MS)
            .setRepeatMode(pm.repeatMode)
            .setShuffleModeEnabled(pm.isShuffle)

        if (currentSong != null) {
            ArtworkContentProvider.registerSong(currentSong)
            val artUri = ArtworkContentProvider.uriForSong(currentSong.id)

            val isAndroidAuto = service.isAndroidAutoConnected()
            val qualityBadge = if (isAndroidAuto) {
                MusicService.resolveAndroidAutoQualityBadge(
                    song = currentSong,
                    settings = settings,
                    outputConfig = pm.outputConfiguration,
                    detailed = true,
                )
            } else {
                null
            }
            val displayAlbum = MusicService.formatAndroidAutoAlbumWithBadge(currentSong.album, qualityBadge)
            val displaySubtitle = MusicService.formatAndroidAutoSubtitleWithBadge(currentSong.artist, qualityBadge)

            val metadataBuilder = MediaMetadata.Builder()
                .setTitle(currentSong.title)
                .setDisplayTitle(currentSong.title)
                .setArtist(currentSong.artist)
                .setAlbumArtist(currentSong.albumArtist?.takeIf { it.isNotBlank() } ?: currentSong.artist)
                .setSubtitle(displaySubtitle)
                .setAlbumTitle(displayAlbum)
                .setDescription(displayAlbum)
                .setArtworkUri(artUri)
                .setIsPlayable(true)

            currentArtworkData?.takeIf { it.size <= 384 * 1024 }?.let {
                metadataBuilder.setArtworkData(it, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
            }

            val mediaMetadata = metadataBuilder.build()

            val mediaItem = MediaItem.Builder()
                .setMediaId(currentSong.id.toString())
                .setUri(currentSong.uri)
                .setMediaMetadata(mediaMetadata)
                .build()

            val durationMs = if (currentSong.duration > 0) currentSong.duration else service.duration().toLong()
            val durationUs = (durationMs * 1000L).coerceAtLeast(0L)
            val itemData = MediaItemData.Builder(currentSong.id.toString())
                .setMediaItem(mediaItem)
                .setMediaMetadata(mediaMetadata)
                .setDurationUs(durationUs)
                .setIsSeekable(durationUs > 0)
                .build()

            stateBuilder.setPlaylist(listOf(itemData))
            stateBuilder.setPlaylistMetadata(mediaMetadata)
            stateBuilder.setCurrentMediaItemIndex(0)
            val currentPosMs = service.currentPosition().toLong().coerceAtLeast(0L)
            val positionSupplier = if (isActivelyAdvancing) {
                PositionSupplier.getExtrapolating(currentPosMs, playbackParameters.speed)
            } else {
                PositionSupplier.getConstant(currentPosMs)
            }
            stateBuilder.setContentPositionMs(positionSupplier)
        } else {
            currentArtworkData = null
            stateBuilder.setPlaylist(emptyList())
            stateBuilder.setContentPositionMs(0L)
        }

        return stateBuilder.build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (playWhenReady) {
            service.resume()
        } else {
            service.pause()
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        val pm = PlaybackManager.getInstance(service)
        when (seekCommand) {
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> {
                pm.playNextFromService()
            }
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> {
                pm.playPreviousFromService()
            }
            Player.COMMAND_SEEK_TO_DEFAULT_POSITION -> {
                val targetMs = if (positionMs != C.TIME_UNSET) positionMs else 0L
                service.seekTo(targetMs.coerceAtLeast(0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            }
            Player.COMMAND_SEEK_BACK -> {
                val targetMs = if (positionMs != C.TIME_UNSET) {
                    positionMs
                } else {
                    service.currentPosition().toLong() - SEEK_INCREMENT_MS
                }
                service.seekTo(targetMs.coerceAtLeast(0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            }
            Player.COMMAND_SEEK_FORWARD -> {
                val dur = service.duration().toLong().takeIf { it > 0L } ?: (pm.currentSong?.duration ?: Long.MAX_VALUE)
                val targetMs = if (positionMs != C.TIME_UNSET) {
                    positionMs
                } else {
                    (service.currentPosition().toLong() + SEEK_INCREMENT_MS).coerceAtMost(dur)
                }
                service.seekTo(targetMs.coerceAtLeast(0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            }
            else -> {
                if (positionMs != C.TIME_UNSET) {
                    service.seekTo(positionMs.coerceAtLeast(0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                }
            }
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
        service.setPlaybackParams(playbackParameters.speed, playbackParameters.pitch)
        return Futures.immediateVoidFuture()
    }

    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> {
        val pm = PlaybackManager.getInstance(service)
        pm.repeatMode = repeatMode
        notifyStateChanged()
        return Futures.immediateVoidFuture()
    }

    override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> {
        val pm = PlaybackManager.getInstance(service)
        if (pm.isShuffle != shuffleModeEnabled) {
            pm.toggleShuffle()
            notifyStateChanged()
        }
        return Futures.immediateVoidFuture()
    }

    override fun handlePrepare(): ListenableFuture<*> {
        return Futures.immediateVoidFuture()
    }

    override fun handleSetMediaItems(
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long
    ): ListenableFuture<*> {
        return Futures.immediateVoidFuture()
    }

    override fun handleAddMediaItems(
        index: Int,
        mediaItems: MutableList<MediaItem>
    ): ListenableFuture<*> {
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        service.pause()
        return Futures.immediateVoidFuture()
    }

    fun notifyStateChanged() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            invalidateState()
        } else {
            mainHandler.post { invalidateState() }
        }
    }

    companion object {
        private const val SEEK_INCREMENT_MS = 10_000L
    }
}
