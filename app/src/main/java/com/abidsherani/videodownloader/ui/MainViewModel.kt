package com.abidsherani.videodownloader.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abidsherani.videodownloader.R
import com.abidsherani.videodownloader.data.local.DownloadDao
import com.abidsherani.videodownloader.data.local.DownloadEntity
import com.abidsherani.videodownloader.data.repository.ThemeMode
import com.abidsherani.videodownloader.data.repository.UserPreferencesRepository
import com.abidsherani.videodownloader.data.repository.UserSettings
import com.abidsherani.videodownloader.data.repository.VideoRepository
import com.abidsherani.videodownloader.domain.model.MediaType
import com.abidsherani.videodownloader.domain.model.MetadataResult
import com.abidsherani.videodownloader.domain.model.QualityOption
import com.abidsherani.videodownloader.domain.model.VideoMetadata
import com.abidsherani.videodownloader.download.DownloadManagerController
import com.abidsherani.videodownloader.overlay.OverlayBubbleService
import com.abidsherani.videodownloader.permissions.PermissionHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface HomeInspectState {
    data object Idle : HomeInspectState
    data object Loading : HomeInspectState
    data class SheetReady(val metadata: VideoMetadata) : HomeInspectState
    data class Error(val message: String) : HomeInspectState
}

@HiltViewModel
class MainViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val videoRepository: VideoRepository,
    private val downloadDao: DownloadDao,
    private val downloadController: DownloadManagerController,
    private val prefsRepository: UserPreferencesRepository
) : ViewModel() {

    val settings: StateFlow<UserSettings> = prefsRepository.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = UserSettings()
    )

    val downloadHistory: StateFlow<List<DownloadEntity>> = downloadDao.observeAll().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _inspectState = MutableStateFlow<HomeInspectState>(HomeInspectState.Idle)
    val inspectState: StateFlow<HomeInspectState> = _inspectState.asStateFlow()

    fun handleIncomingUrl(rawUrl: String, preferOverlayBubble: Boolean = true) {
        if (preferOverlayBubble && PermissionHelper.canDrawOverlays(appContext)) {
            OverlayBubbleService.show(appContext, rawUrl)
            return
        }

        // Fallback to in-app Material 3 bottom sheet when overlay permission isn't granted yet
        _inspectState.value = HomeInspectState.Loading
        viewModelScope.launch {
            val result = videoRepository.inspectUrl(rawUrl)
            _inspectState.value = when (result) {
                is MetadataResult.Available -> HomeInspectState.SheetReady(result.metadata)
                is MetadataResult.NotSupportedOrRestricted -> HomeInspectState.Error(result.reason)
                is MetadataResult.InvalidUrl -> HomeInspectState.Error(appContext.getString(R.string.error_invalid_url))
                is MetadataResult.NetworkError -> HomeInspectState.Error(appContext.getString(R.string.error_network_retry))
            }
        }
    }

    fun dismissSheetOrError() {
        _inspectState.value = HomeInspectState.Idle
    }

    fun startDownload(metadata: VideoMetadata, option: QualityOption) {
        viewModelScope.launch {
            downloadController.enqueueDownload(metadata, option)
            _inspectState.value = HomeInspectState.Idle
        }
    }

    fun pauseDownload(id: String) = viewModelScope.launch { downloadController.pauseDownload(id) }
    fun resumeDownload(id: String) = viewModelScope.launch { downloadController.resumeDownload(id) }
    fun cancelDownload(id: String) = viewModelScope.launch { downloadController.cancelDownload(id) }
    fun deleteHistoryItem(id: String) = viewModelScope.launch { downloadDao.deleteById(id) }

    fun setLanguage(code: String) = viewModelScope.launch { prefsRepository.setLanguage(code) }
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { prefsRepository.setThemeMode(mode) }
    fun clearCache() = viewModelScope.launch { videoRepository.clearCache() }
    fun completeOnboarding() = viewModelScope.launch { prefsRepository.markOnboardingCompleted() }

    fun filterHistory(list: List<DownloadEntity>, filter: MediaType?): List<DownloadEntity> {
        return if (filter == null) list else list.filter { it.mediaType == filter }
    }
}
