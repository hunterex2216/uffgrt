package com.example.service

import android.app.Application
import android.content.Context
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.MessageRole
import ai.antigem.domain.model.McpServerSpec
import ai.antigem.domain.model.ToolType
import ai.antigem.ui.chat.ChatViewModel
import ai.antigem.ui.chat.ChatViewModelHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Two-way J.A.R.V.I.S. Voice <-> Antigem Agent Bridge:
 * 1. Routes voice/text tasks from Gemini Multimodal Live into Antigem's real agent runtime.
 * 2. Streams live tool & text narration to Multimodal Live WHILE Antigem is executing.
 * 3. Runs a background J.A.R.V.I.S. voice loop so whenever Antigem needs tool approval
 *    or asks a question (`ASK_CHOICE`), Multimodal Live speaks it aloud, listens to the user's
 *    spoken reply, and feeds it directly back into Antigem.
 */
object AntigemVoiceAgentBridge {
    private const val RESPONSE_TIMEOUT_MS = 5 * 60_000L
    private const val LIVE_UPDATE_MIN_INTERVAL_MS = 3_500L

    private val loopScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val voiceLoopStarted = AtomicBoolean(false)

    @Volatile private var aiDuberMcpConfigured = false

    fun shouldRoute(prompt: String): Boolean {
        val p = prompt.trim().lowercase()
        if (p.length < 3) return false
        val casualGreetings = setOf("hi", "hello", "hey", "ok", "okay", "thanks", "thank you", "হ্যালো", "হাই", "ধন্যবাদ")
        if (p in casualGreetings) return false
        val markers = listOf(
            "agent ", "terminal", "coding", "code", "github", "git ", "browser", "website", "web site",
            "project", "script", "command", "linux", "ubuntu", "install", "run ", "build", "fix", "create",
            "edit", "file", "folder", "search", "check", "open", "make",
            "টার্মিনাল", "কোড", "কোডিং", "ফাইল", "ফোল্ডার", "ওয়েবসাইট", "ওয়েবসাইট", "ব্রাউজার",
            "গিটহাব", "প্রজেক্ট", "স্ক্রিপ্ট", "কমান্ড", "লিনাক্স", "উবুন্টু", "এজেন্ট",
            "সার্ভার", "ডাটাবেস", "অ্যাপ", "বানাও", "বানিয়ে", "তৈরি", "চেক", "ঠিক", "করো", "দাও"
        )
        return markers.any(p::contains)
    }

