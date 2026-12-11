package com.xplovoice.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xplovoice.app.data.local.SkillDao
import com.xplovoice.app.data.repository.MemoryRepository
import com.xplovoice.app.model.MemoryItem
import com.xplovoice.app.model.Skill
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LearnViewModel @Inject constructor(
    private val skillDao: SkillDao,
    private val memoryRepo: MemoryRepository
) : ViewModel() {

    val skills = skillDao.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val corrections = memoryRepo.getCorrections()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val improvementLog = memoryRepo.getImprovementLog()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun deleteSkill(skill: Skill) {
        viewModelScope.launch { skillDao.delete(skill) }
    }

    fun deleteMemory(item: MemoryItem) {
        viewModelScope.launch { memoryRepo.deleteMemory(item) }
    }
}
