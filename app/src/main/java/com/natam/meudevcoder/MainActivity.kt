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

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {

    private val viewModel: ChatViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        viewModel.restore(applicationContext)
        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MeuDevCoderScreen(viewModel)
                }
            }
        }
    }
}

@Composable
fun MeuDevCoderScreen(viewModel: ChatViewModel) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    var question by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    // Keep the newest message visible as the answer streams in.
    LaunchedEffect(state.messages.size, state.messages.lastOrNull()?.text?.length) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.size - 1)
        }
    }

    val pickModelFile = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importModelFile(context, uri)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp)
    ) {
        Text(
            text = "MeuDevCoder",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { contentDescription = "MeuDevCoder, assistente de programação offline" }
        )
        Text(
            text = "Pergunte sobre programação. O modelo roda no celular, sem internet.",
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(modifier = Modifier.height(8.dp))

        // Status line: announced by the screen reader when it changes.
        Text(
            text = if (state.status.isEmpty()) "Pronto." else state.status,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )

        if (state.isLoadingModel) {
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { state.loadProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription =
                            "Carregando modelo, ${(state.loadProgress * 100).toInt()} por cento"
                    }
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (!state.modelReady) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "Primeiro uso: instalar o modelo",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "1. Baixe o arquivo MeuDevCoder_0.5B-Q4_K_M.gguf (380 MB) " +
                            "do Google Drive para o celular.\n" +
                            "2. Toque em \"Escolher arquivo do modelo\" e selecione o arquivo .gguf.\n" +
                            "3. Toque em \"Carregar modelo\" e aguarde. Depois disso o modelo " +
                            "fica guardado no aplicativo e não precisa escolher de novo.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    if (state.modelFileName != null) {
                        Text(
                            text = "Arquivo escolhido: ${state.modelFileName} (${state.modelFileSizeMb} MB)",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    Row {
                        Button(onClick = { pickModelFile.launch(arrayOf("*/*")) }) {
                            Text("Escolher arquivo do modelo")
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { viewModel.loadModel() },
                            enabled = state.modelFileName != null && !state.isLoadingModel
                        ) {
                            Text("Carregar modelo")
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        // Chat history.
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(state.messages) { message ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = if (message.role == "user") "Você:" else "MeuDevCoder:",
                            style = MaterialTheme.typography.titleSmall
                        )
                        SelectionContainer {
                            Text(
                                text = message.text.ifEmpty { "..." },
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        if (message.role == "assistant" && message.text.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            TextButton(onClick = { viewModel.speak(message.text) }) {
                                Text("Ler resposta em voz alta")
                            }
                        }
                    }
                }
            }
        }

        if (state.isGenerating) {
            Spacer(modifier = Modifier.height(8.dp))
            Row {
                Button(onClick = { viewModel.stopGeneration() }) {
                    Text("Parar geração")
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Gerando... ${state.tokensPerSec.toInt()} tokens por segundo",
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Question input. The label is the accessible name; no
        // contentDescription overrides the editable field.
        OutlinedTextField(
            value = question,
            onValueChange = { question = it },
            label = { Text("Pergunta sobre programação") },
            placeholder = { Text("Exemplo: escreva uma função em Python que verifica se uma string é um palíndromo") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
            enabled = state.modelReady && !state.isGenerating
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row {
            Button(
                onClick = {
                    viewModel.sendMessage(question)
                    question = ""
                },
                enabled = state.modelReady && !state.isGenerating && question.isNotBlank()
            ) {
                Text("Enviar pergunta")
            }
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedButton(
                onClick = { viewModel.clearConversation() },
                enabled = !state.isGenerating && state.messages.isNotEmpty()
            ) {
                Text("Limpar conversa")
            }
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedButton(onClick = { viewModel.toggleSettings() }) {
                Text(if (state.showSettings) "Esconder configurações" else "Configurações")
            }
        }

        if (state.showSettings) {
            Spacer(modifier = Modifier.height(8.dp))
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .padding(12.dp)
                        .selectableGroup()
                ) {
                    Text(
                        text = "Temperatura: ${"%.2f".format(state.temperature)}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Slider(
                        value = state.temperature,
                        onValueChange = { viewModel.setTemperature(it, context) },
                        valueRange = 0f..1f,
                        steps = 9,
                        modifier = Modifier.semantics {
                            contentDescription =
                                "Temperatura, ${"%.1f".format(state.temperature)}. " +
                                    "Valores baixos dão respostas mais exatas, valores altos mais criativas."
                        }
                    )
                    Text(
                        text = "Máximo de tokens por resposta: ${state.maxTokens}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Slider(
                        value = state.maxTokens.toFloat(),
                        onValueChange = { viewModel.setMaxTokens(it.toInt(), context) },
                        valueRange = 50f..1024f,
                        steps = 18,
                        modifier = Modifier.semantics {
                            contentDescription =
                                "Máximo de tokens por resposta, ${state.maxTokens}"
                        }
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    TextButton(
                        onClick = {
                            // Open Drive folder in the browser so Natan can
                            // re-download the model if needed.
                            val intent = Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://drive.google.com/drive/my-drive")
                            )
                            context.startActivity(intent)
                        }
                    ) {
                        Text("Abrir o Google Drive")
                    }
                    TextButton(
                        onClick = { viewModel.forgetModelFile(context) },
                        enabled = !state.isGenerating
                    ) {
                        Text("Remover modelo do aplicativo")
                    }
                }
            }
        }
    }
}
