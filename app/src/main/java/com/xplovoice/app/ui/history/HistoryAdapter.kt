package com.xplovoice.app.ui.history

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.xplovoice.app.databinding.ItemHistoryBinding
import com.xplovoice.app.model.CallRecord
import java.text.SimpleDateFormat
import java.util.*

class HistoryAdapter(
    private val onViewTranscript: (CallRecord) -> Unit
) : ListAdapter<CallRecord, HistoryAdapter.VH>(Differ()) {

    private val fmt = SimpleDateFormat("dd MMM HH:mm", Locale.getDefault())

    inner class VH(val binding: ItemHistoryBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = VH(
        ItemHistoryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: VH, pos: Int) {
        val item = getItem(pos)
        holder.binding.tvHistName.text    = item.contactName
        holder.binding.tvHistOutcome.text = item.outcome
        holder.binding.tvHistTime.text    = fmt.format(Date(item.startTimeMs))
        holder.binding.btnHistTranscript.setOnClickListener { onViewTranscript(item) }
    }

    class Differ : DiffUtil.ItemCallback<CallRecord>() {
        override fun areItemsTheSame(a: CallRecord, b: CallRecord) = a.id == b.id
        override fun areContentsTheSame(a: CallRecord, b: CallRecord) = a == b
    }
}
