# AI-Duber — Unified Multimodal Live Assistant + Antigem Agent Engine

A fresh, clean, production-grade Android AI assistant built with **Kotlin** and **Jetpack Compose** featuring:

- **3D Holographic Particle Globe & Outside-Only 3D Floating Globe Button**:
  - Inside the app: Interactive 3D particle globe with high-amplitude real-time speaking & listening waves.
  - Outside the app: When exiting to the Home Screen or any other app, a draggable 3D Floating Globe Button with live voice waves automatically appears on screen.
- **Dedicated Real AI Image Studio (`🎨 ছবি তৈরি স্টুডিও`)**:
  - Auto-routes across **Nano Banana Pro** (`gemini-3-pro-image-preview`), **Nano Banana 2** (`gemini-3.1-flash-image-preview`), **Imagen 4 Ultra / Fast**, and **Gemini 2.5 Flash Image**.
  - Supports both Paid Gemini API Key and Main Gmail Account login.
- **Mandatory Ask-Before-Save Confirmation**:
  - Never saves generated images or code to any folder automatically; always asks the user first (`💾 হ্যাঁ, সেভ করুন` / `🗑️ না, বাদ দিন`).
- **Smart Auto-Memory & Super-Powerful Main System Self-Update**:
  - Automatically remembers important user facts and directives (`save_user_memory`).
  - Promotes any user-specified system upgrade directly into the Main Core System (`self_heal_or_update`).
- **Screen-First Verified Single Clicking & Intelligent Search Judgment**:
  - Inspects live screen coordinates before clicking (`1 click per step`) with zero redundant taps.
  - Intelligently distinguishes normal conversation from actual Play Store / YouTube search queries.
- **Vocal-Preserving Audio DSP**:
  - Crystal-clear Bangla, English, and Banglish speech recognition (300 Hz–3400 Hz vocal boost).


## Unified AI-Duber + Antigem architecture

This repository keeps **AI-Duber as the only launcher app and primary UI**. Antigem is included as the `:antigem` Android library module in the same APK; it is not shipped as a second installed app. AI-Duber's original Compose HUD, globe, colors, voice controls and screens remain the main experience.

- **Gemini Multimodal Live** is the real-time voice, listening, camera and screen-sharing layer.
- **Antigem** is the main agent runtime for planning, coding, terminal/Linux, Git, browser, workspace files and multi-step tasks.
- The Live API function `delegate_to_antigravity_brain` now dispatches to the embedded Antigem `ChatViewModel`/agent backend.
- AI-Duber's protected local MCP server is automatically registered in Antigem as `AI-Duber-Multimodal`, allowing the Antigem agent to use AI-Duber's Google Drive memory, screen inspection, Android actions and Live voice tools. Its bearer token remains in app-private storage.
- Existing AI-Duber voice biometrics, Drive Cloud OS, Live camera, Live screen sharing and device controls remain host-app services.
- Antigem's standalone launcher entry is removed from the manifest. Its internal console is available only from the AI-Duber Agent Engine setup row for provider/server configuration.

### Build requirements

- JDK 17 or newer, Android SDK Platform 37, Android build tools, and Gradle 9.6.1 (wrapper included).
- Go toolchain 1.26.5 (the Antigem Go modules declare this toolchain); first build needs network access so Go can download it.
- `xz` available on the build PATH. The Gradle build compiles the Antigem Android arm64 bridge and network-interceptor binaries and packages them into the same APK.
- JitPack access is required for the Termux terminal-emulator dependency.

Open the project in Android Studio and build `:app:assembleDebug`. The integrated app uses AI-Duber's original application ID and launcher activity. The Antigem library's internal bridge/hub/browser ports are moved to 1246, 1247 and 8777 to avoid AI-Duber's existing local MCP server on port 1236.

### Integration notes

- The Antigem upstream source is GPL-3.0; its license is included at `antigem/LICENSE`. Any distribution of the combined app must comply with that license and applicable source-distribution requirements.
- The uploaded Antigem archive did not include its `termux-am` Git submodule contents. The core agent, Go bridge, netcap engine, terminal emulator, assets, extensions and documentation are included; the optional Termux `am.apk` helper still needs that upstream submodule to be restored if you rely on that particular helper.
- This source merge has not been built into an APK in this environment: Android SDK/NDK and the Go 1.26.5 toolchain are not installed here, and outbound downloads are blocked. Build and runtime verification remain required before installing it on a phone.
