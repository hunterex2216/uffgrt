package com.example.ui.screens

import android.content.Intent
import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.local.LocalServerManager
import ai.antigem.data.local.LocalServerStatus
import ai.antigem.data.local.TermuxRelocation
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.remote.AgyBridgeService
import ai.antigem.data.remote.AgyHubClient
import ai.antigem.data.remote.services.AgyAuthService
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.service.AntigravityAccount
import com.example.service.AntigravityAiProvider
import com.example.service.AntigravityAuthManager
import com.example.service.AntigravityHubService
import com.example.service.AntigravityProviderRouter
import com.example.service.AntigravityQuotaTracker
import com.example.service.ProviderQuotaSnapshot
import com.example.service.QuotaHealthState
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.NeuralViolet
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.PulseRose
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val AuthBorder = Color(0xFF233554)
private val AuthMuted = Color(0xFF8FA7CC)
private val AuthConsoleBg = ObsidianBackground

/**
 * Antigravity Account & Runtime Tab:
 * 1. Primary Hero Card: Antigem's Native `agy` Sign-In (Local On-Device & Remote PC Hub) with live
 *    bridge/hub status, active `agy` account profile, and native 10-char Termux relocation status.
 * 2. Live Model Quota & Telemetry Gauges.
 * 3. Optional (Collapsed by default): Direct API Keys (Claude/OpenAI/OpenRouter) & Legacy AI-Duber
 *    Google/Token auth, kept out of the way so users are never prompted for direct email login.
 */
