package com.xplovoice.app.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.FragmentManager
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.xplovoice.app.R
import com.xplovoice.app.databinding.BottomSheetConfirmBinding

class ConfirmBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetConfirmBinding? = null
    private val binding get() = _binding!!

    override fun getTheme(): Int = R.style.Theme_XploVoice_BottomSheet

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        _binding = BottomSheetConfirmBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.tvConfirmTitle.text = arguments?.getString(ARG_TITLE) ?: ""
        binding.tvConfirmBody.text  = arguments?.getString(ARG_BODY)  ?: ""

        // Set icon based on action type
        val iconRes = when (arguments?.getString(ARG_ICON)) {
            "schedule" -> R.drawable.ic_schedule
            "search"   -> R.drawable.ic_learn   // reuse book icon for search
            "open"     -> R.drawable.ic_home
            "remind"   -> R.drawable.ic_schedule
            "remember" -> R.drawable.ic_learn
            else       -> R.drawable.ic_call
        }
        binding.ivConfirmIcon.setImageResource(iconRes)

        binding.btnConfirmYes.setOnClickListener {
            parentFragmentManager.setFragmentResult(RESULT_KEY, Bundle().apply {
                putBoolean(RESULT_CONFIRMED, true)
            })
            dismiss()
        }
        binding.btnConfirmCancel.setOnClickListener {
            parentFragmentManager.setFragmentResult(RESULT_KEY, Bundle().apply {
                putBoolean(RESULT_CONFIRMED, false)
            })
            dismiss()
        }
    }

    override fun onCancel(dialog: android.content.DialogInterface) {
        super.onCancel(dialog)
        parentFragmentManager.setFragmentResult(RESULT_KEY, Bundle().apply {
            putBoolean(RESULT_CONFIRMED, false)
        })
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val TAG       = "ConfirmBottomSheet"
        private const val ARG_TITLE = "title"
        private const val ARG_BODY  = "body"
        private const val ARG_ICON  = "icon"
        const val RESULT_KEY = "xplovoice_confirmation"
        const val RESULT_CONFIRMED = "confirmed"

        fun show(
            fragmentManager: FragmentManager,
            title: String,
            body: String,
            icon: String = "call",
        ) {
            // Don't show if already showing
            if (fragmentManager.findFragmentByTag(TAG) != null) return

            val sheet = ConfirmBottomSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_TITLE, title)
                    putString(ARG_BODY, body)
                    putString(ARG_ICON, icon)
                }
            }
            sheet.show(fragmentManager, TAG)
        }
    }
}

