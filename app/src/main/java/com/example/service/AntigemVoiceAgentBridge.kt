package com.example.service

import android.app.Application
import android.content.Context
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.MessageRole
import ai.antigem.domain.model.McpServerSpec
import ai.antigem.domain.model.ToolType
import ai.antigem.ui.chat.ChatViewModel
import ai.antigem.ui.chat.ChatViewModelHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Routes tool-heavy voice requests from AI-Duber's Gemini Live assistant into Antigem's real agent runtime.
 * Gemini Live remains the voice/camera/screen interface; Antigem owns planning, agent selection and tool execution.
 *
 * Streams live tool & text progress updates via [onLiveUpdate] while the agent is actively working so
 * Multimodal Live can narrate what the agent is doing in real time instead of waiting until completion.
 */
object AntigemVoiceAgentBridge {
    private const val RESPONSE_TIMEOUT_MS = 5 * 60_000L
    private const val LIVE_UPDATE_MIN_INTERVAL_MS = 3_500L
    @Volatile private var aiDuberMcpConfigured = false

    fun shouldRoute(prompt: String): Boolean {
        val p = prompt.lowercase()
        val markers = listOf(
            "agent ", "terminal", "coding", "code", "github", "git ", "browser", "website", "web site",
            "project", "script", "command", "linux", "ubuntu", "install package", "run command", "open code",
            "টার্মিনাল", "কোড", "কোডিং", "ফাইল", "ফোল্ডার", "ওয়েবসাইট", "ওয়েবসাইট", "ব্রাউজার",
            "গিটহাব", "প্রজেক্ট", "স্ক্রিপ্ট", "কমান্ড", "লিনাক্স", "উবুন্টু", "এজেন্ট",
            "সার্ভার", "ডাটাবেস", "অ্যাপ তৈরি", "অ্যাপ বানাও", "অ্যাপ বানিয়ে", "কোড রান"
        )
        return markers.any(p::contains)
    }

