# Rakshika: new features and how to use them

The name below is "Rakshika" because that is the default. Whatever name you type in the Settings name box is the name she
answers to (spellings and mispronunciations are matched automatically).

---------------------------------------------------------------------------------------------------

## 1. Inactive mode (she only wakes when you call her name)

| You say                                              | What happens |
|------------------------------------------------------|--------------|
| "inactive"  (also: "go inactive", "be inactive", "inactive mode", "deactivate", "stand by", "silent", "sleep") | She says she is inactive, then **hears everything but answers nothing**. No replies, no popups, no commands run. |
| "Rakshika"  (or "Hey Rakshika" / "Ok Rakshika")      | An instant **"hmm?"** sound plays, she becomes active and listens. |
| "Rakshika open YouTube" (name + command in one go)   | "hmm", she wakes and runs the command straight away. |

Good to know
- Inactive is **remembered**: if you close the app or restart the phone she is still inactive until you say her name.
- Typing a command in the app also wakes her.
- The "hmm" is a short synthesized sound, so it plays in a few milliseconds with no internet.
- A ringing phone call is still handled ("answer" / "reject") so you do not miss calls.

---------------------------------------------------------------------------------------------------

## 2. Autopilot (she carries a whole task through by herself)

Autopilot was already in your project (screen agent with longer runs and fewer questions). I added one more way to turn it on.

1. Say: **"Rakshika, start autopilot"** (or just **"autopilot"**, "autopilot on", "turn on autopilot").
2. She answers "Autopilot is on" and keeps listening.
3. Tell her the goal, for example:
   - "Open YouTube and play lofi music"
   - "Open Chrome, search the weather in Hyderabad and read it to me"
   - "Open WhatsApp and find my chat with Ravi"
4. She reads the screen, taps, types and scrolls step by step until the goal is done.
5. To stop at any time say **"stop autopilot"** (or "autopilot off"). Saying "stop" also cancels the running task.

Safety: she stops and asks you before payments, deleting, sending or posting, and she never types passwords or
operates payment / banking apps. Needs Accessibility turned on and a Gemini key in Settings.

---------------------------------------------------------------------------------------------------

## 3. Draw, Circle and Ask anything (screen overlay)

### Open it (any one of these)
- Voice: **"Rakshika, circle to search"**, **"draw on screen"**, **"ask anything"**, **"ask about this screen"**
- Voice with the question in one sentence: **"Rakshika, circle this and tell me what it is"**
- Quick Settings: swipe down, edit tiles, add **"Draw and Ask"**, then tap it whenever you want

The screen is captured first, then a layer appears on top of it.

### The layer
Top bar: **⭕ Circle**, **✏️ Draw**, **↩ Undo**, **🗑 Clear**, **✕ Close** (the Back button also closes it).
Bottom: the **Ask anything about this...** box and the **➤** send button.

### Circle mode (default, like Circle to Search)
1. Draw a loop around something with your finger: a product, a word, a photo, a plant, a place.
2. Everything outside the loop dims, and the answer arrives right away at the bottom.
3. If you typed a question first (or said it in the voice command) that question is used, otherwise she explains what it is.

### Draw mode (scribble, underline, arrows)
1. Tap **✏️ Draw**.
2. Mark anything: underline a line of text, draw an arrow, circle several things.
3. Type your question in the box (for example "what does this word mean?") and tap **➤**.

### After the answer
- Tap **🔊 Read aloud** to hear it.
- Type another question and tap ➤ to ask more about the same marks.
- **↩** removes the last mark, **🗑** clears everything, **✕** closes the overlay.

### What you need
- "Display over other apps" permission (she opens the settings page if it is missing)
- Accessibility turned on (used only to take the screenshot)
- Android 11 or newer (needed for screenshots) and a Gemini key in Settings
- It never works in payment or banking apps.
- Only when you ask: the marked screenshot is sent to Gemini to get the answer.

---------------------------------------------------------------------------------------------------

