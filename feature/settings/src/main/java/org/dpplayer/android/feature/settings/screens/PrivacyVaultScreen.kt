package org.dpplayer.android.feature.settings.screens

import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.dpplayer.android.core.designsystem.LocalMxPalette
import org.dpplayer.android.core.designsystem.MxIcons
import org.dpplayer.android.core.model.MediaFormatters
import org.dpplayer.android.core.model.MediaItemModel
import org.dpplayer.android.feature.settings.PrivacyVaultViewModel

/**
 * Security-hardened Privacy Vault Screen (PBKDF2WithHmacSHA256 PIN + Android BiometricPrompt).
 */
@Composable
fun PrivacyVaultScreen(
    viewModel: PrivacyVaultViewModel,
    onPlayItems: (List<MediaItemModel>, Int) -> Unit,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalMxPalette.current
    val context = LocalContext.current
    var showChangePin by remember { mutableStateOf(false) }

    fun launchBiometric() {
        val activity = context as? FragmentActivity ?: return
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    viewModel.onBiometricSuccess()
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Private Folder")
            .setSubtitle("Verify your identity to view hidden media")
            .setNegativeButtonText("Use PIN")
            .build()
        prompt.authenticate(info)
    }

    Scaffold(
        containerColor = palette.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.background)
                    .statusBarsPadding()
                    .height(56.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(MxIcons.Back, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    text = "Private Folder",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 6.dp),
                )
                if (state.unlocked) {
                    TextButton(onClick = { showChangePin = true }) {
                        Text("Change PIN", color = palette.accent, fontSize = 13.sp)
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
        ) {
            when {
                state.loading -> {
                    CircularProgressIndicator(color = palette.accent, modifier = Modifier.align(Alignment.Center))
                }
                !state.unlocked -> {
                    var pin by remember { mutableStateOf("") }
                    var confirmPin by remember { mutableStateOf("") }

                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth()
                            .padding(horizontal = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(MxIcons.Privacy, contentDescription = null, tint = palette.accent, modifier = Modifier.size(54.dp))
                        Text(
                            text = if (state.hasPin) "Enter Privacy PIN" else "Create Privacy PIN",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        OutlinedTextField(
                            value = pin,
                            onValueChange = { pin = it.filter(Char::isDigit).take(12) },
                            label = { Text(if (state.hasPin) "PIN" else "New 4+ digit PIN") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (!state.hasPin) {
                            OutlinedTextField(
                                value = confirmPin,
                                onValueChange = { confirmPin = it.filter(Char::isDigit).take(12) },
                                label = { Text("Confirm PIN") },
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (!state.errorText.isNullOrBlank()) {
                            Text(state.errorText!!, color = palette.badgeRed, fontSize = 13.sp)
                        }
                        Button(
                            onClick = {
                                if (state.hasPin) viewModel.verifyPin(pin) else viewModel.submitNewPin(pin, confirmPin)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.actionColor),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (state.hasPin) "Unlock" else "Save PIN & Open", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                        if (state.hasPin && state.biometricAvailable && state.biometricEnabled) {
                            OutlinedButton(
                                onClick = ::launchBiometric,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Unlock with Biometrics", color = palette.accent)
                            }
                        }
                    }
                }
                state.items.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(MxIcons.LockClosed, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(48.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("No private videos yet", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Use ⋮ > Lock in Private Folder on any video to hide it from the main library.",
                            color = palette.textSecondary,
                            fontSize = 13.sp,
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        itemsIndexed(state.items, key = { _, it -> it.uri }) { idx, item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(palette.surface)
                                    .clickable { onPlayItems(state.items, idx) }
                                    .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = if (item.isAudio) MxIcons.MusicNote else MxIcons.Movie,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(26.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.displayTitle, color = Color.White, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "${MediaFormatters.formatTime(item.durationMs)}  ·  ${MediaFormatters.formatSize(item.sizeBytes)}",
                                        color = palette.textSecondary,
                                        fontSize = 12.sp,
                                    )
                                }
                                TextButton(onClick = { viewModel.unlockItemBackToLibrary(item.uri) }) {
                                    Text("Unhide", color = palette.accent, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showChangePin) {
        var nextPin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showChangePin = false },
            containerColor = palette.dialogBg,
            title = { Text("Change Privacy PIN", color = Color.White) },
            text = {
                OutlinedTextField(
                    value = nextPin,
                    onValueChange = { nextPin = it.filter(Char::isDigit).take(12) },
                    label = { Text("New 4+ digit PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                )
            },
            dismissButton = { TextButton(onClick = { showChangePin = false }) { Text("CANCEL") } },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.changePin(nextPin); showChangePin = false },
                    enabled = nextPin.length >= 4,
                ) { Text("SAVE", color = palette.accent, fontWeight = FontWeight.Bold) }
            },
        )
    }
}
