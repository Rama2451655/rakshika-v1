package com.riya.assistant

import android.app.Application
import android.util.Log
import kotlinx.coroutines.launch

class RiyaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        com.riya.assistant.core.AudioRoute.appContext = applicationContext
        // Load saved parrot count/speed right away so the floating overlay uses them even before the app screen opens.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default).launch {
            runCatching {
                com.riya.assistant.core.storage.SettingsDataStore(this@RiyaApplication, com.riya.assistant.core.security.KeystoreCryptoManager())
                    .settingsFlow.collect { }
            }
        }
        com.riya.assistant.ai.AssistantMemory.init(this)
        com.riya.assistant.ai.WakeVariantStore.init(this)
        com.riya.assistant.service.CallVoice.warmUp(this)
        val telephony = getSystemService(TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
        @Suppress("DEPRECATION")
        val idle = runCatching { telephony?.callState == android.telephony.TelephonyManager.CALL_STATE_IDLE }.getOrDefault(false)
        if (idle) com.riya.assistant.service.CallVoice.restoreRinger(this)
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            Log.e("MeghanaCrashGuard", "Uncaught exception on ${thread.name}", throwable)
            previousHandler?.uncaughtException(thread, throwable)
        }
    }
}
