package org.dpplayer.android.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import org.dpplayer.android.core.data.privacy.PrivacyVaultManager
import org.dpplayer.android.core.data.settings.SettingsRepository
import org.dpplayer.android.core.model.MediaItemModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PrivacyVaultUiState(
    val loading: Boolean = true,
    val hasPin: Boolean = false,
    val unlocked: Boolean = false,
    val biometricAvailable: Boolean = false,
    val biometricEnabled: Boolean = true,
    val errorText: String? = null,
    val items: List<MediaItemModel> = emptyList(),
)

class PrivacyVaultViewModel(
    private val vaultManager: PrivacyVaultManager,
    private val settingsRepo: SettingsRepository,
) : ViewModel() {

    private val loading = MutableStateFlow(true)
    private val hasPin = MutableStateFlow(false)
    private val unlocked = MutableStateFlow(false)
    private val errorText = MutableStateFlow<String?>(null)

    val uiState: StateFlow<PrivacyVaultUiState> = combine(
        loading,
        hasPin,
        unlocked,
        errorText,
        settingsRepo.settingsFlow,
        vaultManager.observePrivateItems(),
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        val items = arr[5] as List<MediaItemModel>
        val settings = arr[4] as org.dpplayer.android.core.model.AppSettings
        PrivacyVaultUiState(
            loading = arr[0] as Boolean,
            hasPin = arr[1] as Boolean,
            unlocked = arr[2] as Boolean,
            biometricAvailable = vaultManager.canUseBiometrics(),
            biometricEnabled = settings.privacyBiometricEnabled,
            errorText = arr[3] as String?,
            items = items,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PrivacyVaultUiState(),
    )

    init {
        viewModelScope.launch {
            hasPin.value = vaultManager.hasPinConfigured()
            loading.value = false
        }
    }

    fun submitNewPin(pin: String, confirmPin: String) {
        if (pin.length < 4) {
            errorText.value = "PIN must be at least 4 digits"
            return
        }
        if (pin != confirmPin) {
            errorText.value = "PINs do not match"
            return
        }
        viewModelScope.launch {
            if (vaultManager.setPin(pin)) {
                hasPin.value = true
                unlocked.value = true
                errorText.value = null
            } else {
                errorText.value = "Could not save PIN"
            }
        }
    }

    fun verifyPin(pin: String) {
        viewModelScope.launch {
            val ok = vaultManager.verifyPin(pin)
            if (ok) {
                unlocked.value = true
                errorText.value = null
            } else {
                errorText.value = "Incorrect PIN"
            }
        }
    }

    fun onBiometricSuccess() {
        unlocked.value = true
        errorText.value = null
    }

    fun unlockItemBackToLibrary(uri: String) {
        viewModelScope.launch { vaultManager.unlockItem(uri) }
    }

    fun changePin(newPin: String) {
        if (newPin.length < 4) return
        viewModelScope.launch { vaultManager.setPin(newPin) }
    }
}
