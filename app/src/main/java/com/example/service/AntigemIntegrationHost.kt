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
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Boots and holds `:antigem`'s real Agent, Terminal, IDE, Browser, Notes, Files,
 * and Bridge runtime inside AI-Duber (`com.aistudio.archerai.hudx9q`) without
 * needing to launch a separate activity.
 */
object AntigemIntegrationHost {

    private val initialized = AtomicBoolean(false)

    fun ensureInitialized(context: Context): ChatViewModel {
        val app = context.applicationContext as Application
        val chatVm = ChatViewModelHolder.get(app)
        if (initialized.compareAndSet(false, true)) {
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
        }
        return chatVm
    }
}
