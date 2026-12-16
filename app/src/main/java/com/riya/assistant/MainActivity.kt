package com.riya.assistant

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.riya.assistant.core.AppForeground
import com.riya.assistant.ui.screens.NexaCompleteApp
import com.riya.assistant.ui.theme.RiyaTheme
import com.riya.assistant.ui.viewmodel.RiyaViewModel

class MainActivity : ComponentActivity() {
    private val vm: RiyaViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyLockScreenFlags()
        enableEdgeToEdge()
        vm.attachActivity(this)
        com.riya.assistant.service.SuperSaver.requestBatteryExemptionOnce(this)
        handleIncomingIntent(intent)
        setContent {
            RiyaTheme {
                val name = com.riya.assistant.core.AppName.current
                androidx.compose.runtime.LaunchedEffect(name) {
                    runCatching {
                        setTaskDescription(android.app.ActivityManager.TaskDescription(name, com.riya.assistant.core.AppIdentity.iconBitmap(name, 128)))
                    }
                    com.riya.assistant.core.AppIdentity.apply(applicationContext, name)
                }
                NexaCompleteApp(vm = vm)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AppForeground.visible = true
    }

    override fun onStop() {
        AppForeground.visible = false
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }


    private fun applyLockScreenFlags() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val quickCmd = intent?.getStringExtra("nexa_quick_cmd")?.trim().orEmpty()
        if (quickCmd.isNotEmpty()) {
            intent?.removeExtra("nexa_quick_cmd")
            if (intent?.getBooleanExtra("nexa_from_wake", false) == true) {
                intent?.removeExtra("nexa_from_wake")
                vm.markWakeTriggered()
            }
            vm.submitCommand(quickCmd, fromVoice = false)
        }
    }
}
