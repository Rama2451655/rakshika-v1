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
