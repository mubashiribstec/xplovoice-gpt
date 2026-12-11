package com.xplovoice.app.ui.learn

import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.xplovoice.app.databinding.FragmentLearnListBinding
import com.xplovoice.app.databinding.ItemLearnEntryBinding
import com.xplovoice.app.model.ImprovementLog
import com.xplovoice.app.model.MemoryItem
import com.xplovoice.app.viewmodel.LearnViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MemoriesPageFragment : Fragment() {
    private var _binding: FragmentLearnListBinding? = null
    private val binding get() = _binding!!
    private val viewModel: LearnViewModel by viewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        _binding = FragmentLearnListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.btnAddEntry.text = "Add memory"
        binding.tvGuidance.text = "Saved on this phone. Memories are not added to AI requests."
        val adapter = LearnEntryAdapter<MemoryItem>(
            itemId = { it.id },
            itemText = { "${it.key.removePrefix("fact:").replaceFirstChar(Char::uppercase)}\n${it.value}" },
            onDelete = { item ->
                confirmDelete(item.value) { viewModel.deleteMemory(item) }
            }
        )
        binding.rvEntries.layoutManager = LinearLayoutManager(requireContext())
        binding.rvEntries.adapter = adapter
        binding.btnAddEntry.setOnClickListener { showInputDialog("Add a memory", "Memory name", "What should I remember?") { name, value -> viewModel.saveMemory(name, value) } }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.memories.collect { entries ->
                    adapter.submitList(entries)
                    binding.tvEmpty.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
                    binding.tvEmpty.text = "No memories yet. Add a preference or say, “Remember that …”"
                }
            }
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}

@AndroidEntryPoint
class CorrectionsPageFragment : Fragment() {
    private var _binding: FragmentLearnListBinding? = null
    private val binding get() = _binding!!
    private val viewModel: LearnViewModel by viewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        _binding = FragmentLearnListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.btnAddEntry.text = "Add correction"
        binding.tvGuidance.text = "Exact phrases are corrected on this phone before a command is sent for understanding."
        val adapter = LearnEntryAdapter<MemoryItem>(
            itemId = { it.id },
            itemText = { "${it.key.removePrefix("correction:")}\n→ ${it.value}" },
            onDelete = { item ->
                confirmDelete("${item.key.removePrefix("correction:")} → ${item.value}") {
                    viewModel.deleteMemory(item)
                }
            }
        )
        binding.rvEntries.layoutManager = LinearLayoutManager(requireContext())
        binding.rvEntries.adapter = adapter
        binding.btnAddEntry.setOnClickListener {
            showInputDialog("Add a correction", "Phrase XploVoice hears", "What you meant instead") { incorrect, correct ->
                viewModel.saveCorrection(incorrect, correct)
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.corrections.collect { entries ->
                    adapter.submitList(entries)
                    binding.tvEmpty.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
                    binding.tvEmpty.text = "No corrections yet. Add one or say, “When I say X, I mean Y.”"
                }
            }
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}

@AndroidEntryPoint
class ImprovementLogPageFragment : Fragment() {
    private var _binding: FragmentLearnListBinding? = null
    private val binding get() = _binding!!
    private val viewModel: LearnViewModel by viewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        _binding = FragmentLearnListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.btnAddEntry.visibility = View.GONE
        binding.tvGuidance.text = "A private on-device log of contact matching issues and corrections."
        val adapter = LearnEntryAdapter<ImprovementLog>(
            itemId = { it.id },
            itemText = { entry ->
                buildString {
                    append(entry.issue.replace('_', ' '))
                    append("\n")
                    append(entry.originalCommand)
                    if (entry.correction.isNotBlank()) {
                        append("\n→ ")
                        append(entry.correction)
                    }
                }
            },
            onDelete = null
        )
        binding.rvEntries.layoutManager = LinearLayoutManager(requireContext())
        binding.rvEntries.adapter = adapter
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.improvementLog.collect { entries ->
                    adapter.submitList(entries)
                    binding.tvEmpty.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
                    binding.tvEmpty.text = "No issues have been logged."
                }
            }
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}

private fun Fragment.showInputDialog(
    title: String,
    firstHint: String,
    secondHint: String,
    save: suspend (String, String) -> Unit
) {
    val container = LinearLayout(requireContext()).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(24), dp(8), dp(24), 0)
    }
    val first = EditText(requireContext()).apply {
        hint = firstHint
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        filters = arrayOf(InputFilter.LengthFilter(120))
        isSingleLine = true
    }
    val second = EditText(requireContext()).apply {
        hint = secondHint
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        filters = arrayOf(InputFilter.LengthFilter(120))
        minLines = 2
    }
    container.addView(first, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)))
    container.addView(second, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(88)))

    val dialog = AlertDialog.Builder(requireContext())
        .setTitle(title)
        .setView(container)
        .setNegativeButton("Cancel", null)
        .setPositiveButton("Save", null)
        .create()
    dialog.setOnShowListener {
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val firstValue = first.text.toString().trim()
            val secondValue = second.text.toString().trim()
            if (firstValue.isBlank()) {
                first.error = "Required"
                return@setOnClickListener
            }
            if (secondValue.isBlank()) {
                second.error = "Required"
                return@setOnClickListener
            }
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    save(firstValue, secondValue)
                    Toast.makeText(requireContext(), "Saved on this phone.", Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: IllegalArgumentException) {
                    second.error = error.message ?: "Please check the value."
                } catch (_: Exception) {
                    Toast.makeText(requireContext(), "Could not save. Please try again.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    dialog.show()
}

private fun Fragment.dp(value: Int): Int =
    (value * resources.displayMetrics.density).toInt()

private fun Fragment.confirmDelete(details: String, delete: () -> Unit) {
    AlertDialog.Builder(requireContext())
        .setTitle("Delete this entry?")
        .setMessage(details)
        .setNegativeButton("Cancel", null)
        .setPositiveButton("Delete") { _, _ -> delete() }
        .show()
}

private class LearnEntryAdapter<T : Any>(
    private val itemId: (T) -> Long,
    private val itemText: (T) -> String,
    private val onDelete: ((T) -> Unit)?
) : ListAdapter<T, LearnEntryAdapter<T>.EntryHolder>(object : DiffUtil.ItemCallback<T>() {
    override fun areItemsTheSame(oldItem: T, newItem: T) = itemId(oldItem) == itemId(newItem)
    override fun areContentsTheSame(oldItem: T, newItem: T) = oldItem == newItem
}) {
    inner class EntryHolder(val binding: ItemLearnEntryBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): EntryHolder = EntryHolder(
        ItemLearnEntryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: EntryHolder, position: Int) {
        val item = getItem(position)
        holder.binding.tvEntry.text = itemText(item)
        holder.binding.btnDelete.visibility = if (onDelete == null) View.GONE else View.VISIBLE
        holder.binding.btnDelete.contentDescription = "Delete entry ${position + 1}"
        holder.binding.btnDelete.setOnClickListener { onDelete?.invoke(item) }
    }
}

