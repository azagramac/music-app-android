package dev.azagra.music.ui.activities

import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.azagra.music.R
import dev.azagra.music.providers.LocalStorageVolume
import dev.azagra.music.providers.ProviderType
import dev.azagra.music.providers.ProvidersManager
import dev.azagra.music.providers.RemoteLibraryRepository
import dev.azagra.music.providers.RemoteProviderConfig
import dev.azagra.music.security.CredentialVault
import dev.azagra.music.security.NetworkSecurityHelper
import dev.azagra.music.security.VaultUnlockDialog
import dev.azagra.music.library.MusicProvider
import dev.azagra.music.tools.PlaybackManager
import dev.azagra.music.tools.SettingsManager
import dev.azagra.music.ui.components.AppBlurBackdrop
import dev.azagra.music.ui.components.BouncySwitch
import dev.azagra.music.ui.theme.MusicTheme
import dev.azagra.music.ui.utils.bounceClick
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class ProvidersActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settingsManager = SettingsManager.getInstance(this)
        enableEdgeToEdge()
        setContent {
            val themeMode = settingsManager.themeMode
            val systemDark = isSystemInDarkTheme()
            val targetDarkTheme = when (themeMode) {
                1 -> false
                2 -> true
                else -> systemDark
            }
            MusicTheme(
                darkTheme = targetDarkTheme,
                useCustomColors = settingsManager.useCustomColors,
                customColorPalette = settingsManager.customColorPalette,
                useAmoledPitchBlack = settingsManager.useAmoledPitchBlack,
            ) {
                ProvidersScreen(onBack = { finish() })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProvidersScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val settingsManager = remember { SettingsManager.getInstance(context) }
    val playbackManager = remember { PlaybackManager.getInstance(context) }
    val providersManager = remember { ProvidersManager.getInstance(context) }
    val musicProvider = remember { MusicProvider(context) }
    val credentialVault = remember { CredentialVault.getInstance(context) }

    val providers by providersManager.providers.collectAsStateWithLifecycle()
    val activeProviderKey by providersManager.activeProviderKey.collectAsStateWithLifecycle()
    val isVaultLocked by credentialVault.isLockedFlow.collectAsStateWithLifecycle()
    val isSensitiveVerified by credentialVault.isSensitiveVerifiedFlow.collectAsStateWithLifecycle()
    val requiresVaultAuth = isVaultLocked || (credentialVault.isEncryptionEnabled && !isSensitiveVerified)
    var showUnlockDialog by remember { mutableStateOf(false) }
    var pendingSensitiveAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val runSensitiveAction: (() -> Unit) -> Unit = { action ->
        if (requiresVaultAuth) {
            pendingSensitiveAction = action
            showUnlockDialog = true
        } else {
            action()
        }
    }
    var splitLocalDevices by remember { mutableStateOf(settingsManager.isSplitLocalDevicesEnabled) }
    val localVolumes = remember(splitLocalDevices) {
        if (splitLocalDevices) musicProvider.getLocalStorageVolumes() else emptyList<LocalStorageVolume>()
    }

    val currentSong = playbackManager.currentSong
    val isDarkTheme = when (settingsManager.themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    val hasBlurBackground = settingsManager.isBlurEnabled &&
        ((isDarkTheme && settingsManager.isBlurDarkMode) || (!isDarkTheme && settingsManager.isBlurLightMode))

    var editingProvider by remember { mutableStateOf<RemoteProviderConfig?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    if (showUnlockDialog) {
        VaultUnlockDialog(
            hasBlurBackground = hasBlurBackground,
            isDarkTheme = isDarkTheme,
            onUnlocked = {
                showUnlockDialog = false
                providersManager.reloadFromVault()
                playbackManager.refreshCredentialsFromVault()
                Toast.makeText(context, resources.getString(R.string.vault_unlocked_toast), Toast.LENGTH_SHORT).show()
                val action = pendingSensitiveAction
                pendingSensitiveAction = null
                action?.invoke()
            },
            onDismiss = {
                showUnlockDialog = false
                pendingSensitiveAction = null
            },
        )
    }

    if (showAddDialog || editingProvider != null) {
        RemoteServerEditorDialog(
            initial = editingProvider,
            hasBlurBackground = hasBlurBackground,
            isDarkTheme = isDarkTheme,
            onDismiss = {
                showAddDialog = false
                editingProvider = null
            },
            onSave = { saved ->
                if (editingProvider != null) {
                    providersManager.updateProvider(saved)
                } else {
                    providersManager.addProvider(saved)
                }
                showAddDialog = false
                editingProvider = null
            }
        )
    }

    AppBlurBackdrop(
        hasBlurBackground = hasBlurBackground,
        isDarkTheme = isDarkTheme,
        currentSong = currentSong,
    ) {
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            containerColor = if (hasBlurBackground && currentSong != null) Color.Transparent else MaterialTheme.colorScheme.surface,
            topBar = {
                LargeTopAppBar(
                    title = {
                        Text(
                            stringResource(R.string.music_providers),
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.headlineLarge,
                            color = if (hasBlurBackground && currentSong != null) Color.White else MaterialTheme.colorScheme.primary
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.bounceClick()
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (hasBlurBackground && currentSong != null) Color.White.copy(alpha = 0.15f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = stringResource(R.string.cd_back),
                                        tint = if (hasBlurBackground && currentSong != null) Color.White else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }
                    },
                    scrollBehavior = scrollBehavior,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = if (hasBlurBackground && currentSong != null) Color.Transparent else MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = if (hasBlurBackground && currentSong != null) Color.Transparent else MaterialTheme.colorScheme.surface,
                        titleContentColor = if (hasBlurBackground && currentSong != null) Color.White else MaterialTheme.colorScheme.onSurface,
                    )
                )
            },
            floatingActionButton = {
                ExtendedFloatingActionButton(
                    onClick = { runSensitiveAction { showAddDialog = true } },
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.add_remote_server)) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .padding(innerPadding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .padding(bottom = 84.dp)
            ) {
                if (isVaultLocked) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp),
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.vault_locked_banner_title),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                Text(
                                    text = stringResource(R.string.vault_locked_banner_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.9f),
                                )
                            }
                            Button(
                                onClick = { showUnlockDialog = true },
                                shape = RoundedCornerShape(percent = 50),
                            ) {
                                Text(stringResource(R.string.vault_unlock_action))
                            }
                        }
                    }
                }

                SettingsSection(title = stringResource(R.string.local_storage_section)) {
                    SettingsPreferenceItem(
                        headlineText = stringResource(R.string.split_local_devices_title),
                        supportingText = stringResource(R.string.split_local_devices_desc),
                        icon = Icons.Default.SdStorage,
                        position = SectionPosition.FIRST,
                        trailingContent = {
                            BouncySwitch(
                                checked = splitLocalDevices,
                                onCheckedChange = { enabled ->
                                    splitLocalDevices = enabled
                                    settingsManager.isSplitLocalDevicesEnabled = enabled
                                    if (!enabled && activeProviderKey.startsWith(ProvidersManager.LOCAL_PREFIX) && activeProviderKey != ProvidersManager.LOCAL_ALL_KEY) {
                                        providersManager.setActiveProvider(ProvidersManager.LOCAL_ALL_KEY)
                                    }
                                },
                                thumbContent = {
                                    Icon(
                                        imageVector = if (splitLocalDevices) Icons.Default.Check else Icons.Default.Close,
                                        contentDescription = null,
                                        modifier = Modifier.size(SwitchDefaults.IconSize)
                                    )
                                }
                            )
                        }
                    )

                    val isAllLocalSelected = activeProviderKey == ProvidersManager.LOCAL_ALL_KEY
                    SettingsPreferenceItem(
                        headlineText = stringResource(R.string.local_storage_all),
                        supportingText = if (isAllLocalSelected) stringResource(R.string.active_provider_label, stringResource(R.string.local_storage_all)) else null,
                        icon = Icons.Default.PhoneAndroid,
                        position = if (localVolumes.isEmpty()) SectionPosition.LAST else SectionPosition.MIDDLE,
                        trailingContent = {
                            RadioButton(
                                selected = isAllLocalSelected,
                                onClick = { providersManager.setActiveProvider(ProvidersManager.LOCAL_ALL_KEY) }
                            )
                        },
                        onClick = { providersManager.setActiveProvider(ProvidersManager.LOCAL_ALL_KEY) }
                    )

                    localVolumes.forEachIndexed { idx, vol ->
                        val key = "${ProvidersManager.LOCAL_PREFIX}${vol.volumeName}"
                        val isSelected = activeProviderKey == key
                        val pos = if (idx == localVolumes.lastIndex) SectionPosition.LAST else SectionPosition.MIDDLE
                        SettingsPreferenceItem(
                            headlineText = vol.displayName,
                            supportingText = vol.volumeName,
                            icon = if (vol.isPrimary) Icons.Default.Storage else Icons.Default.SdStorage,
                            position = pos,
                            trailingContent = {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { providersManager.setActiveProvider(key) }
                                )
                            },
                            onClick = { providersManager.setActiveProvider(key) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                SettingsSection(title = stringResource(R.string.remote_servers_section)) {
                    if (providers.isEmpty()) {
                        SettingsPreferenceItem(
                            headlineText = stringResource(R.string.no_remote_servers),
                            supportingText = stringResource(R.string.music_providers_desc),
                            icon = Icons.Default.Cloud,
                            position = SectionPosition.SINGLE,
                            onClick = { runSensitiveAction { showAddDialog = true } }
                        )
                    } else {
                        providers.forEachIndexed { idx, server ->
                            val key = "${ProvidersManager.REMOTE_PREFIX}${server.id}"
                            val isSelected = activeProviderKey == key
                            val pos = when {
                                providers.size == 1 -> SectionPosition.SINGLE
                                idx == 0 -> SectionPosition.FIRST
                                idx == providers.lastIndex -> SectionPosition.LAST
                                else -> SectionPosition.MIDDLE
                            }
                            SettingsPreferenceItem(
                                headlineText = server.name,
                                supportingText = "${server.type.name} • ${server.url}",
                                icon = Icons.Default.Cloud,
                                position = pos,
                                trailingContent = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = {
                                            runSensitiveAction { editingProvider = server }
                                        }) {
                                            Icon(
                                                Icons.Default.Edit,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                                tint = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(onClick = {
                                            runSensitiveAction { providersManager.deleteProvider(server.id) }
                                        }) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                        RadioButton(
                                            selected = isSelected,
                                            onClick = { providersManager.setActiveProvider(key) }
                                        )
                                    }
                                },
                                onClick = { providersManager.setActiveProvider(key) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteServerEditorDialog(
    initial: RemoteProviderConfig?,
    hasBlurBackground: Boolean,
    isDarkTheme: Boolean,
    onDismiss: () -> Unit,
    onSave: (RemoteProviderConfig) -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var selectedType by remember { mutableStateOf(initial?.type ?: ProviderType.SUBSONIC) }
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var url by remember { mutableStateOf(initial?.url ?: "") }
    var username by remember { mutableStateOf(initial?.username ?: "") }
    val passwordState = rememberTextFieldState(initial?.password ?: "")
    var useLegacyAuth by remember { mutableStateOf(initial?.useLegacyAuth ?: false) }
    var showLegacyAuthWarning by remember { mutableStateOf(false) }
    var testStatus by remember { mutableStateOf<String?>(null) }
    var isTesting by remember { mutableStateOf(false) }

    val isHttp = NetworkSecurityHelper.isHttpUrl(url)
    val isPublicHttp = NetworkSecurityHelper.isPublicHttpUrl(url)

    if (showLegacyAuthWarning) {
        AlertDialog(
            onDismissRequest = { showLegacyAuthWarning = false },
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = stringResource(R.string.subsonic_legacy_auth_warning_title),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error,
                )
            },
            text = {
                Text(text = stringResource(R.string.subsonic_legacy_auth_warning_msg))
            },
            confirmButton = {
                Button(
                    onClick = {
                        useLegacyAuth = true
                        showLegacyAuthWarning = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(R.string.subsonic_legacy_auth_enable_anyway))
                }
            },
            dismissButton = {
                TextButton(onClick = { showLegacyAuthWarning = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    val containerBg = if (hasBlurBackground) {
        if (isDarkTheme) Color(0xFF1E1E1E).copy(alpha = 0.96f) else Color(0xFFF5F5F5).copy(alpha = 0.96f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val titleColor = if (hasBlurBackground && isDarkTheme) Color.White else MaterialTheme.colorScheme.onSurface

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = containerBg,
        shape = RoundedCornerShape(28.dp),
        title = {
            Text(
                text = stringResource(if (initial == null) R.string.add_remote_server else R.string.edit_remote_server),
                fontWeight = FontWeight.Bold,
                color = titleColor,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.server_type),
                    style = MaterialTheme.typography.labelMedium,
                    color = titleColor.copy(alpha = 0.8f),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ProviderType.entries.forEach { type ->
                        val selected = selectedType == type
                        FilterChip(
                            selected = selected,
                            onClick = { selectedType = type },
                            label = {
                                Text(
                                    text = when (type) {
                                        ProviderType.SUBSONIC -> "Subsonic"
                                        ProviderType.JELLYFIN -> "Jellyfin"
                                        ProviderType.AMPACHE -> "Ampache"
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.server_name)) },
                    placeholder = { Text(selectedType.name.lowercase().replaceFirstChar { it.uppercase() }) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.server_url)) },
                    placeholder = { Text(selectedType.defaultPortHint) },
                    singleLine = true,
                    isError = isPublicHttp,
                    modifier = Modifier.fillMaxWidth()
                )
                if (isHttp) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isPublicHttp) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            Color(0xFFFFB300).copy(alpha = 0.18f)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = if (isPublicHttp) MaterialTheme.colorScheme.error else Color(0xFFFFA000),
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(
                                    if (isPublicHttp) R.string.http_public_blocked else R.string.http_local_warning
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isPublicHttp) MaterialTheme.colorScheme.onErrorContainer else titleColor,
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(R.string.server_username)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedSecureTextField(
                    state = passwordState,
                    label = { Text(stringResource(R.string.server_password)) },
                    textObfuscationMode = TextObfuscationMode.Hidden,
                    modifier = Modifier.fillMaxWidth()
                )

                if (selectedType == ProviderType.SUBSONIC) {
                    val onToggleLegacy = { target: Boolean ->
                        if (target && !useLegacyAuth) {
                            showLegacyAuthWarning = true
                        } else {
                            useLegacyAuth = false
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onToggleLegacy(!useLegacyAuth) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = useLegacyAuth, onCheckedChange = onToggleLegacy)
                        Text(
                            text = stringResource(R.string.subsonic_legacy_auth),
                            style = MaterialTheme.typography.bodySmall,
                            color = titleColor,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    OutlinedButton(
                        enabled = !isTesting && url.isNotBlank() && !isPublicHttp,
                        onClick = {
                            scope.launch {
                                isTesting = true
                                testStatus = resources.getString(R.string.testing_connection)
                                val candidate = RemoteProviderConfig(
                                    id = initial?.id ?: java.util.UUID.randomUUID().toString(),
                                    type = selectedType,
                                    name = name.ifBlank { selectedType.name },
                                    url = ProvidersManager.normalizeUrl(url),
                                    username = username.trim(),
                                    password = passwordState.text.toString(),
                                    useLegacyAuth = useLegacyAuth,
                                )
                                val res = RemoteLibraryRepository.testConnection(context, candidate)
                                isTesting = false
                                testStatus = res.fold(
                                    onSuccess = { info -> resources.getString(R.string.connection_ok, info) },
                                    onFailure = { err -> resources.getString(R.string.connection_failed, err.message ?: "Error") }
                                )
                            }
                        },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                    ) {
                        Text(stringResource(R.string.test_connection))
                    }
                }

                testStatus?.takeIf { it.isNotBlank() }?.let { status ->
                    Text(
                        text = status,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (status.startsWith("Error") || status.startsWith("Connection failed")) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = url.isNotBlank() && username.isNotBlank() && !isPublicHttp,
                onClick = {
                    val saved = (initial ?: RemoteProviderConfig(
                        type = selectedType,
                        name = "",
                        url = "",
                        username = "",
                        password = "",
                    )).copy(
                        type = selectedType,
                        name = name.trim().ifBlank { selectedType.name },
                        url = ProvidersManager.normalizeUrl(url),
                        username = username.trim(),
                        password = passwordState.text.toString(),
                        useLegacyAuth = useLegacyAuth,
                    )
                    onSave(saved)
                    Toast.makeText(context, saved.name, Toast.LENGTH_SHORT).show()
                },
                shape = RoundedCornerShape(percent = 50),
            ) {
                Text(stringResource(R.string.save), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
