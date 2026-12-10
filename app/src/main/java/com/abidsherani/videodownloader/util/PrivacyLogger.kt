package com.abidsherani.videodownloader.util

import android.util.Log
import com.abidsherani.videodownloader.BuildConfig
import java.security.MessageDigest

object PrivacyLogger {
    private const val TAG = "AbidVideoDL"

    fun d(component: String, message: String) {
        if (BuildConfig.DEBUG) {
            Log.d("$TAG:$component", redactSensitive(message))
        }
    }

    fun w(component: String, message: String, throwable: Throwable? = null) {
        val safeMsg = redactSensitive(message)
        if (throwable != null && BuildConfig.DEBUG) {
            Log.w("$TAG:$component", safeMsg, throwable)
        } else {
            Log.w("$TAG:$component", safeMsg)
        }
    }

    fun e(component: String, message: String, throwable: Throwable? = null) {
        val safeMsg = redactSensitive(message)
        if (throwable != null && BuildConfig.DEBUG) {
            Log.e("$TAG:$component", safeMsg, throwable)
        } else {
            Log.e("$TAG:$component", "$safeMsg (${throwable?.javaClass?.simpleName ?: "Unknown"})")
        }
    }

    fun hashUrl(url: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(16)
    }

    private fun redactSensitive(input: String): String {
        return input
            .replace(Regex("https?://[^\\s]+"), "[REDACTED_URL]")
            .replace(Regex("(token|sig|auth|key)=[^&\\s]+", RegexOption.IGNORE_CASE), "$1=[REDACTED]")
    }
}