    suspend fun ask(
        context: Context,
        prompt: String,
        onLiveUpdate: (suspend (String) -> Unit)? = null
    ): String {
        val application = context.applicationContext as? Application
            ?: return "Antigem Agent চালু করা যায়নি: Android Application context পাওয়া যায়নি।"

        if (!ai.antigem.data.preferences.AuthPreferences.currentRemoteMode &&
            !ai.antigem.data.local.LocalEnvironmentManager.isInstalled(application)
        ) {
            return "Antigem Agent-এর Linux environment এখনো ইনস্টল করা হয়নি। AI-Duber-এর Antigem Agent Engine Setup খুলে built-in Linux environment ইনস্টল করে আবার চেষ্টা করুন।"
        }

        if (!ai.antigem.data.preferences.AuthPreferences.currentRemoteMode &&
            !ai.antigem.data.local.LocalServerManager.hasServerScript(application)
        ) {
            return "Antigem local bridge বাইনারি এই preview APK-তে নেই। সম্পূর্ণ local agent চালাতে GitHub Actions বা Go+xz সহ build করা APK ব্যবহার করুন, অথবা Antigem সেটিংস থেকে রিমোট সার্ভার যুক্ত করুন।"
        }

        return try {
            withTimeout(RESPONSE_TIMEOUT_MS) {
                val vm = withContext(Dispatchers.Main) {
                    ChatViewModelHolder.get(application).also { model ->
                        if (!model.hasChosenAgents.value) model.applyAgents(model.enabledAgents.value)
                        if (model.currentConversation.value == null) model.startNewChat(AgentKind.AGY)
                        ai.antigem.data.local.LocalServerManager.autoStartOnAppLaunch(application)
                        model.onAppForegrounded()
                    }
                }

                ensureAiDuberToolsConnected(application, vm)

                val conversationId = withContext(Dispatchers.Main) {
                    vm.currentConversation.value?.id
                        ?: throw IllegalStateException("Antigem conversation তৈরি হয়নি")
                }
                val previousIds = vm.messages.value
                    .filter { it.conversationId == conversationId }
                    .mapTo(mutableSetOf()) { it.id }

                val routedPrompt = buildString {
                    appendLine("You are Antigem, the main Agent Engine embedded inside AI-Duber. Execute the user's task with your native Antigem planning, terminal, coding, browser, Git, and workspace tools.")
                    appendLine("Integration tools: use the AI-Duber-Multimodal MCP server for Google Drive memory, live Android screen inspection, safe device actions, Gemini Live voice, and voice-biometrics status/control. For live camera/screen observations already supplied in the user's task, treat them as current visual context. Never weaken voice security or anti-spoof protection unless the enrolled owner is verified. Do not save or overwrite Drive memory/files unless the user explicitly asked for that action. Do not recursively delegate this task to another Antigem task tool.")
                    appendLine()
                    appendLine("USER TASK:")
                    append(prompt)
                }
                withContext(Dispatchers.Main) { vm.sendMessage(routedPrompt) }

                val spokenToolIds = mutableSetOf<String>()
                var spokenContentLen = 0
                var lastSpokenAtMs = 0L

                val answer = combine(vm.messages, vm.isCurrentChatActivelyRunning) { messages, running ->
                    val latest = messages.lastOrNull {
                        it.conversationId == conversationId &&
                            it.role == MessageRole.ASSISTANT &&
                            it.id !in previousIds
                    }

                    if (onLiveUpdate != null && latest != null && (running || latest.isStreaming)) {
                        val now = System.currentTimeMillis()
                        if (now - lastSpokenAtMs >= LIVE_UPDATE_MIN_INTERVAL_MS) {
                            // 1. Check for newly started tool calls
                            val newTool = latest.toolCalls.lastOrNull { it.id !in spokenToolIds }
                            if (newTool != null) {
                                spokenToolIds.add(newTool.id)
                                lastSpokenAtMs = now
                                onLiveUpdate(describeToolAction(newTool.toolType, newTool.name))
                            } else {
                                // 2. Stream new complete sentence/paragraph from assistant content
                                val full = latest.content
                                if (full.length > spokenContentLen + 35) {
                                    val delta = full.substring(spokenContentLen)
                                    val endIdx = delta.lastIndexOfAny(charArrayOf('.', '।', '!', '?', '\n'))
                                    if (endIdx >= 25) {
                                        val chunk = delta.substring(0, endIdx + 1)
                                            .replace(Regex("```[\\s\\S]*?```"), " ")
                                            .replace(Regex("\\s+"), " ")
                                            .trim()
                                        spokenContentLen += endIdx + 1
                                        if (chunk.length >= 20) {
                                            lastSpokenAtMs = now
                                            onLiveUpdate(chunk.take(220))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (!running && latest != null && !latest.isStreaming && latest.content.isNotBlank()) {
                        latest.content.trim()
                    } else {
                        null
                    }
                }.first { !it.isNullOrBlank() }

                answer ?: "Antigem Agent কোনো উত্তর দেয়নি।"
            }
        } catch (_: TimeoutCancellationException) {
            "Antigem Agent কাজটি এখনও শেষ করতে পারেনি। Antigem-এর Agent status ও connection পরীক্ষা করুন।"
        } catch (e: Exception) {
            "Antigem Agent চালাতে সমস্যা হয়েছে: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    private fun describeToolAction(type: ToolType, name: String): String = when (type) {
        ToolType.BASH -> "টার্মিনালে কমান্ড চালাচ্ছি..."
        ToolType.VIEW_FILE -> "ফাইল পড়ে দেখছি..."
        ToolType.EDIT_FILE -> "কোড বা ফাইল এডিট করছি..."
        ToolType.LIST_DIR, ToolType.FIND -> "প্রজেক্টের ফাইলগুলো চেক করছি..."
        ToolType.GREP_SEARCH -> "কোডবেসে সার্চ করছি..."
        ToolType.SEARCH_WEB, ToolType.READ_URL -> "ওয়েব থেকে তথ্য দেখছি..."
        ToolType.GENERATE_IMAGE -> "ইমেজ তৈরি করছি..."
        ToolType.MCP -> "টুল (${name.ifBlank { "MCP" }}) ব্যবহার করছি..."
        else -> "পরবর্তী ধাপে কাজ করছি..."
    }

    /**
     * Makes AI-Duber's own protected MCP tools available to Antigem (Drive memory, live screen inspection,
     * Android actions, workspace utilities and Gemini Live voice). The bearer token stays app-private.
     */
    private suspend fun ensureAiDuberToolsConnected(application: Application, vm: ChatViewModel) {
        if (aiDuberMcpConfigured) return
        ArcherMultimodalMcpServer.start(application)
        val token = ArcherMultimodalMcpServer.getOrCreateBearerToken(application)
        if (token.isBlank()) return
        withContext(Dispatchers.Main) {
            vm.saveMcpServer(
                McpServerSpec(
                    serverName = "AI-Duber-Multimodal",
                    serverUrl = "http://127.0.0.1:${ArcherMultimodalMcpServer.MCP_PORT}/mcp",
                    headers = mapOf("Authorization" to "Bearer $token")
                )
            )
        }
        val registered = withTimeoutOrNull(15_000L) {
            vm.mcpServers.first { servers -> servers.any { it.name == "AI-Duber-Multimodal" } }
        }
        aiDuberMcpConfigured = registered != null
    }
}
