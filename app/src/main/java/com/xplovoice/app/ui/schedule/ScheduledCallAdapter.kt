package com.xplovoice.app.ui.schedule

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.xplovoice.app.databinding.ItemScheduledCallBinding
import com.xplovoice.app.model.ScheduledCall
import java.text.SimpleDateFormat
import java.util.*

class ScheduledCallAdapter(
    private val onCancel: (ScheduledCall) -> Unit,
    private val onOpenDialer: (ScheduledCall) -> Unit
) : ListAdapter<ScheduledCall, ScheduledCallAdapter.VH>(Differ()) {

    private val fmt = SimpleDateFormat("EEE dd MMM 'at' HH:mm", Locale.getDefault())

    inner class VH(val binding: ItemScheduledCallBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = VH(
        ItemScheduledCallBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: VH, pos: Int) {
        val item = getItem(pos)
        holder.binding.tvSchedName.text    = item.contactName
        holder.binding.tvSchedTime.text    = fmt.format(Date(item.scheduledTimeMs))
        holder.binding.tvSchedPurpose.text = when (item.status) {
            "needs_action" -> "Call needs your attention · ${item.purpose}"
            "missed" -> "Missed while the phone was off · ${item.purpose}"
            else -> item.purpose
        }
        holder.binding.btnSchedDial.visibility = if (item.status == "needs_action") {
            android.view.View.VISIBLE
        } else android.view.View.GONE
        holder.binding.btnSchedDial.setOnClickListener { onOpenDialer(item) }
        holder.binding.btnSchedCancel.setOnClickListener { onCancel(item) }
    }

    class Differ : DiffUtil.ItemCallback<ScheduledCall>() {
        override fun areItemsTheSame(a: ScheduledCall, b: ScheduledCall) = a.id == b.id
        override fun areContentsTheSame(a: ScheduledCall, b: ScheduledCall) = a == b
    }
}
