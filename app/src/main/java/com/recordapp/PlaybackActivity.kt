package com.recordapp

import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.recordapp.api.OpenCodeApi
import com.recordapp.databinding.ActivityPlaybackBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class PlaybackActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPlaybackBinding
    private var mediaPlayer: MediaPlayer? = null
    private var isPlaying = false
    private val handler = Handler(Looper.getMainLooper())
    private var filePath: String = ""
    private var currentTranscript: String = ""
    private var speechRecognizer: SpeechRecognizer? = null
    private var totalDuration: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPlaybackBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener { finish() }

        filePath = intent.getStringExtra("recording_file") ?: ""

        if (filePath.isBlank() || !File(filePath).exists()) {
            Toast.makeText(this, R.string.file_not_found, Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val transcriptFile = File(filePath.replace(".m4a", ".txt"))
        currentTranscript = if (transcriptFile.exists()) transcriptFile.readText() else ""

        binding.tvTranscript.text = currentTranscript.ifEmpty { "No transcript yet" }
        binding.waveformView.showStatic(0f)

        binding.btnPlayPause.setOnClickListener { togglePlayPause() }
        binding.btnTranscribe.setOnClickListener { startTranscription() }
        binding.btnEnhanceAI.setOnClickListener { enhanceWithAI() }
        binding.btnSummariseAI.setOnClickListener { summariseWithAI() }
        binding.btnDelete.setOnClickListener { showDeleteDialog() }

        binding.seekBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: android.widget.SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser && mediaPlayer != null) {
                    val pos = (p.toFloat() / sb!!.max.toFloat()) * mediaPlayer!!.duration
                    mediaPlayer!!.seekTo(pos.toInt())
                    binding.tvCurrentTime.text = formatTime(pos.toLong())
                }
            }
            override fun onStartTrackingTouch(_s: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(_s: android.widget.SeekBar?) {}
        })

        setupMediaPlayer()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        mediaPlayer?.apply {
            if (isPlaying) stop()
            release()
        }
        mediaPlayer = null
        speechRecognizer?.destroy()
        speechRecognizer = null
        binding.waveformView.stopAnimating()
    }

    private fun setupMediaPlayer() {
        mediaPlayer = MediaPlayer().apply {
            try {
                setDataSource(filePath)
                prepare()
                totalDuration = duration.toLong()
                binding.tvTotalTime.text = formatTime(totalDuration)
                binding.seekBar.max = 1000
            } catch (_: Exception) {
                Toast.makeText(this@PlaybackActivity, R.string.error_loading_audio, Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    private fun togglePlayPause() {
        val mp = mediaPlayer ?: return
        if (isPlaying) {
            mp.pause()
            binding.btnPlayPause.text = getString(R.string.play)
            binding.btnPlayPause.icon = getDrawable(R.drawable.ic_play)
            binding.waveformView.showStatic(getProgressFraction())
        } else {
            mp.start()
            binding.btnPlayPause.text = getString(R.string.pause)
            binding.btnPlayPause.icon = null
            binding.waveformView.startAnimating()
            updateSeekBar()
        }
        isPlaying = !isPlaying
    }

    private fun updateSeekBar() {
        handler.post(object : Runnable {
            override fun run() {
                if (!isPlaying || mediaPlayer == null) return
                val pos = mediaPlayer!!.currentPosition
                binding.seekBar.progress = ((pos.toFloat() / mediaPlayer!!.duration) * 1000).toInt()
                binding.tvCurrentTime.text = formatTime(pos.toLong())
                binding.waveformView.progress = getProgressFraction()
                binding.waveformView.invalidate()
                if (mediaPlayer!!.isPlaying) {
                    handler.postDelayed(this, 200)
                } else {
                    isPlaying = false
                    binding.btnPlayPause.text = getString(R.string.play)
                    binding.btnPlayPause.icon = getDrawable(R.drawable.ic_play)
                    binding.waveformView.showStatic(1f)
                    binding.seekBar.progress = 1000
                    binding.tvCurrentTime.text = binding.tvTotalTime.text
                }
            }
        })
    }

    private fun getProgressFraction(): Float {
        if (mediaPlayer == null || totalDuration == 0L) return 0f
        return mediaPlayer!!.currentPosition.toFloat() / totalDuration.toFloat()
    }

    private fun startTranscription() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "Speech recognition not available", Toast.LENGTH_LONG).show()
            return
        }

        binding.progressBar.visibility = android.view.View.VISIBLE
        binding.btnTranscribe.isEnabled = false

        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
        }

        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: android.os.Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                if (!matches.isNullOrEmpty()) {
                    currentTranscript = matches[0]
                    binding.tvTranscript.text = currentTranscript
                    saveTranscript(currentTranscript)
                }
                binding.progressBar.visibility = android.view.View.GONE
                binding.btnTranscribe.isEnabled = true
            }

            override fun onError(error: Int) {
                binding.progressBar.visibility = android.view.View.GONE
                binding.btnTranscribe.isEnabled = true
                val msg = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH -> getString(R.string.no_speech_detected)
                    SpeechRecognizer.ERROR_AUDIO -> "Audio error"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recognizer busy"
                    else -> "Transcription error: $error"
                }
                Toast.makeText(this@PlaybackActivity, msg, Toast.LENGTH_LONG).show()
            }
            override fun onReadyForSpeech(_p: android.os.Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(_r: Float) {}
            override fun onBufferReceived(_b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(_p: android.os.Bundle?) {}
            override fun onEvent(_t: Int, _p: android.os.Bundle?) {}
        })

        speechRecognizer?.startListening(intent)
    }

    private fun enhanceWithAI() {
        if (currentTranscript.isBlank()) {
            Toast.makeText(this, R.string.transcribe_first, Toast.LENGTH_SHORT).show()
            return
        }
        val prefs = getSharedPreferences("record_app", Context.MODE_PRIVATE)
        val apiKey = prefs.getString("api_key", "")
        if (apiKey.isNullOrBlank()) {
            Toast.makeText(this, R.string.api_key_required, Toast.LENGTH_LONG).show()
            startActivity(Intent(this, SettingsActivity::class.java))
            return
        }

        binding.progressBar.visibility = android.view.View.VISIBLE
        binding.btnEnhanceAI.isEnabled = false

        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    OpenCodeApi.sendPrompt(
                        apiKey,
                        "Clean up and format this transcript. Fix speech recognition errors based on context. Return only the cleaned transcript:\n\n$currentTranscript"
                    )
                }
                currentTranscript = result
                binding.tvTranscript.text = result
                saveTranscript(result)
                Toast.makeText(this@PlaybackActivity, R.string.ai_enhanced, Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this@PlaybackActivity, getString(R.string.enhance_failed, e.message), Toast.LENGTH_LONG).show()
            } finally {
                binding.progressBar.visibility = android.view.View.GONE
                binding.btnEnhanceAI.isEnabled = true
            }
        }
    }

    private fun summariseWithAI() {
        if (currentTranscript.isBlank()) {
            Toast.makeText(this, R.string.transcribe_first, Toast.LENGTH_SHORT).show()
            return
        }
        val prefs = getSharedPreferences("record_app", Context.MODE_PRIVATE)
        val apiKey = prefs.getString("api_key", "")
        if (apiKey.isNullOrBlank()) {
            Toast.makeText(this, R.string.api_key_required, Toast.LENGTH_LONG).show()
            startActivity(Intent(this, SettingsActivity::class.java))
            return
        }

        binding.progressBar.visibility = android.view.View.VISIBLE
        binding.btnSummariseAI.isEnabled = false

        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    OpenCodeApi.sendPrompt(
                        apiKey,
                        "Summarise this transcript concisely. Capture the key points in a few bullet points or short paragraphs. Return only the summary:\n\n$currentTranscript"
                    )
                }
                currentTranscript = result
                binding.tvTranscript.text = result
                saveTranscript(result)
                Toast.makeText(this@PlaybackActivity, R.string.ai_summarised, Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this@PlaybackActivity, getString(R.string.summary_failed, e.message), Toast.LENGTH_LONG).show()
            } finally {
                binding.progressBar.visibility = android.view.View.GONE
                binding.btnSummariseAI.isEnabled = true
            }
        }
    }

    private fun showDeleteDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.delete)
            .setMessage(R.string.delete_confirm)
            .setPositiveButton(R.string.delete) { _, _ ->
                mediaPlayer?.apply {
                    if (isPlaying) stop()
                    release()
                }
                mediaPlayer = null
                handler.removeCallbacksAndMessages(null)
                File(filePath).delete()
                File(filePath.replace(".m4a", ".txt")).delete()
                Toast.makeText(this, R.string.delete_confirm_toast, Toast.LENGTH_SHORT).show()
                finish()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun saveTranscript(text: String) {
        try {
            File(filePath.replace(".m4a", ".txt")).writeText(text)
        } catch (_: Exception) {}
    }

    private fun formatTime(ms: Long): String {
        val sec = ms / 1000
        return "%02d:%02d".format(sec / 60, sec % 60)
    }
}
