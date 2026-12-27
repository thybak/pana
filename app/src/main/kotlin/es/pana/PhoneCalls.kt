package es.pana

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.telecom.TelecomManager
import android.telephony.TelephonyManager

internal class PhoneCalls(context: Context) {
    private val app = context.applicationContext
    private val telecom get() = app.getSystemService(TelecomManager::class.java)

    fun permitted() = app.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED

    @Suppress("DEPRECATION")
    fun availableFor(number: String): Boolean {
        if (!ordinaryPhoneNumber(number) || telecom == null) return false
        return try {
            val phone = app.getSystemService(TelephonyManager::class.java) ?: return false
            val voiceCapable = if (Build.VERSION.SDK_INT >= 35) phone.isDeviceVoiceCapable else phone.isVoiceCapable
            voiceCapable && !phone.isEmergencyNumber(number)
        } catch (_: RuntimeException) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun request(number: String): Boolean {
        val service = telecom ?: return false
        if (!permitted()) return false
        return try {
            service.placeCall(Uri.fromParts("tel", number, null), Bundle())
            true
        } catch (_: RuntimeException) {
            false
        }
    }
}
