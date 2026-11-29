package com.example.util

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Plays a user-selected device audio Uri on a seamless loop using Android MediaPlayer.
 * Lifecycle operations (data source setup, prepare, pause, resume, stop, release) run off the UI thread.
 */
class CustomAudioPlayer(private val context: Context) {

  private val prepareScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  @OptIn(ExperimentalCoroutinesApi::class)
  private val controlScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
  private val playerLock = Any()

  private var mediaPlayer: MediaPlayer? = null
  private var prepareJob: Job? = null
  private var activeSessionId: Long = 0L

  @Volatile
  var isPlaying: Boolean = false
    private set

  @Volatile
  var isPaused: Boolean = false
    private set

  @Volatile
  var currentUriString: String? = null
    private set

  @Volatile
  var targetVolume: Float = 0.7f
    private set

  fun start(
    uri: Uri,
    volume: Float,
    onError: (String) -> Unit = {}
  ) {
    val clampedVolume = volume.coerceIn(0f, 1f)
    val uriStr = uri.toString()

    synchronized(playerLock) {
      if (currentUriString == uriStr && (mediaPlayer != null || prepareJob?.isActive == true)) {
        targetVolume = clampedVolume
        val mp = mediaPlayer
        val sessionId = activeSessionId
        if (isPlaying) {
          if (mp != null) {
            controlScope.launch {
              synchronized(playerLock) {
                if (activeSessionId == sessionId && isPlaying && mediaPlayer === mp) {
                  try {
                    val vol = targetVolume
                    mp.setVolume(vol, vol)
                  } catch (_: Exception) {
                  }
                }
              }
            }
          }
          return
        }

        // Resume paused playback from where it left off on the same URI
        isPlaying = true
        isPaused = false
        if (mp != null) {
          controlScope.launch {
            synchronized(playerLock) {
              if (activeSessionId == sessionId && isPlaying && mediaPlayer === mp) {
                try {
                  val vol = targetVolume
                  mp.setVolume(vol, vol)
                  if (!mp.isPlaying) {
                    mp.start()
                  }
                } catch (_: Exception) {
                }
              }
            }
          }
        }
        return
      }

      activeSessionId++
      val sessionId = activeSessionId
      targetVolume = clampedVolume
      currentUriString = uriStr
      isPlaying = true
      isPaused = false

      prepareJob?.cancel()
      releasePlayerLocked()

      prepareJob = prepareScope.launch {
        var player: MediaPlayer? = null
        try {
          val mp = MediaPlayer().apply {
            setAudioAttributes(
              AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            )
            setDataSource(context, uri)
            isLooping = true
            setOnErrorListener { _, what, extra ->
              Log.w("CustomAudioPlayer", "MediaPlayer error: what=$what extra=$extra")
              val shouldReport = synchronized(playerLock) {
                if (activeSessionId == sessionId) {
                  this@CustomAudioPlayer.isPlaying = false
                  this@CustomAudioPlayer.isPaused = false
                  this@CustomAudioPlayer.currentUriString = null
                  releasePlayerLocked()
                  true
                } else {
                  false
                }
              }
              if (shouldReport) {
                onError("Unable to play the selected audio file.")
              }
              true
            }
          }
          player = mp
          mp.prepare()

          var shouldKeep = false
          var shouldStart = false
          synchronized(playerLock) {
            if (isActive && activeSessionId == sessionId && (isPlaying || isPaused)) {
              mediaPlayer = mp
              shouldKeep = true
              shouldStart = isPlaying
            }
          }

          if (shouldKeep) {
            if (shouldStart) {
              controlScope.launch {
                synchronized(playerLock) {
                  if (activeSessionId == sessionId && isPlaying && mediaPlayer === mp) {
                    try {
                      val vol = targetVolume
                      mp.setVolume(vol, vol)
                      if (!mp.isPlaying) {
                        mp.start()
                      }
                    } catch (_: Exception) {
                    }
                  }
                }
              }
            }
          } else {
            controlScope.launch {
              safeRelease(mp)
            }
          }
        } catch (e: Exception) {
          Log.w("CustomAudioPlayer", "Failed to start custom audio: ${e.message}")
          val p = player
          if (p != null) {
            controlScope.launch {
              safeRelease(p)
            }
          }
          val shouldReport = synchronized(playerLock) {
            if (activeSessionId == sessionId) {
              isPlaying = false
              isPaused = false
              currentUriString = null
              mediaPlayer = null
              true
            } else {
              false
            }
          }
          if (shouldReport) {
            onError("Could not open the selected audio file.")
          }
        }
      }
    }
  }

  fun pause() {
    val mp: MediaPlayer?
    val sessionId: Long
    synchronized(playerLock) {
      if (!isPlaying) return
      isPlaying = false
      isPaused = true
      mp = mediaPlayer
      sessionId = activeSessionId
    }
    if (mp != null) {
      controlScope.launch {
        synchronized(playerLock) {
          if (activeSessionId == sessionId && !isPlaying && isPaused && mediaPlayer === mp) {
            try {
              if (mp.isPlaying) {
                mp.pause()
              }
            } catch (_: Exception) {
            }
          }
        }
      }
    }
  }

  fun updateVolume(newVolume: Float) {
    val clamped = newVolume.coerceIn(0f, 1f)
    val mp: MediaPlayer?
    val sessionId: Long
    synchronized(playerLock) {
      targetVolume = clamped
      mp = mediaPlayer
      sessionId = activeSessionId
    }
    if (mp != null) {
      controlScope.launch {
        synchronized(playerLock) {
          if (activeSessionId == sessionId && mediaPlayer === mp) {
            try {
              mp.setVolume(clamped, clamped)
            } catch (_: Exception) {
            }
          }
        }
      }
    }
  }

  fun stop() {
    val jobToCancel: Job?
    val playerToRelease: MediaPlayer?
    synchronized(playerLock) {
      if (!isPlaying && !isPaused && mediaPlayer == null && prepareJob == null && currentUriString == null) return
      activeSessionId++
      isPlaying = false
      isPaused = false
      currentUriString = null
      jobToCancel = prepareJob
      prepareJob = null
      playerToRelease = mediaPlayer
      mediaPlayer = null
    }
    jobToCancel?.cancel()
    if (playerToRelease != null) {
      controlScope.launch {
        safeRelease(playerToRelease)
      }
    }
  }

  fun release() {
    stop()
  }

  private fun releasePlayerLocked() {
    val old = mediaPlayer
    mediaPlayer = null
    if (old != null) {
      controlScope.launch {
        safeRelease(old)
      }
    }
  }

  private fun safeRelease(mp: MediaPlayer?) {
    if (mp == null) return
    try {
      if (mp.isPlaying) {
        mp.stop()
      }
    } catch (_: Exception) {
    }
    try {
      mp.reset()
    } catch (_: Exception) {
    }
    try {
      mp.release()
    } catch (_: Exception) {
    }
  }
}
