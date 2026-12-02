package dev.azagra.music.security

import android.content.Context
import android.content.ContextWrapper
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import dev.azagra.music.R
import javax.crypto.Cipher

object BiometricPromptHelper {

    fun findFragmentActivity(context: Context): FragmentActivity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is FragmentActivity) return current
            current = current.baseContext
        }
        return current as? FragmentActivity
    }

    fun authenticateWithCipher(
        activity: FragmentActivity,
        cipher: Cipher,
        title: String,
        subtitle: String,
        negativeButtonText: String,
        onAuthenticated: (Cipher) -> Unit,
        onError: (String) -> Unit,
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val authedCipher = result.cryptoObject?.cipher
                    if (authedCipher != null) {
                        onAuthenticated(authedCipher)
                    } else {
                        onError("Biometric cipher unavailable")
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                        errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_CANCELED
                    ) {
                        onError(errString.toString())
                    }
                }
            },
        )
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText(negativeButtonText)
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()
        prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(cipher))
    }
}

@Composable
fun VaultUnlockDialog(
    hasBlurBackground: Boolean,
    isDarkTheme: Boolean,
    onUnlocked: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val vault = remember { CredentialVault.getInstance(context) }
    val activity = remember(context) { BiometricPromptHelper.findFragmentActivity(context) }
    val canBiometric = remember(vault.isBiometricEnabled, activity) {
        activity != null && vault.isBiometricEnabled && vault.canUseBiometric(context)
    }

    val passwordState = rememberTextFieldState()
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(passwordState.text) {
        errorMessage = null
    }

    val launchBiometric = {
        if (activity != null) {
            val cipher = vault.prepareBiometricUnlockCipher()
            if (cipher != null) {
                BiometricPromptHelper.authenticateWithCipher(
                    activity = activity,
                    cipher = cipher,
                    title = resources.getString(R.string.vault_biometric_prompt_title),
                    subtitle = resources.getString(R.string.vault_biometric_unlock_subtitle),
                    negativeButtonText = resources.getString(R.string.vault_use_password),
                    onAuthenticated = { authedCipher ->
                        if (vault.unlockWithBiometricCipher(authedCipher)) {
                            onUnlocked()
                        } else {
                            errorMessage = resources.getString(R.string.vault_biometric_failed)
                        }
                    },
                    onError = { msg -> errorMessage = msg },
                )
            } else {
                errorMessage = resources.getString(R.string.vault_biometric_invalidated)
            }
        }
    }

    LaunchedEffect(canBiometric) {
        if (canBiometric) {
            launchBiometric()
        }
    }

    val containerColor = if (hasBlurBackground) {
        if (isDarkTheme) Color(0xFF1E1E1E).copy(alpha = 0.96f) else Color(0xFFF5F5F5).copy(alpha = 0.96f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val textColor = if (hasBlurBackground && isDarkTheme) Color.White else MaterialTheme.colorScheme.onSurface

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = containerColor,
        shape = RoundedCornerShape(28.dp),
        title = {
            Text(
                text = stringResource(R.string.vault_unlock_title),
                fontWeight = FontWeight.Bold,
                color = textColor,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.vault_unlock_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = textColor.copy(alpha = 0.8f),
                )
                OutlinedSecureTextField(
                    state = passwordState,
                    label = { Text(stringResource(R.string.vault_master_password)) },
                    textObfuscationMode = TextObfuscationMode.Hidden,
                    isError = errorMessage != null,
                    modifier = Modifier.fillMaxWidth(),
                )
                errorMessage?.takeIf { it.isNotBlank() }?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (canBiometric) {
                    OutlinedButton(
                        onClick = { launchBiometric() },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(percent = 50),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Fingerprint,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.vault_unlock_with_biometrics))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = passwordState.text.isNotEmpty(),
                onClick = {
                    val chars = passwordState.text.toString().toCharArray()
                    val ok = try {
                        vault.unlockWithPassword(chars)
                    } finally {
                        chars.fill('\u0000')
                    }
                    if (ok) {
                        passwordState.clearText()
                        onUnlocked()
                    } else {
                        errorMessage = resources.getString(R.string.vault_wrong_password)
                    }
                },
                shape = RoundedCornerShape(percent = 50),
            ) {
                Text(stringResource(R.string.vault_unlock_action), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}
