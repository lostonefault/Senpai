package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.ChatMessageEntity
import com.example.data.ChatSessionEntity
import com.example.data.SenpaiAiRepository
import com.google.firebase.ai.type.content
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface AiState {
    data object Idle : AiState
    data object Listening : AiState
    data object Thinking : AiState
    data class Speaking(val text: String) : AiState
    data class Error(val message: String) : AiState
}

class SenpaiViewModel(application: Application) : AndroidViewModel(application) {
    private val database = AppDatabase.getDatabase(application)
    private val chatDao = database.chatDao()
    private val aiRepository = SenpaiAiRepository()

    val sessions = chatDao.getAllSessions().stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    private val _currentSessionId = MutableStateFlow<String>(UUID.randomUUID().toString())
    val currentSessionId: StateFlow<String> = _currentSessionId.asStateFlow()

    private val _aiState = MutableStateFlow<AiState>(AiState.Idle)
    val aiState: StateFlow<AiState> = _aiState.asStateFlow()

    private val _personaMode = MutableStateFlow("Analytical & Strategic")
    val personaMode: StateFlow<String> = _personaMode.asStateFlow()

    fun setPersonaMode(mode: String) {
        _personaMode.value = mode
    }

    fun startNewSession() {
        _currentSessionId.value = UUID.randomUUID().toString()
        _aiState.value = AiState.Idle
    }

    fun selectSession(sessionId: String) {
        _currentSessionId.value = sessionId
        _aiState.value = AiState.Idle
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            chatDao.deleteMessagesForSession(sessionId)
            chatDao.deleteSession(sessionId)
            if (_currentSessionId.value == sessionId) {
                startNewSession()
            }
        }
    }

    fun sendMessage(prompt: String, messageHistoryList: List<ChatMessageEntity>) {
        if (prompt.isBlank()) return

        viewModelScope.launch {
            val sessionId = _currentSessionId.value
            val userTimestamp = System.currentTimeMillis()

            // If session doesn't exist in sessions yet, insert it
            val currentSessions = sessions.value
            if (currentSessions.none { it.sessionId == sessionId }) {
                val title = if (prompt.length > 25) prompt.take(22) + "..." else prompt
                chatDao.insertSession(ChatSessionEntity(sessionId, title, userTimestamp))
            }

            // Save user message
            chatDao.insertMessage(
                ChatMessageEntity(
                    sessionId = sessionId,
                    sender = "user",
                    text = prompt,
                    timestamp = userTimestamp
                )
            )

            _aiState.value = AiState.Thinking

            try {
                // Build history for Firebase AI
                val aiHistory = messageHistoryList.map { msg ->
                    content(if (msg.sender == "user") "user" else "model") {
                        text(msg.text)
                    }
                }

                val fullReply = aiRepository.getSenpaiResponse(aiHistory, prompt) { partial ->
                    _aiState.value = AiState.Speaking(partial)
                }

                // Save senpai reply
                chatDao.insertMessage(
                    ChatMessageEntity(
                        sessionId = sessionId,
                        sender = "senpai",
                        text = fullReply,
                        timestamp = System.currentTimeMillis()
                    )
                )

                _aiState.value = AiState.Speaking(fullReply)
            } catch (e: Exception) {
                val errorMsg = e.localizedMessage ?: "Neural transmission error occurred."
                _aiState.value = AiState.Error(errorMsg)
                chatDao.insertMessage(
                    ChatMessageEntity(
                        sessionId = sessionId,
                        sender = "senpai",
                        text = "[Error: $errorMsg]",
                        timestamp = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    fun setListeningState(listening: Boolean) {
        _aiState.value = if (listening) AiState.Listening else AiState.Idle
    }
}
