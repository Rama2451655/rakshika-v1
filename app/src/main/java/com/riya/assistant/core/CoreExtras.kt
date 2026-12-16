package com.riya.assistant.core

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.Icon
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRecord
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

// ---- from AppName.kt ----
/**
 * The assistant's name as typed in Settings. Every screen, notification, pop-up and spoken sentence reads it from here,
 * so changing the name once changes it everywhere. It is Compose state, so open screens update the moment it changes.
 */
object AppName {
    var current: String by mutableStateOf("Rakshika")
        private set

    fun set(name: String) {
        val n = name.trim().ifBlank { "Rakshika" }
        if (n != current) current = n
    }
}

// ---- from AppForeground.kt ----
/** True while Nexa's own UI is on screen (set from MainActivity onStart/onStop). */
object AppForeground {
    @Volatile
    var visible: Boolean = false
}

// ---- from AudioRoute.kt ----
/**
 * v17: keeps Bluetooth earbuds in their high-quality music mode.
 * Earbuds drop to muffled phone-call quality when an app records from their microphone or plays with the
 * "voice communication" usage. So while earbuds or headphones are connected, the assistant records from the phone's own
 * microphone and plays its voice as a normal assistant stream.
 */
object AudioRoute {
    @Volatile var appContext: Context? = null

    private val privateTypes = setOf(
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        26 // TYPE_BLE_HEADSET (API 31)
    )

    /** True when sound goes to earbuds / headphones instead of the phone speaker. */
    fun isPrivateOutput(): Boolean = runCatching {
        val am = appContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return@runCatching false
        am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in privateTypes }
    }.getOrDefault(false)

    /** Records from the phone's own microphone, never the earbud microphone. */
    fun preferBuiltInMic(rec: AudioRecord) {
        runCatching {
            val am = appContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            val mic = am.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
            if (mic != null) rec.setPreferredDevice(mic)
        }
    }

    /**
     * v17: after a command, put the sound back to normal music quality.
     * While she listens, the phone may switch Bluetooth earbuds to call mode (Bluetooth SCO, mono, muffled). That mode can
     * stay on after the command is done, so this ends it: audio mode back to normal, Bluetooth SCO off, and (Android 12+)
     * no forced communication device. It never touches a real phone call.
     */
    fun restoreNormalSound() {
        runCatching {
            val am = appContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_RINGTONE) return
            if (am.mode != AudioManager.MODE_NORMAL) am.mode = AudioManager.MODE_NORMAL
            @Suppress("DEPRECATION")
            if (am.isBluetoothScoOn) {
                am.stopBluetoothSco()
                am.isBluetoothScoOn = false
            }
            if (android.os.Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice()
        }
    }
}

// ---- from AppIdentity.kt ----
/**
 * Keeps the home-screen icon in step with the assistant's name.
 *
 * Android does not let an app rename its own installed launcher icon, so Meghana keeps ONE home-screen shortcut of her own
 * (label = the assistant's name, icon = a glowing orb with the name's first letter). The first time it is added the phone asks
 * once; after that every rename updates the label and the icon of that shortcut automatically, with no further question.
 */
object AppIdentity {
    private const val ID = "assistant_home_icon"
    private const val PREFS = "assistant_identity"
    private const val KEY_PROMPTED = "pin_prompted"

    /** Round orb icon: gradient background and the first letter of the name. Drawn full-bleed so it also works as an adaptive icon. */
    fun iconBitmap(name: String, size: Int = 432): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), Color.parseColor("#0EA5E9"), Color.parseColor("#7C3AED"), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bg)
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = size * 0.035f; color = Color.argb(150, 255, 255, 255)
        }
        c.drawCircle(size / 2f, size / 2f, size * 0.30f, ring)
        val letter = name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "A"
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = size * 0.34f; textAlign = Paint.Align.CENTER; isFakeBoldText = true
        }
        c.drawText(letter, size / 2f, size / 2f - (text.descent() + text.ascent()) / 2f, text)
        return bmp
    }

    private fun shortcut(ctx: Context, name: String): ShortcutInfo {
        val launch = Intent(ctx, com.riya.assistant.MainActivity::class.java).setAction(Intent.ACTION_MAIN)
        return ShortcutInfo.Builder(ctx, ID)
            .setShortLabel(name)
            .setLongLabel("Talk to $name")
            .setIcon(Icon.createWithAdaptiveBitmap(iconBitmap(name)))
            .setIntent(launch)
            .build()
    }

    /** Updates the long-press shortcut and the pinned home-screen icon (if the user added it) to the current name. */
    fun apply(ctx: Context, name: String) {
        runCatching {
            val sm = ctx.getSystemService(ShortcutManager::class.java) ?: return
            val sc = shortcut(ctx, name)
            sm.setDynamicShortcuts(listOf(sc))
            sm.updateShortcuts(listOf(sc))
        }
    }

    fun isPinned(ctx: Context): Boolean = runCatching {
        ctx.getSystemService(ShortcutManager::class.java)?.pinnedShortcuts?.any { it.id == ID } == true
    }.getOrDefault(false)

    /** Asks the phone (one confirmation) to add the named icon to the home screen. */
    fun requestPin(ctx: Context, name: String): Boolean = runCatching {
        val sm = ctx.getSystemService(ShortcutManager::class.java) ?: return false
        if (!sm.isRequestPinShortcutSupported) return false
        sm.requestPinShortcut(shortcut(ctx, name), null)
    }.getOrDefault(false)

    /** After a rename: refresh everything; if the icon was never added, offer it once. */
    fun onNameChanged(ctx: Context, name: String) {
        apply(ctx, name)
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!isPinned(ctx) && !prefs.getBoolean(KEY_PROMPTED, false)) {
            prefs.edit().putBoolean(KEY_PROMPTED, true).apply()
            requestPin(ctx, name)
        }
    }
}
