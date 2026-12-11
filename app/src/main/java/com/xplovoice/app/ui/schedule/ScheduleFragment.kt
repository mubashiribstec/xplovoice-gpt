package com.xplovoice.app.ui.schedule

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.xplovoice.app.databinding.FragmentScheduleBinding
import com.xplovoice.app.util.CommandExecutor
import com.xplovoice.app.viewmodel.ScheduleViewModel
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

@AndroidEntryPoint
class ScheduleFragment : Fragment() {

    @Inject lateinit var executor: CommandExecutor

    private var _binding: FragmentScheduleBinding? = null
    private val binding get() = _binding!!
    private val viewModel: ScheduleViewModel by viewModels()
    private lateinit var adapter: ScheduledCallAdapter

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        _binding = FragmentScheduleBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        adapter = ScheduledCallAdapter(
            onCancel = { call -> viewModel.cancelCall(call) },
            onOpenDialer = { call ->
                try {
                    executor.openDialer(call.phoneNumber)
                } catch (_: Exception) {
                    android.widget.Toast.makeText(requireContext(), "Could not open the phone app.", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        )
        binding.rvScheduledCalls.layoutManager = LinearLayoutManager(requireContext())
        binding.rvScheduledCalls.adapter = adapter

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.pendingCalls.collect { calls ->
                    adapter.submitList(calls)
                    binding.tvScheduleEmpty.visibility = if (calls.isEmpty()) View.VISIBLE else View.GONE
                    binding.rvScheduledCalls.visibility = if (calls.isEmpty()) View.GONE else View.VISIBLE
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