@Composable
fun AntigravityAccountTab(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Live Antigem (`agy`) runtime state
    val agyConnection by AgyBridgeService.instance.systemConnectionState.collectAsState()
    val agyHubStatus by AgyBridgeService.instance.hubStatus.collectAsState()
    val localServerStatus by LocalServerManager.status.collectAsState()
    var agyAuthInfo by remember { mutableStateOf<AgyHubClient.AgyAuthInfo?>(null) }
    var isRefreshingAgy by remember { mutableStateOf(false) }

    // AI-Duber optional secondary auth & provider telemetry
    val authState by AntigravityAuthManager.state.collectAsState()
    val providerState by AntigravityProviderRouter.state.collectAsState()
    val quotaMap by AntigravityQuotaTracker.state.collectAsState()

    val hasBridgeBinary = remember(context) { LocalServerManager.hasServerScript(context) }
    val isLinuxInstalled = remember(context) { LocalEnvironmentManager.isInstalled(context) }
    val relocatedPkg = remember(context) { TermuxRelocation.targetPackage(context) }
    val isRemoteMode = AuthPreferences.currentRemoteMode

    var optionalSectionExpanded by remember { mutableStateOf(false) }
    var legacyAuthExpanded by remember { mutableStateOf(false) }
    var claudeKeyInput by remember { mutableStateOf("") }
    var openAiKeyInput by remember { mutableStateOf("") }
    var openRouterKeyInput by remember { mutableStateOf("") }
    var providerTestMsg by remember { mutableStateOf("") }
    var rawTokenInput by remember { mutableStateOf("") }
    var liveTestResult by remember { mutableStateOf("") }
    var isTestingLive by remember { mutableStateOf(false) }
    var toastMsg by remember { mutableStateOf("") }

    fun refreshAgyStatus() {
        if (isRefreshingAgy) return
        isRefreshingAgy = true
        scope.launch {
            val bridgeReachable = runCatching {
                AgyBridgeService.instance.checkServerHealth(AuthPreferences.currentBridgeHttpUrl)
            }.getOrDefault(false)
            if (bridgeReachable || agyConnection.isHubOnline) {
                agyAuthInfo = AgyAuthService.instance.fetchDetailedAuthInfo(AuthPreferences.currentHubUrl).getOrNull()
            } else {
                agyAuthInfo = null
            }
            isRefreshingAgy = false
        }
    }

    LaunchedEffect(Unit) {
        AntigravityProviderRouter.initialize(context)
        AntigravityQuotaTracker.initialize(context)
        refreshAgyStatus()
    }

    LaunchedEffect(agyConnection.isHubOnline, agyHubStatus.status) {
        if (agyConnection.isHubOnline || agyHubStatus.status == "online") {
            refreshAgyStatus()
        }
    }

    LaunchedEffect(toastMsg) {
        if (toastMsg.isNotBlank()) {
            delay(2800L)
            toastMsg = ""
        }
    }

    val isAgySignedIn = agyAuthInfo?.isLoggedIn == true
    val accentColor = when {
        isAgySignedIn -> EmeraldSuccess
        agyConnection.isHubOnline -> ElectricCyan
        localServerStatus is LocalServerStatus.Starting -> AmberWarning
        else -> ElectricCyan
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. PRIMARY HERO CARD: ANTIGEM NATIVE `agy` SIGN-IN (LOCAL & REMOTE)
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            accentColor.copy(alpha = 0.14f),
                            ObsidianCard
                        )
                    )
                )
                .border(1.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                .padding(14.dp)
                .testTag("antigem_native_signin_card")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.18f))
                        .border(1.dp, accentColor.copy(alpha = 0.7f), CircleShape)
                ) {
                    Icon(
                        imageVector = if (isAgySignedIn) Icons.Default.VerifiedUser else Icons.Default.SmartToy,
                        contentDescription = "Antigravity Native Sign-In",
                        tint = accentColor,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isAgySignedIn) {
                            agyAuthInfo?.fullName?.ifBlank { agyAuthInfo?.email } ?: "Antigravity Signed In"
                        } else {
                            "Antigravity Native Sign-In (agy)"
                        },
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            isAgySignedIn -> agyAuthInfo?.email?.ifBlank { "Authenticated via agy Hub" } ?: ""
                            isRemoteMode -> "Remote PC / Server Mode • Paste callback in Antigem"
                            agyConnection.isHubOnline -> "Local agy Hub Online • Ready for browser OAuth"
                            localServerStatus is LocalServerStatus.Starting -> "Starting local Antigem bridge & agy hub..."
                            hasBridgeBinary && isLinuxInstalled -> "Local Linux ready • Tap Start Hub or Open Antigem"
                            hasBridgeBinary -> "On-device Linux not initialized yet • Open Antigem Setup"
                            else -> "Preview APK (no Go bridge) • Use GitHub Actions APK or Remote PC"
                        },
                        color = if (isAgySignedIn) EmeraldSuccess else AuthMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = { refreshAgyStatus() },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("antigem_refresh_status_btn")
                ) {
                    if (isRefreshingAgy) {
                        CircularProgressIndicator(
                            color = ElectricCyan,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh Antigravity status",
                            tint = ElectricCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Runtime diagnostics chips: Relocation status + Mode + Clean Port Isolation
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                StatusBadgeChip(
                    label = if (relocatedPkg != null) "PKG $relocatedPkg ✓" else "PKG ${context.packageName}",
                    color = if (relocatedPkg != null) EmeraldSuccess else AmberWarning,
                    modifier = Modifier.weight(1f)
                )
                StatusBadgeChip(
                    label = when {
                        isAgySignedIn -> "AGY SIGNED IN"
                        agyConnection.isHubOnline -> "HUB ONLINE (${ai.antigem.BuildConfig.HUB_PORT})"
                        isRemoteMode -> "REMOTE MODE"
                        else -> "BRIDGE ${ai.antigem.BuildConfig.BRIDGE_PORT}/${ai.antigem.BuildConfig.HUB_PORT}"
                    },
                    color = if (isAgySignedIn || agyConnection.isHubOnline) EmeraldSuccess else ElectricCyan,
                    modifier = Modifier.weight(1f)
                )
            }

            // Active Antigravity plan / credits summary when signed in
            if (isAgySignedIn && agyAuthInfo != null) {
                val info = agyAuthInfo!!
                val planText = listOfNotNull(
                    info.planName.takeIf { it.isNotBlank() },
                    info.userTier.takeIf { it.isNotBlank() && it != info.planName },
                    info.availablePromptCredits?.let { "Prompt credits: $it" }
                ).joinToString(" • ")
                if (planText.isNotBlank()) {
                    Text(
                        text = planText,
                        color = ElectricCyan,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(AuthConsoleBg)
                            .border(1.dp, AuthBorder, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }

            // Guidance note when running preview APK without Go-compiled bridge
            if (!hasBridgeBinary && !isRemoteMode) {
                Text(
                    text = "Note: On-device agy Hub needs the Go bridge compiled by GitHub Actions. Install the GitHub Actions APK for native phone sign-in, or open Antigem → Settings → Servers for Remote PC Mode.",
                    color = AmberWarning,
                    fontSize = 10.5.sp,
                    lineHeight = 14.5.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(AmberWarning.copy(alpha = 0.10f))
                        .border(1.dp, AmberWarning.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }

            if (toastMsg.isNotBlank()) {
                Text(
                    text = toastMsg,
                    color = EmeraldSuccess,
                    fontSize = 10.8.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }

            // Primary CTA: Open Antigem's Built-In `agy` Sign-In & Agent Console
            Button(
                onClick = {
                    runCatching {
                        context.startActivity(Intent(context, ai.antigem.MainActivity::class.java))
                    }.onFailure {
                        toastMsg = "Could not open Antigem Console: ${it.message}"
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isAgySignedIn) EmeraldSuccess else ElectricCyan,
                    contentColor = Color.Black
                ),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(vertical = 13.dp, horizontal = 14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("antigravity_open_antigem_console_btn")
            ) {
                Icon(Icons.Default.SmartToy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isAgySignedIn) {
                        "Open Antigem Console & Account Switcher"
                    } else {
                        "Open Antigem Native Sign-In (agy)"
                    },
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 12.5.sp
                )
            }

            // Secondary local hub start/restart button when on-device bridge is installed
            if (!isRemoteMode && hasBridgeBinary && isLinuxInstalled) {
                OutlinedButton(
                    onClick = {
                        LocalServerManager.startServer(context, forceRestart = agyConnection.isBridgeOnline)
                        toastMsg = "Starting local Antigem bridge (1246) & agy hub (1247)..."
                    },
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(vertical = 11.dp, horizontal = 14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("antigem_start_local_hub_btn")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (agyConnection.isBridgeOnline) "Restart Local agy Hub" else "Start Local agy Hub",
                        color = ElectricCyan,
                        fontSize = 11.8.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 2. LIVE MODEL QUOTA & TELEMETRY GAUGES (AI-Duber Workspace)
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ObsidianSurface)
                .border(1.dp, ElectricCyan.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                .padding(12.dp)
                .testTag("antigravity_live_quota_panel")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "LIVE MODEL QUOTA & TELEMETRY",
                    color = ElectricCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = "PORTS: 1235/1236 • 1246/1247",
                    color = NeuralViolet,
                    fontSize = 9.2.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }

            AntigravityAiProvider.entries.forEach { provider ->
                val snap = quotaMap[provider] ?: ProviderQuotaSnapshot(provider = provider)
                QuotaGaugeCard(snapshot = snap)
            }
        }

        // 3. OPTIONAL (COLLAPSED BY DEFAULT): DIRECT API KEYS & LEGACY AI-DUBER AUTH
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ObsidianCard)
                .border(1.dp, AuthBorder, RoundedCornerShape(12.dp))
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { optionalSectionExpanded = !optionalSectionExpanded }
                    .padding(horizontal = 12.dp, vertical = 12.dp)
                    .testTag("antigravity_optional_keys_toggle")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Key, contentDescription = null, tint = AuthMuted, modifier = Modifier.size(18.dp))
                    Column {
                        Text(
                            text = "Optional: Direct API Keys & Legacy Auth",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        val activeCount = listOf(providerState.hasClaudeKey, providerState.hasOpenAiKey, providerState.hasOpenRouterKey).count { it }
                        Text(
                            text = if (activeCount > 0) {
                                "$activeCount API key(s) saved • Not needed for Antigem agy sign-in"
                            } else {
                                "Claude / OpenAI / OpenRouter keys (not needed for agy)"
                            },
                            color = if (activeCount > 0) EmeraldSuccess else AuthMuted,
                            fontSize = 10.sp
                        )
                    }
                }
                Icon(
                    imageVector = if (optionalSectionExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = "Toggle optional API keys",
                    tint = AuthMuted
                )
            }

            AnimatedVisibility(visible = optionalSectionExpanded) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                ) {
                    ProviderKeyRow(
                        provider = AntigravityAiProvider.CLAUDE,
                        isSaved = providerState.hasClaudeKey,
                        value = claudeKeyInput,
                        onValueChange = { claudeKeyInput = it },
                        placeholder = "sk-ant-...",
                        onSave = {
                            AntigravityProviderRouter.saveProviderApiKey(context, AntigravityAiProvider.CLAUDE, claudeKeyInput)
                            claudeKeyInput = ""
                            scope.launch { AntigravityHubService.refreshAvailableModels(context) }
                            toastMsg = "Claude key encrypted & saved"
                        },
                        onClear = {
                            AntigravityProviderRouter.saveProviderApiKey(context, AntigravityAiProvider.CLAUDE, "")
                            scope.launch { AntigravityHubService.refreshAvailableModels(context) }
                            toastMsg = "Claude key cleared"
                        },
                        onTest = {
                            providerTestMsg = "Testing Claude API..."
                            scope.launch {
                                providerTestMsg = AntigravityProviderRouter.testProviderLive(context, AntigravityAiProvider.CLAUDE)
                            }
                        }
                    )

                    ProviderKeyRow(
                        provider = AntigravityAiProvider.OPENAI,
                        isSaved = providerState.hasOpenAiKey,
                        value = openAiKeyInput,
                        onValueChange = { openAiKeyInput = it },
                        placeholder = "sk-proj-...",
                        onSave = {
                            AntigravityProviderRouter.saveProviderApiKey(context, AntigravityAiProvider.OPENAI, openAiKeyInput)
                            openAiKeyInput = ""
                            scope.launch { AntigravityHubService.refreshAvailableModels(context) }
                            toastMsg = "OpenAI key encrypted & saved"
                        },
                        onClear = {
                            AntigravityProviderRouter.saveProviderApiKey(context, AntigravityAiProvider.OPENAI, "")
                            scope.launch { AntigravityHubService.refreshAvailableModels(context) }
                            toastMsg = "OpenAI key cleared"
                        },
                        onTest = {
                            providerTestMsg = "Testing OpenAI API..."
                            scope.launch {
                                providerTestMsg = AntigravityProviderRouter.testProviderLive(context, AntigravityAiProvider.OPENAI)
                            }
                        }
                    )

                    ProviderKeyRow(
                        provider = AntigravityAiProvider.OPENROUTER,
                        isSaved = providerState.hasOpenRouterKey,
                        value = openRouterKeyInput,
                        onValueChange = { openRouterKeyInput = it },
                        placeholder = "sk-or-v1-...",
                        onSave = {
                            AntigravityProviderRouter.saveProviderApiKey(context, AntigravityAiProvider.OPENROUTER, openRouterKeyInput)
                            openRouterKeyInput = ""
                            scope.launch { AntigravityHubService.refreshAvailableModels(context) }
                            toastMsg = "OpenRouter key encrypted & saved"
                        },
                        onClear = {
                            AntigravityProviderRouter.saveProviderApiKey(context, AntigravityAiProvider.OPENROUTER, "")
                            scope.launch { AntigravityHubService.refreshAvailableModels(context) }
                            toastMsg = "OpenRouter key cleared"
                        },
                        onTest = {
                            providerTestMsg = "Testing OpenRouter API..."
                            scope.launch {
                                providerTestMsg = AntigravityProviderRouter.testProviderLive(context, AntigravityAiProvider.OPENROUTER)
                            }
                        }
                    )

                    if (providerTestMsg.isNotBlank()) {
                        Text(
                            text = providerTestMsg,
                            color = if (providerTestMsg.startsWith("✓")) EmeraldSuccess else AmberWarning,
                            fontSize = 10.5.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(AuthConsoleBg)
                                .border(1.dp, AuthBorder, RoundedCornerShape(8.dp))
                                .padding(8.dp)
                        )
                    }

                    // Nested optional legacy AI-Duber built-in hub auth (never shown by default)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(AuthConsoleBg)
                            .border(1.dp, AuthBorder, RoundedCornerShape(8.dp))
                            .clickable { legacyAuthExpanded = !legacyAuthExpanded }
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                            .testTag("antigravity_legacy_auth_toggle")
                    ) {
                        Text(
                            text = "Legacy Built-in ReAct Auth / Manual Token",
                            color = AuthMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Icon(
                            imageVector = if (legacyAuthExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = "Toggle legacy auth",
                            tint = AuthMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    AnimatedVisibility(visible = legacyAuthExpanded) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(9.dp))
                                .background(AuthConsoleBg)
                                .border(1.dp, AuthBorder, RoundedCornerShape(9.dp))
                                .padding(10.dp)
                        ) {
                            if (authState.activeAccount != null) {
                                Text(
                                    text = "Connected: ${authState.activeAccount?.email}",
                                    color = EmeraldSuccess,
                                    fontSize = 10.8.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            if (authState.errorMessage.isNotBlank()) {
                                Text(
                                    text = authState.errorMessage,
                                    color = PulseRose,
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }

                            OutlinedTextField(
                                value = rawTokenInput,
                                onValueChange = { rawTokenInput = it },
                                label = { Text("OAuth Bearer Token (ya29...)", fontSize = 10.8.sp, color = AuthMuted) },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                textStyle = TextStyle(color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = AmberWarning,
                                    unfocusedBorderColor = AuthBorder,
                                    focusedContainerColor = ObsidianCard,
                                    unfocusedContainerColor = ObsidianCard,
                                    cursorColor = AmberWarning
                                ),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("antigravity_agy_token_input")
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = {
                                        AntigravityAuthManager.importVerifiedOAuthToken(context, rawTokenInput)
                                        rawTokenInput = ""
                                    },
                                    enabled = !authState.isSigningIn && rawTokenInput.isNotBlank(),
                                    colors = ButtonDefaults.buttonColors(containerColor = AmberWarning, contentColor = Color.Black),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("antigravity_agy_token_verify_btn")
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Verify Token", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                }

                                if (authState.isSignedIn) {
                                    OutlinedButton(
                                        onClick = {
                                            AntigravityAuthManager.signOut(context)
                                            liveTestResult = ""
                                            toastMsg = "Cleared legacy AI-Duber token."
                                        },
                                        border = BorderStroke(1.dp, PulseRose.copy(alpha = 0.7f)),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.testTag("antigravity_signout_btn")
                                    ) {
                                        Icon(Icons.Default.Logout, contentDescription = null, tint = PulseRose, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Clear", color = PulseRose, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            if (authState.isSignedIn) {
                                OutlinedButton(
                                    onClick = {
                                        if (!isTestingLive) {
                                            isTestingLive = true
                                            liveTestResult = "Testing live OAuth connection..."
                                            scope.launch {
                                                liveTestResult = AntigravityAuthManager.testActiveAccountLive(context)
                                                isTestingLive = false
                                            }
                                        }
                                    },
                                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.6f)),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("antigravity_test_auth_btn")
                                ) {
                                    Text("Test Legacy Token", color = ElectricCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            if (liveTestResult.isNotBlank()) {
                                Text(
                                    text = liveTestResult,
                                    color = if (liveTestResult.contains("✓")) EmeraldSuccess else AmberWarning,
                                    fontSize = 10.2.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }

                            if (authState.savedAccounts.isNotEmpty()) {
                                authState.savedAccounts.forEach { acc ->
                                    SavedAccountRow(
                                        account = acc,
                                        isActive = acc.email.equals(authState.activeAccount?.email, ignoreCase = true),
                                        onSelect = {
                                            AntigravityAuthManager.switchAccount(context, acc.email)
                                            toastMsg = "Switched to ${acc.email}"
                                        },
                                        onRemove = {
                                            AntigravityAuthManager.signOut(context, acc.email)
                                            toastMsg = "Removed ${acc.email}"
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Security & Architecture Footer
        Surface(
            color = AuthConsoleBg,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, AuthBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Antigravity sign-in uses Antigem's native agy OAuth flow (local on-device hub under com.aistudio.archerai.hudx9q or Remote PC callback forwarding). Optional provider keys stay encrypted in Android Keystore AES-256-GCM.",
                color = AuthMuted,
                fontSize = 10.sp,
                lineHeight = 14.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(10.dp)
            )
        }

        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun StatusBadgeChip(
    label: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f)),
        modifier = modifier
    ) {
        Text(
            text = label,
            color = color,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun ProviderKeyRow(
    provider: AntigravityAiProvider,
    isSaved: Boolean,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onSave: () -> Unit,
    onClear: () -> Unit,
    onTest: () -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(AuthConsoleBg)
            .border(1.dp, if (isSaved) EmeraldSuccess.copy(alpha = 0.45f) else AuthBorder, RoundedCornerShape(9.dp))
            .padding(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = provider.displayName,
                color = Color.White,
                fontSize = 11.2.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (isSaved) "● SAVED (AES-256)" else "Not set",
                color = if (isSaved) EmeraldSuccess else AuthMuted,
                fontSize = 9.8.sp,
                fontFamily = FontFamily.Monospace
            )
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = { Text(placeholder, fontSize = 10.5.sp, color = AuthMuted.copy(alpha = 0.6f)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            textStyle = TextStyle(color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 11.sp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ElectricCyan,
                unfocusedBorderColor = AuthBorder,
                focusedContainerColor = ObsidianCard,
                unfocusedContainerColor = ObsidianCard
            ),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth().testTag("provider_key_input_${provider.id}")
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onSave,
                enabled = value.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess, contentColor = Color.Black),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.height(38.dp).weight(1f).testTag("provider_key_save_${provider.id}")
            ) {
                Text("Save", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
            }
            if (isSaved) {
                OutlinedButton(
                    onClick = onTest,
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.65f)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.height(38.dp).weight(1f).testTag("provider_key_test_${provider.id}")
                ) {
                    Text("Test", color = ElectricCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onClear,
                    border = BorderStroke(1.dp, PulseRose.copy(alpha = 0.65f)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.height(38.dp).testTag("provider_key_clear_${provider.id}")
                ) {
                    Text("Clear", color = PulseRose, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SavedAccountRow(
    account: AntigravityAccount,
    isActive: Boolean,
    onSelect: () -> Unit,
    onRemove: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(if (isActive) EmeraldSuccess.copy(alpha = 0.12f) else ObsidianCard)
            .border(
                1.dp,
                if (isActive) EmeraldSuccess.copy(alpha = 0.55f) else AuthBorder,
                RoundedCornerShape(9.dp)
            )
            .clickable { onSelect() }
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Icon(
            imageVector = if (isActive) Icons.Default.Check else Icons.Default.AccountCircle,
            contentDescription = null,
            tint = if (isActive) EmeraldSuccess else AuthMuted,
            modifier = Modifier.size(18.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = account.displayName.ifBlank { account.email },
                color = Color.White,
                fontSize = 11.8.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${account.email} • ${account.authMethod}",
                color = if (isActive) EmeraldSuccess else AuthMuted,
                fontSize = 9.8.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(
            onClick = onRemove,
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Delete,
                contentDescription = "Remove ${account.email}",
                tint = PulseRose.copy(alpha = 0.85f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun QuotaGaugeCard(snapshot: ProviderQuotaSnapshot) {
    val healthColor = when (snapshot.health) {
        QuotaHealthState.READY -> EmeraldSuccess
        QuotaHealthState.ACTIVE -> ElectricCyan
        QuotaHealthState.THROTTLED -> AmberWarning
        QuotaHealthState.ERROR -> PulseRose
        QuotaHealthState.NO_KEY -> AuthMuted
    }
    val healthLabel = when (snapshot.health) {
        QuotaHealthState.READY -> "READY"
        QuotaHealthState.ACTIVE -> "LIVE"
        QuotaHealthState.THROTTLED -> "429 (${snapshot.cooldownSecondsRemaining}s)"
        QuotaHealthState.ERROR -> "HTTP ${snapshot.lastStatusCode}"
        QuotaHealthState.NO_KEY -> "NO KEY"
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ObsidianCard)
            .border(1.dp, healthColor.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = snapshot.provider.displayName,
                color = Color(0xFFEAF0FF),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            )
            Surface(
                color = healthColor.copy(alpha = 0.16f),
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, healthColor.copy(alpha = 0.55f))
            ) {
                Text(
                    text = healthLabel,
                    color = healthColor,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "RPM ${snapshot.requestsLastMinute}/${snapshot.rpmLimitHint}",
                color = ElectricCyan,
                fontSize = 9.8.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.width(86.dp)
            )
            LinearProgressIndicator(
                progress = { snapshot.rpmRatio.coerceAtLeast(if (snapshot.requestsLastMinute > 0) 0.06f else 0f) },
                color = if (snapshot.rpmRatio > 0.8f) AmberWarning else ElectricCyan,
                trackColor = ObsidianBackground,
                modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(4.dp))
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "DAY ${snapshot.requestsToday}/${snapshot.dailyLimitHint}",
                color = NeuralViolet,
                fontSize = 9.8.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.width(86.dp)
            )
            LinearProgressIndicator(
                progress = { snapshot.dailyRatio.coerceAtLeast(if (snapshot.requestsToday > 0) 0.04f else 0f) },
                color = NeuralViolet,
                trackColor = ObsidianBackground,
                modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(4.dp))
            )
        }

        val totalTokens = snapshot.estimatedInputTokens + snapshot.estimatedOutputTokens
        val tokenLabel = when {
            totalTokens >= 1_000_000 -> String.format("%.2fM tok", totalTokens / 1_000_000.0)
            totalTokens >= 1_000 -> String.format("%.1fK tok", totalTokens / 1_000.0)
            else -> "$totalTokens tok"
        }
        val modelSuffix = snapshot.lastModelUsed.takeIf { it.isNotBlank() }?.let { " • ${it.take(32)}" } ?: ""
        val latencySuffix = if (snapshot.avgLatencyMs > 0L) " • ${snapshot.avgLatencyMs}ms" else ""
        Text(
            text = "Tokens: $tokenLabel$latencySuffix$modelSuffix",
            color = AuthMuted,
            fontSize = 9.5.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
