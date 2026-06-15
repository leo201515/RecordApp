package com.recordapp.data

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.recordapp.databinding.ItemRecordingBinding

class RecordingsAdapter(
    private val onClick: (Recording) -> Unit,
    private val onLongClick: (Recording) -> Unit
) : ListAdapter<Recording, RecordingsAdapter.ViewHolder>(DiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemRecordingBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(
        private val binding: ItemRecordingBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(recording: Recording) {
            binding.tvFileName.text = recording.fileName
            binding.tvDateTime.text = recording.dateTime
            binding.tvDuration.text = formatDuration(recording.duration)
            binding.root.setOnClickListener { onClick(recording) }
            binding.root.setOnLongClickListener {
                onLongClick(recording)
                true
            }
        }
    }

    private fun formatDuration(millis: Long): String {
        val sec = millis / 1000
        val min = sec / 60
        val s = sec % 60
        return "%02d:%02d".format(min, s)
    }

    class DiffCallback : DiffUtil.ItemCallback<Recording>() {
        override fun areItemsTheSame(old: Recording, new: Recording) = old.id == new.id
        override fun areContentsTheSame(old: Recording, new: Recording) = old == new
    }
}
