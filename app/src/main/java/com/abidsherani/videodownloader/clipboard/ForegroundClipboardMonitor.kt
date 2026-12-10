package com.abidsherani.videodownloader.clipboard

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import com.abidsherani.videodownloader.domain.validator.ParsedVideoUrl
import com.abidsherani.videodownloader.domain.validator.UrlValidator
import com.abidsherani.videodownloader.util.PrivacyLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Monitors clipboard strictly while the app is in foreground / window-focused,
 * respecting Android 10+ clipboard privacy restrictions.
 */
@Singleton
class ForegroundClipboardMonitor @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val clipboardManager =
        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    private val _detectedUrls = MutableSharedFlow<ParsedVideoUrl>(extraBufferCapacity = 4)
    val detectedUrls: SharedFlow<ParsedVideoUrl> = _detectedUrls.asSharedFlow()

    private var lastHandledCanonicalUrl: String? = null
    private var isListening = false

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        inspectCurrentClipboard()
    }

    fun startForegroundMonitoring() {
        if (!isListening) {
            clipboardManager.addPrimaryClipChangedListener(clipListener)
            isListening = true
        }
        inspectCurrentClipboard()
    }

    fun stopForegroundMonitoring() {
        if (isListening) {
            clipboardManager.removePrimaryClipChangedListener(clipListener)
            isListening = false
        }
    }

    fun inspectCurrentClipboard(): ParsedVideoUrl? {
        if (!clipboardManager.hasPrimaryClip()) return null
        val desc = clipboardManager.primaryClipDescription ?: return null
        val hasText = desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) ||
            desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML)
        if (!hasText) return null

        val item = clipboardManager.primaryClip?.getItemAt(0) ?: return null
        val rawText = item.coerceToText(context)?.toString() ?: return null
        val parsed = UrlValidator.extractFirstSupportedUrl(rawText) ?: return null

        if (parsed.canonicalUrl == lastHandledCanonicalUrl) {
            return null
        }

        lastHandledCanonicalUrl = parsed.canonicalUrl
        PrivacyLogger.d(
            "ClipboardMonitor",
            "Detected ${parsed.platform.name} link hash=${PrivacyLogger.hashUrl(parsed.canonicalUrl)}"
        )
        _detectedUrls.tryEmit(parsed)
        return parsed
    }

    fun resetLastHandled() {
        lastHandledCanonicalUrl = null
    }
}
