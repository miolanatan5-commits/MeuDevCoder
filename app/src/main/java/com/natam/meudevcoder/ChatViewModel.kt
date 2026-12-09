// MeuDevCoder - assistente de programação offline no celular
// Copyright (C) 2026 Natan
//
// This program is free software: you can redistribute it and/or modify
// it under the terms of the GNU General Public License as published by
// the Free Software Foundation, either version 3 of the License, or
// (at your option) any later version.
//
// This program is distributed in the hope that it will be useful,
// but WITHOUT ANY WARRANTY; without even the implied warranty of
// MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
// GNU General Public License for more details.
//
// You should have received a copy of the GNU General Public License
// along with this program.  If not, see <https://www.gnu.org/licenses/>.
//
// SPDX-License-Identifier: GPL-3.0-or-later

package com.natam.meudevcoder

import android.content.Context
import android.net.Uri
import android.speech.tts.TextToSpeech
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

data class ChatMessage(val role: String, val text: String)

data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val status: String = "",
    val isLoadingModel: Boolean = false,
    val loadProgress: Float = 0f,
    val isGenerating: Boolean = false,
    val tokensPerSec: Double = 0.0,
    val modelReady: Boolean = false,
    val modelFileName: String? = null,
    val modelFileSizeMb: Long = 0,
    val temperature: Float = 0.2f,
    val maxTokens: Int = 300,
    val showSettings: Boolean = false
)

class ChatViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private val engine = LlamaEngine()
    private var tts: TextToSpeech? = null
    private var modelFile: File? = null

    companion object {
        const val SYSTEM_PROMPT =
            "Você é um assistente especialista em programação. " +
                "Responda com código correto e explicações curtas."
        const val MODEL_FILE_NAME = "MeuDevCoder_0.5B-Q4_K_M.gguf"
        private const val PREFS = "meudevcoder"
        private const val KEY_MODEL_PATH = "model_path"
        private const val KEY_TEMPERATURE = "temperature"
        private const val KEY_MAX_TOKENS = "max_tokens"
    }

    init {
        engine.listener = object : LlamaEngine.Listener {
            override fun onToken(piece: String) {
                _uiState.update { state ->
                    val msgs = state.messages.toMutableList()
                    val last = msgs.lastOrNull()
                    if (last != null && last.role == "assistant") {
                        msgs[msgs.lastIndex] = last.copy(text = last.text + piece)
                    }
                    state.copy(messages = msgs)
                }
            }

            override fun onFinished(tokenCount: Int, seconds: Double) {
                val tps = if (seconds > 0) tokenCount / seconds else 0.0
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        tokensPerSec = tps,
                        status = "Resposta pronta. $tokenCount tokens em " +
                            "%.1f".format(seconds) + " segundos " +
                            "(${tps.toInt()} tokens por segundo)."
                    )
                }
            }

            override fun onError(message: String) {
                _uiState.update { it.copy(isGenerating = false, status = "Erro: $message") }
            }

            override fun onLoadProgress(progress: Float) {
                _uiState.update { it.copy(loadProgress = progress) }
            }

            override fun onLoadFinished(success: Boolean, message: String) {
                _uiState.update {
                    it.copy(
                        isLoadingModel = false,
                        modelReady = success,
                        status = if (success) {
                            "Modelo carregado. Pode perguntar."
                        } else {
                            "Falha ao carregar o modelo: $message"
                        }
                    )
                }
            }
        }
    }

    /** Restore saved settings and model path (if the .gguf is still there). */
    fun restore(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val temp = prefs.getFloat(KEY_TEMPERATURE, 0.2f)
        val maxTok = prefs.getInt(KEY_MAX_TOKENS, 300)
        _uiState.update { it.copy(temperature = temp, maxTokens = maxTok) }
        val savedPath = prefs.getString(KEY_MODEL_PATH, null)
        if (savedPath != null) {
            val f = File(savedPath)
            if (f.exists() && f.length() > 0) {
                modelFile = f
                _uiState.update {
                    it.copy(
                        modelFileName = f.name,
                        modelFileSizeMb = f.length() / (1024 * 1024),
                        status = "Modelo encontrado: ${f.name}. Toque em Carregar modelo."
                    )
                }
            }
        }
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale("pt", "BR")
            }
        }
    }

    fun setTemperature(value: Float, context: Context) {
        _uiState.update { it.copy(temperature = value) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat(KEY_TEMPERATURE, value).apply()
    }

    fun setMaxTokens(value: Int, context: Context) {
        _uiState.update { it.copy(maxTokens = value) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_MAX_TOKENS, value).apply()
    }

    fun toggleSettings() {
        _uiState.update { it.copy(showSettings = !it.showSettings) }
    }

    /** Copy the .gguf picked with the system file picker into internal storage. */
    fun importModelFile(context: Context, uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(status = "Copiando o arquivo do modelo para o aplicativo...") }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val dest = File(context.filesDir, MODEL_FILE_NAME)
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(dest).use { output ->
                            input.copyTo(output)
                        }
                    } ?: error("Não foi possível abrir o arquivo escolhido.")
                    dest
                }
            }
            result.onSuccess { file ->
                modelFile = file
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(KEY_MODEL_PATH, file.absolutePath).apply()
                _uiState.update {
                    it.copy(
                        modelFileName = file.name,
                        modelFileSizeMb = file.length() / (1024 * 1024),
                        status = "Modelo copiado (${file.length() / (1024 * 1024)} MB). " +
                            "Toque em Carregar modelo."
                    )
                }
            }.onFailure { e ->
                _uiState.update { it.copy(status = "Falha ao copiar o modelo: ${e.message}") }
            }
        }
    }

    fun loadModel() {
        val file = modelFile ?: run {
            _uiState.update { it.copy(status = "Escolha primeiro o arquivo do modelo (.gguf).") }
            return
        }
        if (engine.isLoaded()) {
            _uiState.update { it.copy(modelReady = true, status = "Modelo já carregado.") }
            return
        }
        _uiState.update { it.copy(isLoadingModel = true, loadProgress = 0f, status = "Carregando modelo...") }
        viewModelScope.launch(Dispatchers.Default) {
            engine.loadModel(file.absolutePath, nCtx = 2048, nThreads = 4)
        }
    }

    fun sendMessage(text: String) {
        val question = text.trim()
        if (question.isEmpty()) return
        val state = _uiState.value
        if (!state.modelReady) {
            _uiState.update { it.copy(status = "Carregue o modelo antes de perguntar.") }
            return
        }
        if (state.isGenerating) return

        val history = state.messages + ChatMessage("user", question)
        _uiState.update {
            it.copy(
                messages = history + ChatMessage("assistant", ""),
                isGenerating = true,
                tokensPerSec = 0.0,
                status = "Gerando resposta..."
            )
        }

        // Full history goes to the model, with the system prompt first.
        val roles = ArrayList<String>()
        val contents = ArrayList<String>()
        roles.add("system"); contents.add(SYSTEM_PROMPT)
        for (msg in history) {
            roles.add(msg.role)
            contents.add(msg.text)
        }
        // Drop empty trailing assistant placeholder (it is filled by streaming).
        val temp = _uiState.value.temperature
        val maxTok = _uiState.value.maxTokens
        viewModelScope.launch(Dispatchers.Default) {
            engine.generate(roles.toTypedArray(), contents.toTypedArray(), temp, maxTok)
        }
    }

    fun stopGeneration() {
        engine.stop()
        _uiState.update { it.copy(isGenerating = false, status = "Geração interrompida.") }
    }

    fun clearConversation() {
        if (_uiState.value.isGenerating) return
        _uiState.update { it.copy(messages = emptyList(), status = "Conversa apagada.") }
    }

    fun speak(text: String) {
        if (text.isBlank()) return
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "meudevcoder-tts")
    }

    fun forgetModelFile(context: Context) {
        if (_uiState.value.isGenerating) return
        viewModelScope.launch(Dispatchers.Default) {
            if (engine.isLoaded()) engine.unload()
            modelFile?.delete()
            modelFile = null
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .remove(KEY_MODEL_PATH).apply()
            _uiState.update {
                it.copy(
                    modelReady = false,
                    modelFileName = null,
                    modelFileSizeMb = 0,
                    status = "Modelo removido. Escolha o arquivo .gguf novamente para usar."
                )
            }
        }
    }

    override fun onCleared() {
        tts?.shutdown()
        if (engine.isLoaded()) engine.unload()
        super.onCleared()
    }
}
