package com.xplovoice.app.ui.learn

import android.os.Bundle
import android.view.*
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.*
import androidx.recyclerview.widget.*
import com.xplovoice.app.R
import com.xplovoice.app.model.Skill
import com.xplovoice.app.viewmodel.LearnViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

@AndroidEntryPoint
class SkillsPageFragment : Fragment() {

    private val viewModel: LearnViewModel by viewModels()

    override fun onCreateView(inflater: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        val rv = RecyclerView(requireContext()).apply {
            layoutManager = LinearLayoutManager(context)
        }
        val adapter = SimpleTextAdapter<Skill>(
            itemText = { "${it.name}\nSay: \"${it.triggerPhrase}\"" },
            onDelete = { viewModel.deleteSkill(it) }
        )
        rv.adapter = adapter
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.skills.collect { adapter.submitList(it) }
            }
        }
        return rv
    }
}

@AndroidEntryPoint
class CorrectionsPageFragment : Fragment() {
    private val viewModel: LearnViewModel by viewModels()
    override fun onCreateView(inflater: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        val rv = RecyclerView(requireContext()).apply {
            layoutManager = LinearLayoutManager(context)
        }
        val adapter = SimpleTextAdapter<com.xplovoice.app.model.MemoryItem>(
            itemText = { "${it.key.removePrefix("correction:")}\n→ ${it.value}" },
            onDelete = { viewModel.deleteMemory(it) }
        )
        rv.adapter = adapter
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.corrections.collect { adapter.submitList(it) }
            }
        }
        return rv
    }
}

@AndroidEntryPoint
class ImprovementLogPageFragment : Fragment() {
    private val viewModel: LearnViewModel by viewModels()
    override fun onCreateView(inflater: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        val rv = RecyclerView(requireContext()).apply {
            layoutManager = LinearLayoutManager(context)
        }
        val adapter = SimpleTextAdapter<com.xplovoice.app.model.ImprovementLog>(
            itemText = { "[${it.issue}] ${it.originalCommand}" + if (it.correction.isNotBlank()) "\n→ ${it.correction}" else "" },
            onDelete = null
        )
        rv.adapter = adapter
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.improvementLog.collect { adapter.submitList(it) }
            }
        }
        return rv
    }
}

/** Generic simple-text list with optional delete */
class SimpleTextAdapter<T : Any>(
    private val itemText: (T) -> String,
    private val onDelete: ((T) -> Unit)?
) : ListAdapter<T, SimpleTextAdapter<T>.VH>(object : DiffUtil.ItemCallback<T>() {
    override fun areItemsTheSame(a: T, b: T) = a === b
    override fun areContentsTheSame(a: T, b: T) = a == b
}) {
    inner class VH(val tv: TextView) : RecyclerView.ViewHolder(tv)
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(TextView(parent.context).apply {
            setPadding(32, 24, 32, 24)
            textSize = 14f
        })
    override fun onBindViewHolder(holder: VH, pos: Int) {
        val item = getItem(pos)
        holder.tv.text = itemText(item)
        if (onDelete != null) {
            holder.tv.setOnLongClickListener {
                onDelete.invoke(item)
                true
            }
        }
    }
}
