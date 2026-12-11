package com.xplovoice.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xplovoice.app.data.repository.MemoryRepository
import com.xplovoice.app.model.MemoryItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LearnViewModel @Inject constructor(
    private val memoryRepo: MemoryRepository
) : ViewModel() {

    val memories = memoryRepo.getAllMemories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val corrections = memoryRepo.getCorrections()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val improvementLog = memoryRepo.getImprovementLog()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun deleteMemory(item: MemoryItem) {
        viewModelScope.launch { memoryRepo.deleteMemory(item) }
    }

    suspend fun saveMemory(key: String, value: String) = memoryRepo.remember(key, value)

    suspend fun saveCorrection(incorrect: String, correct: String) =
        memoryRepo.storeCorrection(incorrect, correct)
}

