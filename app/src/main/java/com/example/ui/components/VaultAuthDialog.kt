package com.example.ui.components

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.RajdhaniFontFamily
import com.example.ui.theme.SportCardBorder
import com.example.ui.theme.SportCardSurface
import com.example.ui.theme.SportOrange
import com.example.ui.theme.SportOrangeDim
import com.example.ui.theme.SportRed
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextWhite

@Composable
fun VaultAuthDialog(
    isPinConfigured: Boolean,
    authError: String?,
    onBiometricSucceeded: () -> Unit,
    onSetupPin: (pin: String, confirmPin: String) -> Unit,
    onVerifyPin: (pin: String) -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    val fragmentActivity = context as? FragmentActivity

    val biometricAvailable = remember(context) {
        if (fragmentActivity == null) {
            false
        } else {
            val manager = BiometricManager.from(context)
            val result = manager.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK
            )
            result == BiometricManager.BIOMETRIC_SUCCESS
        }
    }

    var usePinFallback by remember(biometricAvailable) {
        mutableStateOf(!biometricAvailable)
    }
    var biometricPromptAttempted by remember { mutableStateOf(false) }
    var biometricStatusMessage by remember { mutableStateOf<String?>(null) }

    var pinInput by remember { mutableStateOf("") }
    var confirmPinInput by remember { mutableStateOf("") }

    fun launchBiometricPrompt() {
        val activity = fragmentActivity ?: run {
            usePinFallback = true
            return
        }
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onBiometricSucceeded()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    when (errorCode) {
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON -> {
                            biometricStatusMessage = null
                            usePinFallback = true
                        }
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_CANCELED -> {
                            onCancel()
                        }
                        else -> {
                            biometricStatusMessage = errString.toString()
                            usePinFallback = true
                        }
                    }
                }

                override fun onAuthenticationFailed() {
                    biometricStatusMessage = "Sidik jari atau biometrik tidak dikenali. Coba lagi atau gunakan PIN."
                }
            }
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Autentikasi Music Vault")
            .setSubtitle("Verifikasi sidik jari atau biometrik perangkat")
            .setNegativeButtonText(if (isPinConfigured) "Gunakan PIN" else "Atur / Pakai PIN")
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK
            )
            .build()

        prompt.authenticate(promptInfo)
    }

    LaunchedEffect(biometricAvailable) {
        if (biometricAvailable && !biometricPromptAttempted) {
            biometricPromptAttempted = true
            launchBiometricPrompt()
        }
    }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SportCardSurface,
            border = BorderStroke(1.dp, SportCardBorder),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .padding(vertical = 16.dp)
                .testTag("vault_auth_dialog")
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Box(
                    contentAlignment = Alignment.BottomEnd,
                    modifier = Modifier.size(62.dp)
                ) {
                    PlayLishBrandLogo(
                        variant = PlayLishLogoVariant.ROUNDED_ICON,
                        iconSize = 56.dp,
                        iconModifier = Modifier.testTag("vault_auth_brand_logo"),
                        modifier = Modifier.align(Alignment.Center)
                    )
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(SportOrange)
                            .border(2.dp, SportCardSurface, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (!usePinFallback && biometricAvailable) {
                                Icons.Default.Fingerprint
                            } else {
                                Icons.Default.Lock
                            },
                            contentDescription = "Keamanan Music Vault",
                            tint = Color.Black,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = if (!isPinConfigured && usePinFallback) {
                        "ATUR PIN VAULT"
                    } else {
                        "MUSIC VAULT"
                    },
                    fontFamily = RajdhaniFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    letterSpacing = 0.8.sp,
                    color = TextWhite
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = if (!usePinFallback && biometricAvailable) {
                        "Menunggu verifikasi biometrik perangkat..."
                    } else if (!isPinConfigured) {
                        "Buat PIN cadangan 4–8 digit untuk melindungi akses Vault saat biometrik tidak digunakan."
                    } else {
                        "Masukkan PIN Vault Anda untuk membuka koleksi musik tersembunyi."
                    },
                    fontFamily = OutfitFontFamily,
                    fontSize = 12.sp,
                    color = TextMuted,
                    textAlign = TextAlign.Center
                )

                if (biometricStatusMessage != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = biometricStatusMessage!!,
                        fontFamily = OutfitFontFamily,
                        fontSize = 12.sp,
                        color = SportOrange,
                        textAlign = TextAlign.Center
                    )
                }

                if (authError != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = authError,
                        fontFamily = OutfitFontFamily,
                        fontSize = 12.sp,
                        color = SportRed,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("vault_auth_error_text")
                    )
                }

                if (usePinFallback) {
                    Spacer(modifier = Modifier.height(16.dp))

                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { raw ->
                            val filtered = raw.filter { it.isDigit() }.take(8)
                            pinInput = filtered
                        },
                        label = { Text(if (isPinConfigured) "PIN Vault" else "PIN Baru (4–8 digit)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Pin,
                                contentDescription = null,
                                tint = SportOrange
                            )
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SportOrange,
                            unfocusedBorderColor = SportCardBorder,
                            focusedTextColor = TextWhite,
                            unfocusedTextColor = TextWhite,
                            focusedLabelColor = SportOrange,
                            unfocusedLabelColor = TextMuted
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vault_pin_input")
                    )

                    if (!isPinConfigured) {
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = confirmPinInput,
                            onValueChange = { raw ->
                                confirmPinInput = raw.filter { it.isDigit() }.take(8)
                            },
                            label = { Text("Konfirmasi PIN") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = SportOrange
                                )
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = SportOrange,
                                unfocusedBorderColor = SportCardBorder,
                                focusedTextColor = TextWhite,
                                unfocusedTextColor = TextWhite,
                                focusedLabelColor = SportOrange,
                                unfocusedLabelColor = TextMuted
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("vault_pin_confirm_input")
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onCancel,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("vault_auth_cancel_btn")
                        ) {
                            Text(
                                text = "Batal",
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = TextWhite
                            )
                        }

                        Button(
                            onClick = {
                                if (!isPinConfigured) {
                                    onSetupPin(pinInput, confirmPinInput)
                                } else {
                                    onVerifyPin(pinInput)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SportOrange,
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("vault_pin_submit_btn")
                        ) {
                            Text(
                                text = if (isPinConfigured) "Buka" else "Simpan & Buka",
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (biometricAvailable) {
                        Spacer(modifier = Modifier.height(8.dp))
                        TextButton(
                            onClick = {
                                usePinFallback = false
                                launchBiometricPrompt()
                            },
                            modifier = Modifier.testTag("vault_biometric_retry_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Fingerprint,
                                contentDescription = null,
                                tint = SportOrange,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Gunakan Biometrik",
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = SportOrange
                            )
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.height(18.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onCancel,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("vault_auth_cancel_btn")
                        ) {
                            Text(
                                text = "Batal",
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = TextWhite
                            )
                        }

                        Button(
                            onClick = { usePinFallback = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SportOrange,
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("vault_switch_to_pin_btn")
                        ) {
                            Text(
                                text = "Pakai PIN",
                                fontFamily = RajdhaniFontFamily,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
