package com.xplovoice.app.ui.learn

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.google.android.material.tabs.TabLayoutMediator
import com.xplovoice.app.databinding.FragmentLearnBinding
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class LearnFragment : Fragment() {

    private var _binding: FragmentLearnBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        _binding = FragmentLearnBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.vpLearn.adapter = LearnPagerAdapter(this)
        TabLayoutMediator(binding.tabLearn, binding.vpLearn) { tab, pos ->
            tab.text = when (pos) {
                0 -> "Memory"
                1 -> "Corrections"
                else -> "Log"
            }
        }.attach()
        binding.vpLearn.setCurrentItem(
            (arguments?.getInt(ARG_INITIAL_TAB, 0) ?: 0).coerceIn(0, 2),
            false
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    class LearnPagerAdapter(fragment: Fragment) : FragmentStateAdapter(fragment) {
        override fun getItemCount() = 3
        override fun createFragment(pos: Int): Fragment = when (pos) {
            0 -> MemoriesPageFragment()
            1 -> CorrectionsPageFragment()
            else -> ImprovementLogPageFragment()
        }
    }

    companion object {
        const val ARG_INITIAL_TAB = "initial_tab"
    }
}