## If Accessibility is ON but nothing works

1. **After installing an update, always switch Accessibility OFF and ON once.** Android keeps the toggle showing ON but does
   not reconnect the service after an app update. This is the most common cause. Settings > Accessibility > Rakshika > OFF, then ON.
2. Android 13 or newer and the toggle is greyed out: open Settings > Apps > Rakshika > three-dot menu > **Allow restricted settings**, then turn Accessibility on.
3. Also allow **Display over other apps** for Rakshika (Draw and Ask and the pop-up need it).
4. Draw and Ask now tells you exactly what is wrong in a message on screen:
   - "Accessibility shows ON but is not connected": do step 1.
   - "Turn on Rakshika in Accessibility settings": it also opens that page for you.
   - "Android allows one screenshot per second": wait a moment and try again (she also retries once by herself).
   - "I don't capture payment or banking apps" or "This screen is protected": expected, it is blocked on purpose.
5. Phone must be Android 11 or newer for Draw and Ask screenshots.

---------------------------------------------------------------------------------------------------

## Popup orb: glass bubble

The popup orb (small floating bubble and the popup card) is now a shiny glass sphere. It follows her state:
blue = idle, aqua = listening, violet = thinking, pink = speaking. It breathes, shows a ripple ring while listening or
speaking, and swirls faster while thinking. Tap works as before. The bottom tab bar centre button and the Gemini-style pill use the very same orb. The old dark socket, coloured ring and spinning rim are gone everywhere: it is only the glass sphere. The big orb in the middle of the home screen is unchanged.
Code: ui/components/GlassBubbleOrb.kt (used in NexaOverlayComponents.kt).

---------------------------------------------------------------------------------------------------

## What was changed in the code

| File | Change |
|------|--------|
| service/InactiveMode.kt | NEW: remembers inactive / active across restarts |
| ai/AiEngineRouter.kt | "inactive", "deactivate", "stand by" and friends added to the sleep command |
| ui/viewmodel/RiyaViewModel.kt | inactive saved/cleared, wakes on the name, draw/circle voice command, "autopilot" phrase |
| ai/DrawAskCommand.kt | NEW: voice triggers for the overlay |
| service/DrawAskOverlayService.kt | NEW: the circle / draw / ask-anything overlay and the Gemini call |
| service/DrawAskTileService.kt | NEW: Quick Settings tile "Draw and Ask" |
| service/NexaAccessibilityService.kt | NEW: screenshotBitmap() and closeShade() |
| ui/components/GlassBubbleOrb.kt | NEW: glass bubble orb for the popup |
| ui/components/NexaOverlayComponents.kt | popup now uses GlassBubbleOrb |
| AndroidManifest.xml | declares the overlay service and the tile |
| test/.../InactiveAndDrawAskTest.kt | NEW: unit tests for the new voice commands |

IMPORTANT: these changes were written without being able to compile the project here. Build it with your GitHub Actions
workflow (see BUILD_APK.md). If the build shows a red error, copy the error text and send it to me and I will fix it.

---------------------------------------------------------------------------------------------------

# Build the Meghana APK on GitHub (no PC needed)

1. Create a new GitHub repository (private is fine).
2. Upload EVERYTHING in this folder, including the hidden .github folder, gradle folder, gradle.properties,
   app folder, build.gradle.kts and settings.gradle.kts. (Easiest: on a PC, unzip and drag all files into the repo page;
   or push with git.)
3. Open the Actions tab > "Build Meghana APK" > Run workflow.
4. After about 5-10 minutes, open the finished run and download "Meghana-debug-apk". Unzip it and install app-debug.apk.
5. If the run fails, download "build-reports" from the same page, or copy the red error text and send it to Claude.

Notes
- This folder includes the AndroidManifest.xml (services, receivers, Quick Settings tile and permissions are already declared).
- Phone calls: "answer/end call, speaker, mute" only work if Meghana is set as the default phone app.
