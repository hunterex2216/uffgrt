# AI-Duber + Antigem — Build ও প্রথমবার চালু করার নির্দেশনা

## Build

1. Android Studio-তে ZIP extract করে project root খুলুন।
2. JDK 17+, Android SDK Platform 37, Gradle wrapper 9.6.1 এবং JitPack access থাকতে হবে।
3. Build machine-এ Go 1.26.5 toolchain এবং `xz` command থাকতে হবে। Gradle Antigem-এর `agy_ide_bridge` ও `netcap` Go binary Android arm64-এর জন্য build করে APK assets-এ যুক্ত করবে।
4. Terminal থেকে চালান:

```bash
./gradlew :app:assembleDebug
```

Debug APK তৈরি হলে সাধারণত `app/build/outputs/apk/debug/app-debug.apk`-এ থাকবে। এই project-এ Android SDK/Go toolchain না থাকায় এই পরিবেশে APK build বা device runtime test করা হয়নি।

## প্রথমবার চালু

1. AI-Duber খুলুন। মূল Launcher, Globe, Live Voice, Camera এবং Screen Share—সব AI-Duber-এর UI-তেই থাকবে।
2. Main screen-এর `ANTIGEM AGENT ENGINE • CONFIGURE AGENTS` বাটনে একবার যান। Antigem-এর advanced setup screen থেকে built-in Linux environment install করুন এবং আপনার প্রয়োজনীয় Agent/server account configure করুন।
3. AI-Duber-এ ফিরে Gemini Multimodal Live API connect করুন।
4. Antigem-এর প্রথম agent task চলার সময় AI-Duber নিজের protected MCP server-টি Antigem-এ `AI-Duber-Multimodal` নামে register করবে। এতে Antigem agent AI-Duber-এর Google Drive memory, screen inspection, Android actions, Gemini Live voice এবং voice-biometrics status/control ব্যবহার করতে পারবে।
5. Google Drive account AI-Duber-এর নিজস্ব Drive setup থেকে connect করুন। Voice biometrics enrollment AI-Duber-এর Voice Biometrics panel থেকেই করুন।

## Architecture notes

- একটিই Android application ID ও একটিই APK; Antigem আলাদা installed app নয়।
- AI-Duber-এর Activity-ই একমাত্র Launcher Activity। Antigem MainActivity শুধু in-app advanced setup/console হিসেবে থাকে; Launcher filter সরানো হয়েছে।
- Antigem local bridge/hub/browser port যথাক্রমে `1246`, `1247`, `8777`; AI-Duber MCP server-এর `1236` port আলাদা রাখা হয়েছে।
- Antigem-এর standalone updater এবং telemetry host AI-Duber build-এ নিষ্ক্রিয়; standalone AntiGem APK এই app-এর উপর update হিসেবে install হবে না।
- Antigem upstream `termux-am` Git submodule upload ZIP-এ ছিল না। তাই optional `am.apk` helper-এর জন্য সেই upstream submodule আলাদাভাবে restore করতে হবে।
- Antigem source GPL-3.0; combined distribution করলে `antigem/LICENSE`-এর শর্ত মানতে হবে।
