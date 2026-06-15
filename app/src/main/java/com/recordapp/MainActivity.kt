package com.recordapp

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.recordapp.data.Recording
import com.recordapp.data.RecordingsAdapter
import com.recordapp.databinding.ActivityMainBinding
import com.recordapp.service.RecordingService
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val recordings = mutableListOf<Recording>()
    private val adapter = RecordingsAdapter(
        onClick = { openPlayback(it) },
        onLongClick = { showDeleteDialog(it) }
    )
    private var isRecording = false
    private var currentRecordingPath: String? = null
    private var recordingStartTime: Long = 0L
    private val timerHandler = Handler(Looper.getMainLooper())
    private var pulseAnimator: ObjectAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.action_settings) {
                startActivity(Intent(this, SettingsActivity::class.java))
                true
            } else false
        }

        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter

        binding.fabRecord.setOnClickListener {
            if (isRecording) {
                stopRecording()
            } else {
                requestPermissionsAndStart()
            }
        }

        refreshList()
    }

    override fun onResume() {
        super.onResume()
        refreshList()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        refreshList()
    }

    private fun requestPermissionsAndStart() {
        val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val needed = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (needed.isEmpty()) {
            startRecording()
        } else {
            ActivityCompat.requestPermissions(this, needed.toTypedArray(), REQ_PERMISSIONS)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_PERMISSIONS) {
            if (grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
                startRecording()
            } else {
                Toast.makeText(this, "Permissions required for recording", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun startRecording() {
        val dir = File(filesDir, "recordings")
        dir.mkdirs()
        val dateStr = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "recording_$dateStr.m4a"
        val filePath = File(dir, fileName).absolutePath
        currentRecordingPath = filePath

        val intent = Intent(this, RecordingService::class.java).apply {
            action = RecordingService.ACTION_START
            putExtra(RecordingService.EXTRA_FILE_PATH, filePath)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }

        isRecording = true
        recordingStartTime = System.currentTimeMillis()
        showRecordingBanner()
        startPulseAnimation()
        updateFabState()
    }

    private fun stopRecording() {
        startService(Intent(this, RecordingService::class.java).apply {
            action = RecordingService.ACTION_STOP
        })
        isRecording = false
        hideRecordingBanner()
        stopPulseAnimation()
        updateFabState()

        val path = currentRecordingPath
        if (path != null) {
            val file = File(path)
            if (file.exists()) {
                val duration = getAudioDuration(path)
                val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
                recordings.add(0, Recording(
                    id = System.currentTimeMillis(),
                    fileName = file.name,
                    filePath = path,
                    duration = duration,
                    dateTime = dateStr,
                    dateTimeMillis = System.currentTimeMillis()
                ))
                adapter.submitList(recordings.toList())
                updateEmptyView()
                Toast.makeText(this, R.string.recording_saved, Toast.LENGTH_SHORT).show()
            }
        }
        currentRecordingPath = null
    }

    private fun showRecordingBanner() {
        binding.recordingBanner.visibility = View.VISIBLE
        binding.recordingDot.alpha = 1f
        binding.recordingDot.animate().alpha(0.2f).setDuration(600)
            .withEndAction {
                binding.recordingDot.animate().alpha(1f).setDuration(600)
                    .withEndAction { /* loop handled by timer */ }
            }
        timerHandler.post(object : Runnable {
            override fun run() {
                if (!isRecording) return
                val elapsed = System.currentTimeMillis() - recordingStartTime
                val sec = elapsed / 1000
                val min = sec / 60
                val s = sec % 60
                binding.tvRecordingTimer.text = "%02d:%02d".format(min, s)
                // blink dot
                binding.recordingDot.animate().alpha(0.2f).setDuration(600)
                    .withEndAction {
                        binding.recordingDot.animate().alpha(1f).setDuration(600).start()
                    }
                timerHandler.postDelayed(this, 1200)
            }
        })
    }

    private fun hideRecordingBanner() {
        binding.recordingBanner.visibility = View.GONE
        timerHandler.removeCallbacksAndMessages(null)
    }

    private fun startPulseAnimation() {
        pulseAnimator = ObjectAnimator.ofPropertyValuesHolder(
            binding.fabRecord,
            PropertyValuesHolder.ofFloat("scaleX", 1f, 1.15f),
            PropertyValuesHolder.ofFloat("scaleY", 1f, 1.15f)
        ).apply {
            duration = 600
            interpolator = AccelerateDecelerateInterpolator()
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            start()
        }
    }

    private fun stopPulseAnimation() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        binding.fabRecord.scaleX = 1f
        binding.fabRecord.scaleY = 1f
    }

    private fun updateFabState() {
        if (isRecording) {
            binding.fabRecord.setImageResource(R.drawable.ic_stop)
        } else {
            binding.fabRecord.setImageResource(R.drawable.ic_record)
        }
    }

    private fun getAudioDuration(filePath: String): Long {
        return try {
            val mp = MediaPlayer().apply {
                setDataSource(filePath)
                prepare()
            }
            val dur = mp.duration.toLong()
            mp.release()
            dur
        } catch (_: Exception) { 0L }
    }

    private fun refreshList() {
        recordings.clear()
        val dir = File(filesDir, "recordings")
        if (dir.exists()) {
            dir.listFiles()?.sortedByDescending { it.lastModified() }?.forEach { file ->
                val date = Date(file.lastModified())
                val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(date)
                recordings.add(Recording(
                    id = file.lastModified(),
                    fileName = file.name,
                    filePath = file.absolutePath,
                    duration = getAudioDuration(file.absolutePath),
                    dateTime = dateStr,
                    dateTimeMillis = file.lastModified()
                ))
            }
        }
        adapter.submitList(recordings.toList())
        updateEmptyView()
    }

    private fun updateEmptyView() {
        binding.emptyView.visibility = if (recordings.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun openPlayback(recording: Recording) {
        startActivity(Intent(this, PlaybackActivity::class.java).apply {
            putExtra("recording_file", recording.filePath)
            putExtra("recording_name", recording.fileName)
        })
    }

    private fun showDeleteDialog(recording: Recording) {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog)
            .setTitle(R.string.delete)
            .setMessage(R.string.delete_confirm)
            .setPositiveButton(R.string.delete) { _, _ ->
                File(recording.filePath).delete()
                File(recording.filePath.replace(".m4a", ".txt")).delete()
                Toast.makeText(this, R.string.delete_confirm_toast, Toast.LENGTH_SHORT).show()
                refreshList()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    companion object {
        private const val REQ_PERMISSIONS = 100
    }
}