    /**
     * Starts the persistent two-way J.A.R.V.I.S. loop watching Antigem's [pendingApprovals]
     * and [ASK_CHOICE] questions so Antigem can speak and listen via Multimodal Live at any time.
     */
    fun startJarvisVoiceLoop(application: Application, vm: ChatViewModel) {
        if (!voiceLoopStarted.compareAndSet(false, true)) return

        // 1. Watch pending tool approvals and ask the user via Multimodal Live
        loopScope.launch {
            val handledApprovals = mutableSetOf<String>()
            vm.pendingApprovals.collect { approvals ->
                val pending = approvals.firstOrNull() ?: return@collect
                val key = "${pending.messageId}:${pending.toolCall.stepIndex ?: pending.toolCall.id}"
                if (!handledApprovals.add(key)) return@collect
                if (!isLiveVoiceConnected()) return@collect

                val cmdPreview = pending.toolCall.command.trim().take(90).ifBlank { pending.toolCall.name }
                val prompt = "এজেন্ট অনুমতি চাইছে: $cmdPreview। আমি কি এটি চালাব?"
                val reply = MultimodalAgentBridge.speakAndListenViaMultimodal(prompt, timeoutMs = 20_000L)
                val lower = reply.lowercase()
                when {
                    lower.startsWith("timeout:") || lower.startsWith("fallback_") -> Unit
                    isAffirmative(lower) -> withContext(Dispatchers.Main) {
                        vm.agyBackend.approveAndExecuteTerminalTool(pending.toolCall, pending.messageId)
                    }
                    isNegative(lower) -> withContext(Dispatchers.Main) {
                        vm.agyBackend.rejectTerminalTool(pending.toolCall, pending.messageId, reply)
                    }
                }
            }
        }

        // 2. Watch ASK_CHOICE questions from Antigem and relay them through Multimodal Live
        loopScope.launch {
            val handledChoices = mutableSetOf<String>()
            vm.messages.collect { messages ->
                val choiceTool = messages
                    .asReversed()
                    .filter { it.role == MessageRole.ASSISTANT }
                    .flatMap { it.toolCalls }
                    .firstOrNull {
                        it.toolType == ToolType.ASK_CHOICE &&
                            it.status == "PENDING_APPROVAL" &&
                            it.id !in handledChoices
                    } ?: return@collect

                handledChoices.add(choiceTool.id)
                if (!isLiveVoiceConnected()) return@collect

                val qText = buildString {
                    val q = choiceTool.questionnaire?.questions?.firstOrNull()
                    if (q != null) {
                        append(q.prompt)
                        if (q.options.isNotEmpty()) {
                            append(" অপশনগুলো হলো: ")
                            append(q.options.take(4).joinToString(", ") { it.label })
                        }
                    } else {
                        append(choiceTool.command.ifBlank { "এজেন্ট আপনার উত্তর জানতে চাইছে।" })
                    }
                }
                val reply = MultimodalAgentBridge.speakAndListenViaMultimodal(qText, timeoutMs = 25_000L)
                if (!reply.startsWith("TIMEOUT:") && !reply.startsWith("FALLBACK_")) {
                    withContext(Dispatchers.Main) {
                        vm.sendMessage(reply)
                    }
                }
            }
        }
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

                startJarvisVoiceLoop(application, vm)
                ensureAiDuberToolsConnected(application, vm)

                val conversationId = withContext(Dispatchers.Main) {
                    vm.currentConversation.value?.id
                        ?: throw IllegalStateException("Antigem conversation তৈরি হয়নি")
                }
                val previousIds = vm.messages.value
                    .filter { it.conversationId == conversationId }
                    .mapTo(mutableSetOf()) { it.id }

                val routedPrompt = buildString {
                    appendLine("You are Antigem, the J.A.R.V.I.S. Main Brain embedded inside AI-Duber. Execute the user's task with your native Antigem planning, terminal, coding, browser, Git, and workspace tools.")
                    appendLine("Voice interaction: Gemini Multimodal Live is your direct voice & ears. Speak concise, natural status updates; if you need user input or clarification, ask a clear short question.")
                    appendLine("Integration tools: use the AI-Duber-Multimodal MCP server for Google Drive memory, live Android screen inspection, safe device actions, Gemini Live voice, and voice-biometrics status/control. Never weaken voice security unless the enrolled owner is verified.")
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
                            val newTool = latest.toolCalls.lastOrNull { it.id !in spokenToolIds }
                            if (newTool != null) {
                                spokenToolIds.add(newTool.id)
                                lastSpokenAtMs = now
                                onLiveUpdate(describeToolAction(newTool.toolType, newTool.name))
                            } else {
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

                val finalReply = answer ?: "Antigem Agent কোনো উত্তর দেয়নি।"
                // If Antigem ended by asking a question while Live mic is connected, listen for the user's spoken answer
                if (looksLikeQuestion(finalReply) && isLiveVoiceConnected()) {
                    val userFollowUp = MultimodalAgentBridge.speakAndListenViaMultimodal(
                        message = finalReply.take(300),
                        timeoutMs = 20_000L
                    )
                    if (!userFollowUp.startsWith("TIMEOUT:") && !userFollowUp.startsWith("FALLBACK_")) {
                        withContext(Dispatchers.Main) { vm.sendMessage(userFollowUp) }
                    }
                }
                finalReply
            }
        } catch (_: TimeoutCancellationException) {
            "Antigem Agent কাজটি এখনও শেষ করতে পারেনি। Antigem-এর Agent status ও connection পরীক্ষা করুন।"
        } catch (e: Exception) {
            "Antigem Agent চালাতে সমস্যা হয়েছে: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    private fun isLiveVoiceConnected(): Boolean =
        MultimodalAgentBridge.getLiveStatusJson()
            .optJSONObject("multimodal_live_service")
            ?.optBoolean("websocket_connected") == true

    private fun looksLikeQuestion(text: String): Boolean {
        val t = text.trim()
        return t.endsWith("?") || t.endsWith("？") ||
            t.contains("বলুন", ignoreCase = true) ||
            t.contains("জানান", ignoreCase = true) ||
            t.contains("would you like", ignoreCase = true) ||
            t.contains("do you want", ignoreCase = true)
    }

    private fun isAffirmative(lower: String): Boolean = listOf(
        "yes", "yeah", "yep", "ok", "okay", "allow", "approve", "sure", "run",
        "হ্যাঁ", "হুম", "করো", "করেন", "দাও", "দিন", "ঠিক আছে", "চালান", "চালাও"
    ).any(lower::contains)

    private fun isNegative(lower: String): Boolean = listOf(
        "no", "nope", "cancel", "deny", "reject", "stop", "don't",
        "না", "নাহ", "বন্ধ", "থামো", "বাতিল", "দরকার নেই"
    ).any(lower::contains)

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
