package com.abidsherani.videodownloader.download

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class DownloadActionReceiver : BroadcastReceiver() {

    @Inject
    lateinit var controller: DownloadManagerController

    override fun onReceive(context: Context, intent: Intent) {
        val downloadId = intent.getStringExtra(DownloadWorker.KEY_DOWNLOAD_ID) ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_PAUSE -> controller.pauseDownload(downloadId)
                    ACTION_RESUME -> controller.resumeDownload(downloadId)
                    ACTION_CANCEL -> controller.cancelDownload(downloadId)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_PAUSE = "com.abidsherani.videodownloader.ACTION_PAUSE"
        const val ACTION_RESUME = "com.abidsherani.videodownloader.ACTION_RESUME"
        const val ACTION_CANCEL = "com.abidsherani.videodownloader.ACTION_CANCEL"
    }
}
