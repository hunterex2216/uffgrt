package com.example.service

import android.app.Application
import android.content.Context
import ai.antigem.data.agent.ChatCompletionMonitor
import ai.antigem.data.context.GlobalContext
import ai.antigem.data.egm.EgmManager
import ai.antigem.data.files.ExplorerPrefs
import ai.antigem.data.jarvis.JarvisController
import ai.antigem.data.jarvis.JarvisPreferences
import ai.antigem.data.local.LocalTerminalBridge
import ai.antigem.data.memory.AgentMemory
import ai.antigem.data.memory.MemorySync
import ai.antigem.data.netcap.NetcapFeature
import ai.antigem.data.notes.NotesRepository
import ai.antigem.data.remote.AndroidLocalBridgeServer
import ai.antigem.ui.chat.ChatViewModel
import ai.antigem.ui.chat.ChatViewModelHolder
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Boots and holds `:antigem`'s real Agent, Terminal, IDE, Browser, Notes, Files,
 * and Bridge runtime inside AI-Duber (`ai.aiduber`) without
 * needing to launch a separate activity.
 */
object AntigemIntegrationHost {

    private val initialized = AtomicBoolean(false)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun ensureInitialized(context: Context): ChatViewModel {
        val app = context.applicationContext as Application
        val chatVm = ChatViewModelHolder.get(app)
        if (initialized.compareAndSet(false, true)) {
            ioScope.launch {
                runCatching { JarvisPreferences.init(app) }
                runCatching { GlobalContext.init(app) }
                runCatching { AgentMemory.init(app) }
                runCatching { EgmManager.init(app) }
                runCatching { LocalTerminalBridge.instance.init(app) }
                runCatching { NotesRepository.init(app) }
                runCatching { ExplorerPrefs.init(app) }
                runCatching { NetcapFeature.init(app) }
                runCatching { AndroidLocalBridgeServer.instance.start(app) }
                runCatching { JarvisController.attach(app, chatVm) }
                runCatching { ChatCompletionMonitor.start(app, chatVm) }
                runCatching { MemorySync.start(chatVm) }
                runCatching {
                    ai.antigem.theme.ThemeManager.init(app)
                    ai.antigem.data.jarvis.JarvisVoice.multimodalSpeakDelegate = { text ->
                        MultimodalAgentBridge.speakViaMultimodal(text)
                    }
                    ai.antigem.data.jarvis.JarvisController.multimodalStartDelegate = {
                        ioScope.launch {
                            val reply = MultimodalAgentBridge.speakAndListenViaMultimodal("", timeoutMs = 20_000L)
                            if (!reply.startsWith("TIMEOUT:") && !reply.startsWith("FALLBACK_") && reply.isNotBlank()) {
                                val answer = AntigemVoiceAgentBridge.ask(
                                    context = app,
                                    prompt = reply,
                                    onLiveUpdate = { chunk -> MultimodalAgentBridge.speakViaMultimodal(chunk) }
                                )
                                MultimodalAgentBridge.speakViaMultimodal(answer)
                            }
                        }
                    }
                    ai.antigem.ui.jarvis.JarvisSettingsDelegate.customScreen = { cardBg, cardBorder ->
                        MultimodalLiveSettingsPanel(cardBg = cardBg, cardBorder = cardBorder)
                    }
                }
                runCatching { AntigemVoiceAgentBridge.startJarvisVoiceLoop(app, chatVm) }
            }
        }
        return chatVm
    }
}

@Composable
private fun MultimodalLiveSettingsPanel(
    cardBg: Color,
    cardBorder: BorderStroke
) {
    val scope = rememberCoroutineScope()
    var statusJson by remember { mutableStateOf(MultimodalAgentBridge.getLiveStatusJson()) }
    var testFeedback by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        while (true) {
            statusJson = MultimodalAgentBridge.getLiveStatusJson()
            delay(1500L)
        }
    }

    val liveObj = statusJson.optJSONObject("multimodal_live_service")
    val isConnected = liveObj?.optBoolean("websocket_connected") == true
    val isActive = liveObj?.optBoolean("active") == true
    val activeModel = liveObj?.optString("active_model").orEmpty().ifBlank { "gemini-2.5-flash-native-audio" }
    val statusLabel = liveObj?.optString("status_label").orEmpty().ifBlank { "IDLE" }
    val accent = if (isConnected) Color(0xFF00E676) else Color(0xFF00E5FF)

    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = cardBg,
            border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "ARCHER MULTIMODAL LIVE API",
                    color = accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = "Status: $statusLabel • ${if (isConnected) "WebSocket Connected" else if (isActive) "Active" else "Standby"}",
                    color = Color(0xFFE8FFF4),
                    fontSize = 12.sp
                )
                Text(
                    text = "Model: $activeModel",
                    color = Color(0xFF93C4AD),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = "Two-Way J.A.R.V.I.S. Bridge Active: Antigem Agent tasks, live tool narration, command approvals, and ASK_CHOICE questions route directly through Gemini Multimodal Live.",
                    color = Color(0xFFA7D4BE),
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            scope.launch {
                                testFeedback = "Testing Multimodal Live voice..."
                                val ok = MultimodalAgentBridge.speakViaMultimodal(
                                    "Archer J.A.R.V.I.S. Multimodal Live API is online and connected to the Agent Core."
                                )
                                testFeedback = if (ok) "Spoken via Multimodal Live!" else "Spoken via fallback TTS (open Live orb on home screen for WebSocket)."
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF00E676),
                            contentColor = Color(0xFF002010)
                        )
                    ) {
                        Text("Test Live Voice", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
                if (testFeedback.isNotBlank()) {
                    Text(text = testFeedback, color = Color(0xFF00E5FF), fontSize = 11.sp)
                }
            }
        }
    }
}
