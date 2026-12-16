package com.nova.downloader.feature.vault

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.os.ext.SdkExtensions
import android.provider.MediaStore
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.draw.clip
import androidx.biometric.BiometricManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nova.downloader.R
import com.nova.downloader.core.common.NovaFormatters
import com.nova.downloader.core.designsystem.LocalNovaDarkTheme
import com.nova.downloader.core.designsystem.LocalReduceMotion
import com.nova.downloader.core.designsystem.NovaMediaInk
import com.nova.downloader.core.designsystem.NovaMediaStage
import com.nova.downloader.core.designsystem.NovaNightInk
import com.nova.downloader.core.designsystem.NovaObsidian
import com.nova.downloader.core.designsystem.NovaPapaya
import com.nova.downloader.core.designsystem.NovaSecureWindowEffect
import com.nova.downloader.core.designsystem.NovaSerifDisplay
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.NovaStatMetricSmall
import com.nova.downloader.core.designsystem.components.NovaAlertDialog
import com.nova.downloader.core.designsystem.components.NovaEmptyArt
import com.nova.downloader.core.designsystem.components.NovaEmptyArtKind
import com.nova.downloader.core.designsystem.components.NovaGhostCard
import com.nova.downloader.core.designsystem.components.NovaIndeterminateProgressBar
import com.nova.downloader.core.designsystem.components.NovaMicroCaptionText
import com.nova.downloader.core.designsystem.components.NovaProgressBar
import com.nova.downloader.core.designsystem.components.NovaPulseRing
import com.nova.downloader.core.designsystem.components.NovaThumbnail
import com.nova.downloader.core.designsystem.components.novaDialogButtonColors
import com.nova.downloader.core.designsystem.components.novaPressScale
import com.nova.downloader.core.designsystem.novaAccentText
import com.nova.downloader.core.designsystem.novaBoneCanvas
import com.nova.downloader.core.designsystem.novaClayWell
import com.nova.downloader.core.designsystem.novaErrorInk
import com.nova.downloader.core.designsystem.novaObsidian
import com.nova.downloader.core.designsystem.novaOnObsidian
import com.nova.downloader.core.designsystem.novaPapaya
import com.nova.downloader.core.designsystem.novaPapayaFill
import com.nova.downloader.core.designsystem.novaPapayaInk
import com.nova.downloader.core.designsystem.novaTextSecondary
import com.nova.downloader.core.designsystem.novaThumbContainer
import com.nova.downloader.core.model.LibraryItem
import com.nova.downloader.core.vault.VaultAuthMode
import com.nova.downloader.core.vault.VaultGalleryImportProgress
import com.nova.downloader.core.vault.VaultGalleryImportResult
import com.nova.downloader.core.vault.VaultImportItemOutcome
import com.nova.downloader.core.vault.VaultImportItemStatus
import com.nova.downloader.core.vault.VaultSessionState
import com.nova.downloader.core.vault.VaultState
import com.nova.downloader.core.vault.crypto.RecoveryCode
import com.nova.downloader.core.vault.crypto.VaultThumbnailDecoder
import kotlinx.coroutines.delay

/** Hero-card radius (kit `rounded-xl`) for the inverted obsidian focal cards. */
private val VaultHeroShape = RoundedCornerShape(24.dp)

/** What a completed OS device-credential prompt should do when it returns. */
private enum class VaultCredentialAction { UNLOCK, LEGACY_UNLOCK, L1_RESET_PIN, ATTACH_L1 }

/** Which in-screen PIN creation flow is currently active. */
private enum class VaultPinFlow { NONE, CREATE_NEW, UPGRADE_V1 }

/**
 * Vault (SnapTube Safe Box, re-designed NOVA-native): completed downloads
 * moved out of public storage live here.
 *
 * B1 has three honest states, all derived from `envelope.v1` and Room:
 *  - UNINITIALIZED with no legacy rows: offer encrypted setup. Without a
 *    secure keyguard setup is refused, because the key is bound to it.
 *  - READY locked/unlocked: the Tink keyset lives only in [VaultSession].
 *    Unlocking confirms the device credential, then unwraps with the
 *    auth-bound Keystore key. A changed screen lock falls back to the
 *    display-once recovery code.
 *  - BROKEN: reset only. A corrupt envelope is never re-created silently.
 *
 * Legacy PLAIN_V1 rows keep the V1 flow (device credential per visit) until
 * the automatic migration re-encrypts them. Copy that promises otherwise is
 * a bug.
 */
@Composable
fun VaultScreen(
    onBack: () -> Unit = {},
    onOpenLibrary: () -> Unit = {},
    onPlay: (LibraryItem) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: VaultViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val items by viewModel.items.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val sessionState by viewModel.sessionState.collectAsStateWithLifecycle()
    val vaultingIds by viewModel.vaultingIds.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val messageStamp by viewModel.messageStamp.collectAsStateWithLifecycle()
    val recoveryCode by viewModel.recoveryCode.collectAsStateWithLifecycle()
    val recoveryRequired by viewModel.recoveryRequired.collectAsStateWithLifecycle()
    val recoveryError by viewModel.recoveryError.collectAsStateWithLifecycle()
    val recoveryCheck by viewModel.recoveryCheck.collectAsStateWithLifecycle()
    val migration by viewModel.migration.collectAsStateWithLifecycle()
    val working by viewModel.working.collectAsStateWithLifecycle()
    val pinFeedback by viewModel.pinFeedback.collectAsStateWithLifecycle()
    val pinActionOutcome by viewModel.pinActionOutcome.collectAsStateWithLifecycle()
    val imagePreview by viewModel.imagePreview.collectAsStateWithLifecycle()
    val backupError by viewModel.backupError.collectAsStateWithLifecycle()
    val importProgress by viewModel.importProgress.collectAsStateWithLifecycle()
    val importResultDialog by viewModel.importResultDialog.collectAsStateWithLifecycle()
    val thumbnails by viewModel.thumbnails.collectAsStateWithLifecycle()

    var legacyUnlocked by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<LibraryItem?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var showRecoveryEntry by remember { mutableStateOf(false) }
    var showSecurityDialog by remember { mutableStateOf(false) }
    var showChangePinDialog by remember { mutableStateOf(false) }
    var showRegenerateRecoveryPinDialog by remember { mutableStateOf(false) }
    var showL1ResetPinDialog by remember { mutableStateOf(false) }
    var showAttachL1PinDialog by remember { mutableStateOf(false) }
    var pendingBackupExportUri by remember { mutableStateOf<Uri?>(null) }
    var pendingBackupRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var pendingOriginalDeleteConsent by remember {
        mutableStateOf<VaultGalleryDeleter.Preparation.LaunchSystemConfirm?>(null)
    }
    var pendingLegacyWriteDeleteItems by remember { mutableStateOf<List<VaultImportItemOutcome>?>(null) }
    var showManualGalleryDeleteDialog by remember { mutableStateOf(false) }
    var pinFlow by remember { mutableStateOf(VaultPinFlow.NONE) }
    var pinBufferResetToken by remember { mutableIntStateOf(0) }
    var credentialAction by remember { mutableStateOf<VaultCredentialAction?>(null) }
    var gate by remember {
        mutableStateOf(runCatching { vaultGateCapability(context) }.getOrDefault(VaultGate.UNPROTECTED))
    }

    VaultSecureWindowEffect()

    BackHandler(enabled = pinFlow != VaultPinFlow.NONE) {
        pinFlow = VaultPinFlow.NONE
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                gate = runCatching { vaultGateCapability(context) }.getOrDefault(VaultGate.UNPROTECTED)
                viewModel.refresh()
            } else if (event == Lifecycle.Event.ON_STOP) {
                legacyUnlocked = false
                pendingDelete = null
                viewModel.closeImagePreview()
                viewModel.clearThumbnails()
                pinBufferResetToken += 1
                showChangePinDialog = false
                showRegenerateRecoveryPinDialog = false
                showL1ResetPinDialog = false
                showAttachL1PinDialog = false
                pendingBackupExportUri = null
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val confirmCredential = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        viewModel.onSystemSheetReturned()
        val action = credentialAction
        credentialAction = null
        if (result.resultCode == Activity.RESULT_OK) {
            when (action) {
                VaultCredentialAction.UNLOCK -> viewModel.unlockWithKeystore()
                VaultCredentialAction.LEGACY_UNLOCK -> legacyUnlocked = true
                VaultCredentialAction.L1_RESET_PIN -> showL1ResetPinDialog = true
                VaultCredentialAction.ATTACH_L1 -> {
                    viewModel.clearPinActionOutcome()
                    showAttachL1PinDialog = true
                }
                null -> Unit
            }
        }
    }

    val maxGalleryPickItems = remember { galleryMaxItemsCap() }

    val documentFallbackGalleryPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        viewModel.onSystemSheetReturned()
        if (uris.isNotEmpty()) viewModel.importGalleryMedia(uris)
    }

    val galleryPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = maxGalleryPickItems)
    ) { uris ->
        viewModel.onSystemSheetReturned()
        if (uris.isNotEmpty()) viewModel.importGalleryMedia(uris)
    }

    val createBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        viewModel.onSystemSheetReturned()
        if (uri != null) {
            viewModel.clearPinActionOutcome()
            pendingBackupExportUri = uri
        }
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        viewModel.onSystemSheetReturned()
        if (uri != null) {
            viewModel.clearBackupError()
            viewModel.clearPinActionOutcome()
            pendingBackupRestoreUri = uri
        }
    }

    lateinit var handleDeletePreparation: (VaultGalleryDeleter.Preparation) -> Unit

    val deleteConsentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onSystemSheetReturned()
        val current = pendingOriginalDeleteConsent
        pendingOriginalDeleteConsent = null
        if (current == null) return@rememberLauncherForActivityResult
        val consented = result.resultCode == Activity.RESULT_OK
        when (current.strategy) {
            VaultGalleryDeleter.Strategy.MEDIA_STORE_BATCH -> {
                viewModel.reportOriginalDeleteOutcome(
                    if (consented) R.string.vault_gallery_delete_done
                    else R.string.vault_gallery_delete_kept
                )
            }
            VaultGalleryDeleter.Strategy.API29_RECOVERABLE -> {
                val next = VaultGalleryDeleter.continueApi29Queue(
                    context = context,
                    remainingQueue = current.remainingQueue,
                    consentGranted = consented,
                    deletedSoFar = current.deletedSoFar,
                    skippedSoFar = current.skippedOrFailedSoFar
                )
                handleDeletePreparation(next)
            }
        }
    }

    handleDeletePreparation = { preparation ->
        when (preparation) {
            is VaultGalleryDeleter.Preparation.LaunchSystemConfirm -> {
                pendingOriginalDeleteConsent = preparation
                viewModel.onSystemSheetLaunching()
                runCatching {
                    deleteConsentLauncher.launch(
                        IntentSenderRequest.Builder(preparation.intentSender).build()
                    )
                }.onFailure {
                    viewModel.onSystemSheetReturned()
                    pendingOriginalDeleteConsent = null
                    showManualGalleryDeleteDialog = true
                }
            }
            is VaultGalleryDeleter.Preparation.Completed -> {
                viewModel.reportOriginalDeleteOutcome(
                    if (preparation.deleted > 0) R.string.vault_gallery_delete_done
                    else R.string.vault_gallery_delete_kept
                )
            }
            VaultGalleryDeleter.Preparation.NeedsLegacyWritePermission -> Unit
            VaultGalleryDeleter.Preparation.RequiresManualGalleryDelete -> {
                showManualGalleryDeleteDialog = true
            }
        }
    }

    val legacyWritePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onSystemSheetReturned()
        val pending = pendingLegacyWriteDeleteItems
        pendingLegacyWriteDeleteItems = null
        if (granted && pending != null) {
            handleDeletePreparation(VaultGalleryDeleter.prepare(context, pending))
        } else {
            showManualGalleryDeleteDialog = true
        }
    }

    fun startDeleteOriginals(itemsToDelete: List<VaultImportItemOutcome>) {
        if (itemsToDelete.isEmpty()) return
        val preparation = VaultGalleryDeleter.prepare(context, itemsToDelete)
        if (preparation is VaultGalleryDeleter.Preparation.NeedsLegacyWritePermission) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                pendingLegacyWriteDeleteItems = itemsToDelete
                viewModel.onSystemSheetLaunching()
                runCatching {
                    legacyWritePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }.onFailure {
                    viewModel.onSystemSheetReturned()
                    pendingLegacyWriteDeleteItems = null
                    showManualGalleryDeleteDialog = true
                }
            } else {
                showManualGalleryDeleteDialog = true
            }
        } else {
            handleDeletePreparation(preparation)
        }
    }

    fun launchGalleryPicker() {
        val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
        viewModel.onSystemSheetLaunching()
        runCatching { galleryPicker.launch(request) }
            .onFailure {
                runCatching { documentFallbackGalleryPicker.launch(arrayOf("image/*", "video/*")) }
                    .onFailure { viewModel.onSystemSheetReturned() }
            }
    }

    fun requestCredential(action: VaultCredentialAction) {
        if (gate == VaultGate.UNPROTECTED) return
        val intent = deviceCredentialIntent(context)
        if (intent == null) {
            gate = VaultGate.UNPROTECTED
            return
        }
        credentialAction = action
        if (action == VaultCredentialAction.ATTACH_L1) {
            viewModel.onSystemSheetLaunching()
        }
        runCatching { confirmCredential.launch(intent) }
            .onFailure {
                viewModel.onSystemSheetReturned()
                credentialAction = null
            }
    }

    LaunchedEffect(sessionState) {
        if (sessionState == VaultSessionState.UNLOCKED) {
            showRecoveryEntry = false
            showL1ResetPinDialog = false
            pendingBackupRestoreUri = null
            pinFlow = VaultPinFlow.NONE
        } else {
            showSecurityDialog = false
            showChangePinDialog = false
            showRegenerateRecoveryPinDialog = false
            showAttachL1PinDialog = false
            pendingBackupExportUri = null
            viewModel.closeImagePreview()
        }
    }

    if (showRecoveryEntry || recoveryRequired) {
        if (status.authMode == VaultAuthMode.PIN_V2) {
            VaultRecoveryResetPinDialog(
                error = recoveryError,
                busy = working,
                failedUnlock = recoveryRequired,
                onSubmit = viewModel::unlockWithRecoveryAndResetPin,
                onEdit = viewModel::clearRecoveryError,
                onDismiss = {
                    showRecoveryEntry = false
                    viewModel.dismissRecovery()
                }
            )
        } else {
            VaultRecoveryEntryDialog(
                error = recoveryError,
                busy = working,
                failedUnlock = recoveryRequired,
                onSubmit = viewModel::unlockWithRecovery,
                onEdit = viewModel::clearRecoveryError,
                onDismiss = {
                    showRecoveryEntry = false
                    viewModel.dismissRecovery()
                }
            )
        }
    }

    recoveryCode?.let { code ->
        VaultRecoveryDisplayDialog(
            code = code,
            isPinVault = status.authMode == VaultAuthMode.PIN_V2,
            onDone = viewModel::acknowledgeRecoveryCode
        )
    }

    if (showSecurityDialog) {
        VaultSecurityDialog(
            authMode = status.authMode,
            check = recoveryCheck,
            busy = working,
            onChangePin = {
                showSecurityDialog = false
                viewModel.clearPinActionOutcome()
                showChangePinDialog = true
            },
            onUpgradeToPin = {
                showSecurityDialog = false
                pinFlow = VaultPinFlow.UPGRADE_V1
            },
            onVerifyRecovery = viewModel::verifyRecoveryCode,
            onClearCheck = viewModel::clearRecoveryCheck,
            onRegenerateRecovery = {
                showSecurityDialog = false
                if (status.authMode == VaultAuthMode.PIN_V2) {
                    viewModel.clearPinActionOutcome()
                    showRegenerateRecoveryPinDialog = true
                } else {
                    viewModel.regenerateRecoveryCode()
                }
            },
            onDismiss = {
                showSecurityDialog = false
                viewModel.clearRecoveryCheck()
            },
            hasL1SystemLock = status.hasL1SystemLock,
            canAttachL1SystemLock = gate == VaultGate.LOCKED,
            onAttachL1SystemLock = {
                showSecurityDialog = false
                requestCredential(VaultCredentialAction.ATTACH_L1)
            },
            onExportBackup = {
                showSecurityDialog = false
                viewModel.onSystemSheetLaunching()
                runCatching { createBackupLauncher.launch("nova-vault-backup.novabak") }
                    .onFailure { viewModel.onSystemSheetReturned() }
            }
        )
    }

    if (showL1ResetPinDialog) {
        VaultL1ResetPinDialog(
            busy = working,
            onSubmit = viewModel::unlockWithL1AndResetPin,
            onDismiss = { showL1ResetPinDialog = false }
        )
    }

    if (showAttachL1PinDialog) {
        VaultConfirmPinActionDialog(
            title = stringResource(R.string.vault_l1_attach_pin_title),
            text = stringResource(R.string.vault_l1_attach_pin_text),
            confirmLabel = stringResource(R.string.vault_l1_add_action),
            busy = working,
            feedback = pinFeedback,
            outcome = pinActionOutcome,
            onSubmit = viewModel::attachL1WithPin,
            onEdit = viewModel::clearPinError,
            onDismiss = {
                showAttachL1PinDialog = false
                viewModel.clearPinActionOutcome()
            }
        )
    }

    pendingBackupExportUri?.let { exportUri ->
        VaultConfirmPinActionDialog(
            title = stringResource(R.string.vault_backup_export_pin_title),
            text = stringResource(R.string.vault_backup_export_pin_text),
            confirmLabel = stringResource(R.string.vault_backup_export_confirm),
            busy = working,
            feedback = pinFeedback,
            outcome = pinActionOutcome,
            onSubmit = { pin -> viewModel.exportBackup(exportUri, context.contentResolver, pin) },
            onEdit = viewModel::clearPinError,
            onDismiss = {
                pendingBackupExportUri = null
                viewModel.clearPinActionOutcome()
            }
        )
    }

    pendingBackupRestoreUri?.let { restoreUri ->
        VaultRestoreBackupDialog(
            errorRes = backupError,
            busy = working,
            outcome = pinActionOutcome,
            onSubmit = { code, newPin ->
                viewModel.restoreBackup(restoreUri, context.contentResolver, code, newPin)
            },
            onEdit = viewModel::clearBackupError,
            onDismiss = {
                pendingBackupRestoreUri = null
                viewModel.clearBackupError()
                viewModel.clearPinActionOutcome()
            }
        )
    }

    imagePreview?.let { preview ->
        VaultPhotoViewerDialog(
            preview = preview,
            onDismiss = viewModel::closeImagePreview
        )
    }

    importProgress?.let { progress ->
        VaultGalleryImportProgressDialog(
            progress = progress,
            onCancel = viewModel::cancelGalleryImport
        )
    }

    importResultDialog?.let { result ->
        VaultGalleryImportResultDialog(
            result = result,
            onDeleteOriginals = { committed ->
                viewModel.dismissImportResult()
                startDeleteOriginals(committed)
            },
            onDismiss = viewModel::dismissImportResult
        )
    }

    if (showManualGalleryDeleteDialog) {
        NovaAlertDialog(
            onDismissRequest = { showManualGalleryDeleteDialog = false },
            title = { Text(stringResource(R.string.vault_gallery_manual_delete_title)) },
            text = { Text(stringResource(R.string.vault_gallery_manual_delete_body)) },
            confirmButton = {
                TextButton(
                    onClick = { showManualGalleryDeleteDialog = false },
                    colors = novaDialogButtonColors()
                ) {
                    Text(stringResource(R.string.vault_gallery_close))
                }
            }
        )
    }

    if (showChangePinDialog) {
        VaultChangePinDialog(
            busy = working,
            feedback = pinFeedback,
            outcome = pinActionOutcome,
            onSubmit = viewModel::changePin,
            onEdit = viewModel::clearPinError,
            onDismiss = {
                showChangePinDialog = false
                viewModel.clearPinActionOutcome()
            }
        )
    }

    if (showRegenerateRecoveryPinDialog) {
        VaultRegenerateRecoveryPinDialog(
            busy = working,
            feedback = pinFeedback,
            outcome = pinActionOutcome,
            onSubmit = viewModel::regenerateRecoveryCodeWithPin,
            onEdit = viewModel::clearPinError,
            onDismiss = {
                showRegenerateRecoveryPinDialog = false
                viewModel.clearPinActionOutcome()
            }
        )
    }

    if (confirmReset) {
        NovaAlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(stringResource(R.string.vault_reset_confirm_title)) },
            text = { Text(stringResource(R.string.vault_reset_confirm_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmReset = false
                        viewModel.resetBrokenVault()
                    },
                    colors = novaDialogButtonColors(destructive = true)
                ) { Text(stringResource(R.string.vault_reset)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmReset = false },
                    colors = novaDialogButtonColors()
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    pendingDelete?.let { target ->
        NovaAlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.vault_delete_title)) },
            text = { Text(stringResource(R.string.vault_delete_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        viewModel.delete(target.id)
                    },
                    colors = novaDialogButtonColors(destructive = true)
                ) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDelete = null },
                    colors = novaDialogButtonColors()
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    val hasItems = items.isNotEmpty()
    val legacyOnly = status.state == VaultState.UNINITIALIZED && status.legacyPlainCount > 0
    val legacyOpen = legacyUnlocked || gate == VaultGate.UNPROTECTED
    val encryptedUnlocked = sessionState == VaultSessionState.UNLOCKED && recoveryCode == null

    Column(
        modifier
            .fillMaxSize()
            .background(novaBoneCanvas())
    ) {
        VaultHeader(
            title = stringResource(R.string.vault_title),
            onBack = {
                if (pinFlow == VaultPinFlow.UPGRADE_V1) {
                    pinFlow = VaultPinFlow.NONE
                } else {
                    viewModel.cancelPendingMoveIfLocked()
                    onBack()
                }
            },
            onAddFromGallery = if (encryptedUnlocked) ::launchGalleryPicker else null,
            onManageRecovery = if (encryptedUnlocked) {
                { showSecurityDialog = true }
            } else {
                null
            },
            onLock = if (encryptedUnlocked) viewModel::lock else null
        )
        VaultStatusBanner(
            message = message,
            stamp = messageStamp,
            onConsume = viewModel::consumeMessage
        )
        when {
            status.state == VaultState.BROKEN -> VaultBrokenContent(
                showUninstallWarning = hasItems,
                onReset = { confirmReset = true },
                modifier = Modifier.weight(1f)
            )

            pinFlow == VaultPinFlow.CREATE_NEW -> VaultPinSetupPadContent(
                busy = working,
                resetToken = pinBufferResetToken,
                onSubmitPin = viewModel::setUpVaultWithPin,
                onCancel = { pinFlow = VaultPinFlow.NONE },
                modifier = Modifier.weight(1f)
            )

            pinFlow == VaultPinFlow.UPGRADE_V1 && encryptedUnlocked -> VaultPinSetupPadContent(
                busy = working,
                resetToken = pinBufferResetToken,
                onSubmitPin = { newPin ->
                    viewModel.upgradeCredentialVaultToPin(newPin)
                    pinFlow = VaultPinFlow.NONE
                },
                onCancel = { pinFlow = VaultPinFlow.NONE },
                modifier = Modifier.weight(1f)
            )

            recoveryCode != null && sessionState == VaultSessionState.UNLOCKED ->
                VaultPinSetupHero(
                    busy = true,
                    onStartSetup = {},
                    modifier = Modifier.weight(1f)
                )

            status.state == VaultState.READY && !encryptedUnlocked &&
                status.authMode == VaultAuthMode.PIN_V2 -> VaultPinUnlockContent(
                    busy = working,
                    feedback = pinFeedback,
                    showUninstallWarning = hasItems,
                    clearDigitsToken = pinBufferResetToken,
                    onSubmitPin = viewModel::unlockWithPin,
                    onEditPin = viewModel::clearPinError,
                    onForgotPin = { showRecoveryEntry = true },
                    hasL1SystemLock = status.hasL1SystemLock && gate == VaultGate.LOCKED,
                    onUnlockWithL1 = { requestCredential(VaultCredentialAction.L1_RESET_PIN) },
                    modifier = Modifier.weight(1f)
                )

            status.state == VaultState.READY && !encryptedUnlocked -> VaultLockedContent(
                onUnlock = { requestCredential(VaultCredentialAction.UNLOCK) },
                onUseRecoveryCode = { showRecoveryEntry = true },
                unprotected = gate == VaultGate.UNPROTECTED,
                showUninstallWarning = hasItems,
                modifier = Modifier.weight(1f)
            )

            status.state == VaultState.READY -> VaultContent(
                items = items,
                thumbnails = thumbnails,
                onRequestThumbnail = viewModel::requestThumbnail,
                unprotected = status.authMode == VaultAuthMode.DEVICE_CREDENTIAL_V1 &&
                    gate == VaultGate.UNPROTECTED,
                busyIds = vaultingIds,
                migration = migration,
                legacyMode = false,
                canSetUp = false,
                onRestore = viewModel::restore,
                onRequestDelete = { pendingDelete = it },
                onOpenDownloads = onOpenLibrary,
                onAddFromGallery = ::launchGalleryPicker,
                onPlay = { item ->
                    if (item.isImage) viewModel.openImagePreview(item) else onPlay(item)
                },
                onSetUp = {},
                modifier = Modifier.weight(1f)
            )

            legacyOnly && !legacyOpen -> VaultLockedContent(
                onUnlock = { requestCredential(VaultCredentialAction.LEGACY_UNLOCK) },
                onUseRecoveryCode = null,
                unprotected = gate == VaultGate.UNPROTECTED,
                showUninstallWarning = hasItems,
                legacy = true,
                modifier = Modifier.weight(1f)
            )

            legacyOnly -> VaultContent(
                items = items,
                thumbnails = emptyMap(),
                onRequestThumbnail = {},
                unprotected = gate == VaultGate.UNPROTECTED,
                busyIds = vaultingIds,
                migration = null,
                legacyMode = true,
                canSetUp = true,
                onRestore = viewModel::restore,
                onRequestDelete = { pendingDelete = it },
                onOpenDownloads = onOpenLibrary,
                onAddFromGallery = null,
                onPlay = onPlay,
                onSetUp = { pinFlow = VaultPinFlow.CREATE_NEW },
                modifier = Modifier.weight(1f)
            )

            else -> VaultPinSetupHero(
                busy = working,
                onStartSetup = { pinFlow = VaultPinFlow.CREATE_NEW },
                onRestoreBackup = {
                    viewModel.onSystemSheetLaunching()
                    runCatching { openBackupLauncher.launch(arrayOf("*/*")) }
                        .onFailure { viewModel.onSystemSheetReturned() }
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** Keep vault frames out of screenshots and Android's recent-app preview. */
@Composable
internal fun VaultSecureWindowEffect() {
    NovaSecureWindowEffect()
}

/** Editorial header with a real 48dp back affordance and optional lock. */
@Composable
private fun VaultHeader(
    title: String,
    onBack: () -> Unit,
    onAddFromGallery: (() -> Unit)? = null,
    onManageRecovery: (() -> Unit)? = null,
    onLock: (() -> Unit)? = null
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = NovaSpacing.screenMargin)
            .padding(top = NovaSpacing.md)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.settings_back),
                    tint = vaultInk()
                )
            }
            Spacer(Modifier.width(NovaSpacing.xs))
            Column(Modifier.weight(1f)) {
                NovaMicroCaptionText(
                    text = stringResource(R.string.neo_rest_vault_eyebrow),
                    color = novaAccentText()
                )
                Text(
                    text = title,
                    style = NovaSerifDisplay,
                    color = vaultInk(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (onAddFromGallery != null) {
                IconButton(onClick = onAddFromGallery, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.AddPhotoAlternate,
                        contentDescription = stringResource(R.string.vault_gallery_add),
                        tint = vaultInk()
                    )
                }
            }
            if (onManageRecovery != null) {
                IconButton(onClick = onManageRecovery, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Security,
                        contentDescription = stringResource(R.string.vault_recovery_manage),
                        tint = vaultInk()
                    )
                }
            }
            if (onLock != null) {
                IconButton(onClick = onLock, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = stringResource(R.string.vault_lock_now),
                        tint = vaultInk()
                    )
                }
            }
        }
    }
}

/** Full-height lock face: nothing about the contents is revealed while locked. */
@Composable
private fun VaultLockedContent(
    onUnlock: () -> Unit,
    onUseRecoveryCode: (() -> Unit)?,
    unprotected: Boolean,
    showUninstallWarning: Boolean,
    legacy: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = NovaSpacing.screenMargin, vertical = NovaSpacing.md),
        verticalArrangement = Arrangement.Center
    ) {
        // Inverted obsidian focal card — the kit's private-vault pattern.
        Box(
            Modifier
                .fillMaxWidth()
                .background(novaObsidian(), VaultHeroShape)
                .padding(NovaSpacing.modulePadding)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier.size(120.dp),
                    contentAlignment = Alignment.Center
                ) {
                    NovaPulseRing(
                        modifier = Modifier.fillMaxSize(),
                        color = NovaPapaya
                    )
                    Surface(
                        shape = CircleShape,
                        color = vaultObsidianWell(),
                        modifier = Modifier.size(88.dp)
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = NovaPapaya,
                                modifier = Modifier.size(40.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(NovaSpacing.md))
                NovaMicroCaptionText(
                    text = stringResource(R.string.neo_rest_vault_locked_label),
                    color = novaOnObsidian().copy(alpha = 0.72f)
                )
                Spacer(Modifier.height(NovaSpacing.xs))
                Text(
                    text = stringResource(R.string.vault_locked_title),
                    style = NovaSerifDisplay,
                    color = novaOnObsidian(),
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(NovaSpacing.xs))
                Text(
                    text = if (unprotected) {
                        stringResource(R.string.vault_no_lock_note)
                    } else if (legacy) {
                        stringResource(R.string.vault_legacy_locked_subtitle)
                    } else {
                        stringResource(R.string.vault_locked_subtitle)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = novaOnObsidian().copy(alpha = 0.8f),
                    textAlign = TextAlign.Center,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(NovaSpacing.xl))
                if (unprotected) {
                    VaultPapayaCta(
                        text = stringResource(R.string.vault_open_security),
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                    )
                } else {
                    VaultPapayaCta(
                        text = stringResource(R.string.vault_unlock),
                        onClick = onUnlock,
                        leadingIcon = Icons.Rounded.LockOpen
                    )
                }
                if (onUseRecoveryCode != null) {
                    Spacer(Modifier.height(NovaSpacing.xs))
                    TextButton(onClick = onUseRecoveryCode) {
                        Text(
                            text = stringResource(R.string.vault_recovery_use_code),
                            color = NovaPapaya,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
        if (showUninstallWarning) {
            Spacer(Modifier.height(NovaSpacing.md))
            UninstallWarningNote()
        }
    }
}

/** A damaged envelope is reset-only; the copy never promises recovery. */
@Composable
private fun VaultBrokenContent(
    showUninstallWarning: Boolean,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = NovaSpacing.screenMargin, vertical = NovaSpacing.md),
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(novaObsidian(), VaultHeroShape)
                .padding(NovaSpacing.modulePadding)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = CircleShape,
                    color = vaultObsidianWell(),
                    modifier = Modifier.size(88.dp)
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = NovaPapaya,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }
                Spacer(Modifier.height(NovaSpacing.md))
                Text(
                    text = stringResource(R.string.vault_broken_title),
                    style = NovaSerifDisplay,
                    color = novaOnObsidian(),
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(NovaSpacing.xs))
                Text(
                    text = stringResource(R.string.vault_broken_text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = novaOnObsidian().copy(alpha = 0.8f),
                    textAlign = TextAlign.Center,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(NovaSpacing.xl))
                VaultPapayaCta(
                    text = stringResource(R.string.vault_reset),
                    onClick = onReset,
                    leadingIcon = Icons.Rounded.Delete
                )
            }
        }
        if (showUninstallWarning) {
            Spacer(Modifier.height(NovaSpacing.md))
            UninstallWarningNote()
        }
    }
}

/** Unlocked vault: migration/upgrade state, stats, rows, or the quiet empty state. */
@Composable
private fun VaultContent(
    items: List<LibraryItem>,
    thumbnails: Map<String, Bitmap>,
    onRequestThumbnail: (LibraryItem) -> Unit,
    unprotected: Boolean,
    busyIds: Set<String>,
    migration: VaultMigrationUi?,
    legacyMode: Boolean,
    canSetUp: Boolean,
    onRestore: (String) -> Unit,
    onRequestDelete: (LibraryItem) -> Unit,
    onOpenDownloads: () -> Unit,
    onAddFromGallery: (() -> Unit)?,
    onPlay: (LibraryItem) -> Unit,
    onSetUp: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .fillMaxSize()
            .padding(horizontal = NovaSpacing.screenMargin)
    ) {
        if (unprotected) {
            Spacer(Modifier.height(NovaSpacing.md))
            NoLockNote()
        }
        if (legacyMode) {
            Spacer(Modifier.height(NovaSpacing.md))
            VaultUpgradeCard(
                canSetUp = canSetUp,
                onSetUp = onSetUp
            )
        }
        if (migration != null && (migration.running || migration.failed > 0)) {
            Spacer(Modifier.height(NovaSpacing.sm))
            VaultMigrationCard(migration)
        }
        if (items.isNotEmpty()) {
            Spacer(Modifier.height(NovaSpacing.sm))
            // Same honest stat strip as the Library: real count, real bytes.
            NovaGhostCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(
                        R.string.download_meta_join,
                        pluralStringResource(R.plurals.vault_item_count, items.size, items.size),
                        NovaFormatters.bytes(items.sumOf { it.sizeBytes })
                    ),
                    style = NovaStatMetricSmall,
                    color = vaultInk(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(NovaSpacing.md)
                )
            }
            Spacer(Modifier.height(NovaSpacing.sm))
            // Uninstall is the one loss path the app cannot prevent: say so on
            // every visit while the vault holds files, in both lock states.
            UninstallWarningNote()
        }
        Spacer(Modifier.height(NovaSpacing.lg))
        if (items.isEmpty()) {
            VaultEmptyState(
                onOpenDownloads = onOpenDownloads,
                onAddFromGallery = onAddFromGallery,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.height(NovaSpacing.bottomBarClearance))
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(NovaSpacing.md)
            ) {
                item {
                    NovaMicroCaptionText(
                        text = stringResource(R.string.vault_section),
                        color = novaAccentText()
                    )
                }
                items(items, key = { it.id }) { item ->
                    LaunchedEffect(item.id, item.storageFormat) {
                        onRequestThumbnail(item)
                    }
                    Box(if (LocalReduceMotion.current) Modifier else Modifier.animateItem()) {
                        VaultRow(
                            item = item,
                            thumbnail = thumbnails[item.id],
                            busy = item.id in busyIds,
                            onPlay = { onPlay(item) },
                            onRestore = { onRestore(item.id) },
                            onDelete = { onRequestDelete(item) }
                        )
                    }
                }
                item { Spacer(Modifier.height(NovaSpacing.bottomBarClearance)) }
            }
        }
    }
}

/** One honest call to action for the V1-plaintext → encrypted upgrade. */
@Composable
private fun VaultUpgradeCard(canSetUp: Boolean, onSetUp: () -> Unit) {
    NovaGhostCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(NovaSpacing.md)) {
            Text(
                text = stringResource(R.string.vault_upgrade_title),
                style = MaterialTheme.typography.titleSmall,
                color = vaultInk()
            )
            Spacer(Modifier.height(NovaSpacing.xs))
            Text(
                text = stringResource(R.string.vault_upgrade_text),
                style = MaterialTheme.typography.bodySmall,
                color = novaTextSecondary()
            )
            if (!canSetUp) {
                Spacer(Modifier.height(NovaSpacing.sm))
                Text(
                    text = stringResource(R.string.vault_upgrade_needs_lock),
                    style = MaterialTheme.typography.bodySmall,
                    color = novaAccentText()
                )
            }
            Spacer(Modifier.height(NovaSpacing.md))
            if (canSetUp) {
                VaultPapayaCta(
                    text = stringResource(R.string.vault_upgrade_cta),
                    onClick = onSetUp,
                    leadingIcon = Icons.Rounded.Lock
                )
            }
        }
    }
}

/** Progress while legacy PLAIN_V1 rows are rewritten as ciphertext. */
@Composable
private fun VaultMigrationCard(migration: VaultMigrationUi) {
    NovaGhostCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(NovaSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (migration.running) {
                CircularProgressIndicator(
                    color = novaAccentText(),
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(NovaSpacing.md))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.vault_migrating_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = vaultInk()
                )
                Text(
                    text = if (migration.failed > 0 && !migration.running) {
                        stringResource(R.string.vault_migration_failed)
                    } else {
                        stringResource(
                            R.string.vault_migrating,
                            migration.done.coerceAtMost(migration.total),
                            migration.total
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = novaTextSecondary()
                )
            }
        }
    }
}

/**
 * Quiet empty state: an open-lock glyph in a clay icon well — never a closed
 * padlock, which would imply the unlocked vault is still locked.
 */
@Composable
private fun VaultEmptyState(
    onOpenDownloads: () -> Unit,
    onAddFromGallery: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = NovaSpacing.screenMargin, vertical = NovaSpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        NovaEmptyArt(
            kind = NovaEmptyArtKind.VaultOpen,
            width = 132.dp,
            height = 104.dp
        )
        Spacer(Modifier.height(NovaSpacing.md))
        Text(
            text = stringResource(R.string.vault_empty_title),
            style = NovaSerifDisplay,
            color = vaultInk(),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(NovaSpacing.xs))
        Text(
            text = stringResource(R.string.vault_empty_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = novaTextSecondary(),
            textAlign = TextAlign.Center,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(NovaSpacing.xl))
        if (onAddFromGallery != null) {
            VaultPapayaCta(
                text = stringResource(R.string.vault_gallery_add),
                onClick = onAddFromGallery,
                leadingIcon = Icons.Rounded.AddPhotoAlternate
            )
            Spacer(Modifier.height(NovaSpacing.sm))
            val secondaryColor = novaAccentText()
            OutlinedButton(
                onClick = onOpenDownloads,
                border = BorderStroke(1.dp, secondaryColor.copy(alpha = 0.45f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = secondaryColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Text(stringResource(R.string.vault_go_downloads))
            }
        } else {
            VaultPapayaCta(
                text = stringResource(R.string.vault_go_downloads),
                onClick = onOpenDownloads
            )
        }
    }
}

/** Vault row: same visual grammar as the Library rows, play/view, restore, delete. */
@Composable
private fun VaultRow(
    item: LibraryItem,
    thumbnail: Bitmap?,
    busy: Boolean,
    onPlay: () -> Unit,
    onRestore: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    // Quiet meta line joined through the shared pattern (bidi-safe in RTL).
    val join = stringResource(R.string.download_meta_join)
    val meta = listOf(
        containerLabel(item),
        NovaFormatters.bytes(item.sizeBytes),
        NovaFormatters.relativeDay(item.addedAt)
    ).reduce { acc, part -> join.format(acc, part) }
    val busyLabel = stringResource(R.string.vault_busy)
    NovaGhostCard(modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(NovaSpacing.md), verticalAlignment = Alignment.CenterVertically) {
            if (thumbnail != null) {
                Image(
                    bitmap = thumbnail.asImageBitmap(),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(60.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(novaThumbContainer(item.id))
                )
            } else {
                NovaThumbnail(
                    tint = novaThumbContainer(item.id),
                    icon = when {
                        item.isImage -> Icons.Rounded.Image
                        item.isAudio -> Icons.Rounded.MusicNote
                        else -> Icons.Rounded.PlayArrow
                    },
                    size = 60.dp,
                    radius = 16.dp
                )
            }
            Spacer(Modifier.width(NovaSpacing.md))
            Column(Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = vaultInk(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = novaTextSecondary(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (busy) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        color = novaAccentText(),
                        strokeWidth = 2.dp,
                        modifier = Modifier
                            .size(20.dp)
                            .semantics { contentDescription = busyLabel }
                    )
                }
            } else {
                IconButton(onClick = onPlay, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = if (item.isImage) Icons.Rounded.Visibility else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(
                            if (item.isImage) R.string.vault_view else R.string.vault_play
                        ),
                        tint = novaPapaya()
                    )
                }
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.action_more),
                            tint = novaTextSecondary()
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.vault_restore)) },
                            leadingIcon = { Icon(Icons.Rounded.Restore, contentDescription = null) },
                            onClick = { menuOpen = false; onRestore() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_delete)) },
                            leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                            onClick = { menuOpen = false; onDelete() }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Persistent loss warning for the non-empty vault. Not dismissible: the files
 * are app-private, so uninstalling the app deletes them.
 */
@Composable
internal fun UninstallWarningNote() {
    Row(
        Modifier
            .fillMaxWidth()
            .background(novaClayWell(), RoundedCornerShape(16.dp))
            .padding(horizontal = NovaSpacing.md, vertical = NovaSpacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = novaPapaya(),
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(NovaSpacing.sm))
        Text(
            text = stringResource(R.string.vault_uninstall_warning),
            style = MaterialTheme.typography.bodySmall,
            color = vaultInk()
        )
    }
}

/** Honest caveat when the device has no secure lock: setup cannot be gated. */
@Composable
private fun NoLockNote() {
    val context = LocalContext.current
    Box(
        Modifier
            .fillMaxWidth()
            .background(novaObsidian(), VaultHeroShape)
            .padding(NovaSpacing.modulePadding)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = novaClayWell(),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = novaPapaya(),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(Modifier.width(NovaSpacing.md))
                Column(Modifier.weight(1f)) {
                    NovaMicroCaptionText(
                        text = stringResource(R.string.neo_rest_vault_no_lock_label),
                        color = novaOnObsidian().copy(alpha = 0.72f)
                    )
                    Spacer(Modifier.height(NovaSpacing.xs))
                    Text(
                        text = stringResource(R.string.vault_no_lock_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = novaOnObsidian()
                    )
                }
            }
            Spacer(Modifier.height(NovaSpacing.md))
            VaultPapayaCta(
                text = stringResource(R.string.vault_open_security),
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            )
        }
    }
}

/** Lime primary CTA - #11140A ink on the electric fill, 52dp capsule. */
@Composable
private fun VaultPapayaCta(
    text: String,
    onClick: () -> Unit,
    leadingIcon: ImageVector? = null
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = novaPapayaFill(),
        contentColor = novaPapayaInk(),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .novaPressScale(pressedScale = 0.98f)
            .shadow(
                elevation = 8.dp,
                shape = CircleShape,
                clip = false,
                ambientColor = novaPapayaFill().copy(alpha = 0.35f),
                spotColor = novaPapayaFill().copy(alpha = 0.35f)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = NovaSpacing.lg),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leadingIcon != null) {
                Icon(leadingIcon, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(NovaSpacing.sm))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = novaPapayaInk(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Display-once recovery code. The confirm button stays disabled until the
 * user types the code back, which is the only honest proof it was saved;
 * there is no way to show it again.
 */
@Composable
private fun VaultRecoveryDisplayDialog(
    code: String,
    isPinVault: Boolean,
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val expected = remember(code) { runCatching { RecoveryCode.normalize(code) }.getOrDefault(code) }
    var typed by remember(code) { mutableStateOf("") }
    var copied by remember(code) { mutableStateOf(false) }
    val matches = runCatching { RecoveryCode.normalize(typed) == expected }.getOrDefault(false)

    NovaAlertDialog(
        onDismissRequest = { /* The code is shown once; confirm by typing. */ },
        title = { Text(stringResource(R.string.vault_recovery_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(
                        if (isPinVault) R.string.vault_pin_recovery_text
                        else R.string.vault_recovery_text
                    )
                )
                Spacer(Modifier.height(NovaSpacing.md))
                Surface(
                    color = novaClayWell(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = code,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.titleMedium,
                        color = vaultInk(),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(NovaSpacing.md)
                    )
                }
                Spacer(Modifier.height(NovaSpacing.xs))
                TextButton(
                    colors = novaDialogButtonColors(),
                    onClick = {
                        // Mark the clip sensitive so Android 13+ keeps it off
                        // the clipboard preview and out of clipboard history.
                        val clip = ClipData.newPlainText("NOVA recovery code", code)
                        clip.description.extras = PersistableBundle().apply {
                            putBoolean("android.content.extra.IS_SENSITIVE", true)
                        }
                        (context.getSystemService(Context.CLIPBOARD_SERVICE)
                            as? ClipboardManager)?.setPrimaryClip(clip)
                        copied = true
                    }
                ) {
                    Text(
                        stringResource(
                            if (copied) R.string.vault_recovery_copied
                            else R.string.vault_recovery_copy
                        )
                    )
                }
                Spacer(Modifier.height(NovaSpacing.sm))
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it.take(80) },
                    label = { Text(stringResource(R.string.vault_recovery_type_label)) },
                    placeholder = { Text(stringResource(R.string.vault_recovery_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(NovaSpacing.xs))
                Text(
                    text = stringResource(R.string.vault_recovery_type_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = novaTextSecondary()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = matches,
                colors = novaDialogButtonColors(),
                onClick = onDone
            ) {
                Text(stringResource(R.string.vault_recovery_saved))
            }
        }
    )
}

/** Recovery-code entry after a screen-lock change or on explicit request. */
@Composable
private fun VaultRecoveryEntryDialog(
    error: Boolean,
    busy: Boolean,
    failedUnlock: Boolean,
    onSubmit: (CharArray) -> Unit,
    onEdit: () -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf("") }
    NovaAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (failedUnlock) R.string.vault_recovery_needed_title
                    else R.string.vault_recovery_enter_title
                )
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(
                        if (failedUnlock) R.string.vault_recovery_needed_text
                        else R.string.vault_recovery_enter_text
                    )
                )
                Spacer(Modifier.height(NovaSpacing.md))
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it.take(80)
                        onEdit()
                    },
                    label = { Text(stringResource(R.string.vault_recovery_input_label)) },
                    placeholder = { Text(stringResource(R.string.vault_recovery_hint)) },
                    singleLine = true,
                    isError = error,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                if (error) {
                    Spacer(Modifier.height(NovaSpacing.xs))
                    Text(
                        text = stringResource(R.string.vault_recovery_wrong),
                        style = MaterialTheme.typography.bodySmall,
                        color = novaErrorInk()
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank() && !busy,
                colors = novaDialogButtonColors(),
                onClick = { onSubmit(text.toCharArray()) }
            ) { Text(stringResource(R.string.vault_recovery_submit)) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = novaDialogButtonColors()
            ) {
                Text(stringResource(R.string.vault_recovery_cancel))
            }
        }
    )
}

/** Text primary for the bone canvas: obsidian in light, night ink after dark. */
@Composable
private fun vaultInk(): Color =
    if (LocalNovaDarkTheme.current) NovaNightInk else NovaObsidian

@Composable
private fun vaultObsidianWell(): Color = novaObsidian()

/** Whether this device can gate the vault behind a credential the user can prove. */
internal enum class VaultGate { LOCKED, UNPROTECTED }

/**
 * Pure gate decision: either a usable biometric or a secure keyguard is enough
 * to claim "locked". With neither, the UI must show the honest open-vault note.
 */
internal fun vaultGateDecision(biometricAvailable: Boolean, secureKeyguard: Boolean): VaultGate =
    if (biometricAvailable || secureKeyguard) VaultGate.LOCKED else VaultGate.UNPROTECTED

internal fun vaultGateCapability(context: Context): VaultGate {
    val biometric = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            BiometricManager.from(context).canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        } else null
    }.getOrNull()
    val keyguard = runCatching {
        context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
    }.getOrNull()
    return vaultGateDecision(
        biometricAvailable = biometric == BiometricManager.BIOMETRIC_SUCCESS,
        secureKeyguard = keyguard?.isKeyguardSecure == true
    )
}

/**
 * System credential confirmation intent — the one gate that works from any
 * Activity (BiometricPrompt would require a FragmentActivity, which NOVA's
 * ComponentActivity is not). Offers fingerprint/face or PIN/pattern.
 */
@Suppress("DEPRECATION")
private fun deviceCredentialIntent(context: Context): Intent? =
    runCatching {
        (context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)
            ?.createConfirmDeviceCredentialIntent(null, null)
    }.getOrNull()

/**
 * Short container badge for the metadata line (mirrors the Library rows).
 * Technical container names are locale-neutral; anything without a known
 * container falls back to the localized video/audio label.
 */
/** Full-screen in-memory photo viewer for vaulted image items (never writes plaintext to disk). */
@Composable
private fun VaultPhotoViewerDialog(
    preview: VaultImagePreview,
    onDismiss: () -> Unit
) {
    val imageBitmap = remember(preview) {
        VaultThumbnailDecoder.decodeSampledImageBitmap(preview.bytes, 2048)?.asImageBitmap()
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val view = LocalView.current
        DisposableEffect(view) {
            val window = (view.parent as? DialogWindowProvider)?.window
            window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            onDispose {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(NovaMediaStage)
        ) {
            if (imageBitmap != null) {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = preview.item.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = stringResource(R.string.vault_image_open_failed),
                    style = MaterialTheme.typography.bodyLarge,
                    color = NovaMediaInk,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NovaMediaStage.copy(alpha = 0.55f))
                    .statusBarsPadding()
                    .padding(horizontal = NovaSpacing.sm, vertical = NovaSpacing.xs)
                    .align(Alignment.TopCenter)
            ) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.vault_image_preview_close),
                        tint = NovaMediaInk
                    )
                }
                Spacer(Modifier.width(NovaSpacing.xs))
                Text(
                    text = preview.item.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = NovaMediaInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/** Live encryption progress + Cancel control while importing large photos/videos from Gallery. */
@Composable
private fun VaultGalleryImportProgressDialog(
    progress: VaultGalleryImportProgress,
    onCancel: () -> Unit
) {
    NovaAlertDialog(
        onDismissRequest = { /* User uses the explicit Cancel button to abort safely. */ },
        title = { Text(stringResource(R.string.vault_gallery_import_progress_title)) },
        text = {
            Column {
                if (progress.currentIndex > 0) {
                    Text(
                        text = stringResource(
                            R.string.vault_gallery_import_item_count,
                            progress.currentIndex,
                            progress.totalItems
                        ),
                        style = MaterialTheme.typography.labelLarge
                    )
                    if (progress.currentFileName.isNotBlank()) {
                        Spacer(Modifier.height(NovaSpacing.xs))
                        Text(
                            text = progress.currentFileName,
                            style = MaterialTheme.typography.bodySmall,
                            color = novaTextSecondary(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.height(NovaSpacing.sm))
                if (progress.currentTotalBytes > 0L) {
                    val fraction = (progress.currentBytesRead.toFloat() /
                        progress.currentTotalBytes.toFloat()).coerceIn(0f, 1f)
                    NovaProgressBar(
                        progress = fraction,
                        color = novaAccentText()
                    )
                    Spacer(Modifier.height(NovaSpacing.xs))
                    Text(
                        text = stringResource(
                            R.string.vault_gallery_import_bytes,
                            NovaFormatters.bytes(progress.currentBytesRead),
                            NovaFormatters.bytes(progress.currentTotalBytes)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = novaTextSecondary()
                    )
                } else {
                    NovaIndeterminateProgressBar(color = novaAccentText())
                }
                Spacer(Modifier.height(NovaSpacing.sm))
                Text(
                    text = stringResource(
                        R.string.vault_gallery_import_summary,
                        progress.doneCount,
                        progress.skippedCount,
                        progress.failedCount
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = novaTextSecondary()
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onCancel,
                colors = novaDialogButtonColors()
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

/** Per-item summary dialog + explicit opt-in original deletion & Google Photos warning. */
@Composable
internal fun VaultGalleryImportResultDialog(
    result: VaultGalleryImportResult,
    onDeleteOriginals: (List<VaultImportItemOutcome>) -> Unit,
    onDismiss: () -> Unit
) {
    NovaAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    when {
                        result.insufficientSpace -> R.string.vault_gallery_space_title
                        result.canceled -> R.string.vault_gallery_result_canceled_title
                        else -> R.string.vault_gallery_result_title
                    }
                )
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (result.insufficientSpace) {
                    Text(
                        text = stringResource(
                            R.string.vault_gallery_space_body,
                            NovaFormatters.bytes(result.requiredBytes),
                            NovaFormatters.bytes(result.availableBytes)
                        ),
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    Text(
                        text = stringResource(
                            R.string.vault_gallery_import_summary,
                            result.imported,
                            result.skipped,
                            result.failed
                        ),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (result.itemOutcomes.isNotEmpty()) {
                        Spacer(Modifier.height(NovaSpacing.sm))
                        result.itemOutcomes.take(50).forEach { entry ->
                            val statusText = stringResource(
                                when (entry.status) {
                                    VaultImportItemStatus.ADDED -> R.string.vault_gallery_status_added
                                    VaultImportItemStatus.SKIPPED_DUPLICATE -> R.string.vault_gallery_status_duplicate
                                    VaultImportItemStatus.FAILED -> R.string.vault_gallery_status_failed
                                    VaultImportItemStatus.CANCELED -> R.string.vault_gallery_status_canceled
                                }
                            )
                            Text(
                                text = "${entry.displayName} — $statusText",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (entry.status == VaultImportItemStatus.FAILED) {
                                    novaErrorInk()
                                } else {
                                    novaTextSecondary()
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (result.committedItems.isNotEmpty()) {
                        Spacer(Modifier.height(NovaSpacing.md))
                        Text(
                            text = stringResource(R.string.vault_gallery_delete_prompt),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(Modifier.height(NovaSpacing.xs))
                        Text(
                            text = stringResource(R.string.vault_gallery_google_photos_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = novaTextSecondary()
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (!result.insufficientSpace && result.committedItems.isNotEmpty()) {
                TextButton(
                    onClick = { onDeleteOriginals(result.committedItems) },
                    colors = novaDialogButtonColors(destructive = true)
                ) {
                    Text(stringResource(R.string.vault_gallery_delete_originals))
                }
            } else {
                TextButton(
                    onClick = onDismiss,
                    colors = novaDialogButtonColors()
                ) {
                    Text(stringResource(R.string.vault_gallery_close))
                }
            }
        },
        dismissButton = if (!result.insufficientSpace && result.committedItems.isNotEmpty()) {
            {
                TextButton(
                    onClick = onDismiss,
                    colors = novaDialogButtonColors()
                ) {
                    Text(stringResource(R.string.vault_gallery_keep_originals))
                }
            }
        } else {
            null
        }
    )
}

private fun galleryMaxItemsCap(): Int {
    val hasPickerLimit = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ||
        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            SdkExtensions.getExtensionVersion(Build.VERSION_CODES.R) >= 2)
    return if (hasPickerLimit) {
        runCatching { MediaStore.getPickImagesMaxLimit().coerceIn(2, 50) }.getOrDefault(50)
    } else {
        50
    }
}

@Composable
private fun containerLabel(item: LibraryItem): String = when {
    item.mimeType.contains("jpeg") || item.mimeType.contains("jpg") -> "JPEG"
    item.mimeType.contains("png") -> "PNG"
    item.mimeType.contains("webp") -> "WebP"
    item.mimeType.contains("heic") -> "HEIC"
    item.mimeType.contains("heif") -> "HEIF"
    item.mimeType.contains("adobe-dng") || item.mimeType.endsWith("dng") -> "DNG"
    item.mimeType.contains("canon-cr") ||
        item.mimeType.contains("nikon-nef") ||
        item.mimeType.contains("sony-arw") ||
        item.mimeType.contains("fuji-raf") ||
        item.mimeType.contains("panasonic-rw2") ||
        item.mimeType.contains("olympus-orf") ||
        item.mimeType.contains("pentax-pef") ||
        item.mimeType.contains("samsung-srw") -> "RAW"
    item.isImage -> stringResource(R.string.vault_image_label)
    item.mimeType.contains("mp2t") -> "HLS"
    item.mimeType.contains("webm") -> "WebM"
    item.mimeType.contains("matroska") -> "MKV"
    item.mimeType.startsWith("audio/mp4") -> "M4A"
    item.mimeType.startsWith("audio/mpeg") || item.mimeType.startsWith("audio/mp3") -> "MP3"
    item.mimeType.contains("mp4") -> "MP4"
    item.isAudio -> stringResource(R.string.stream_audio)
    else -> stringResource(R.string.label_video)
}

/**
 * One-shot vault result banner rendered at the point of action. Success and
 * failure colour keyed by message id; the auto-hide timer keys on the
 * incrementing [stamp] so a repeated message id still gets a full window.
 */
@Composable
private fun VaultStatusBanner(
    message: Int?,
    stamp: Int,
    onConsume: () -> Unit
) {
    // Hold the last non-null id so the exit fade keeps its colour.
    var lastMessage by remember { mutableIntStateOf(R.string.vault_moved_done) }
    LaunchedEffect(message, stamp) {
        if (message != null) {
            lastMessage = message
            delay(4000)
            onConsume()
        }
    }
    AnimatedVisibility(
        visible = message != null,
        enter = if (LocalReduceMotion.current) EnterTransition.None else fadeIn() + expandVertically(),
        exit = if (LocalReduceMotion.current) ExitTransition.None else fadeOut() + shrinkVertically()
    ) {
        val shownMessage = message ?: lastMessage
        val failed = isVaultFailure(shownMessage)
        val colors = MaterialTheme.colorScheme
        Row(Modifier.padding(horizontal = NovaSpacing.screenMargin)) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (failed) colors.errorContainer else colors.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = NovaSpacing.md, vertical = NovaSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm)
                ) {
                    Icon(
                        imageVector = if (failed) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = if (failed) colors.onErrorContainer else colors.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(shownMessage),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (failed) colors.onErrorContainer else colors.onPrimaryContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/** Every failure id the vault UI can emit, in setup/unlock/move directions. */
private fun isVaultFailure(messageId: Int): Boolean = when (messageId) {
    R.string.vault_move_failed,
    R.string.vault_restore_failed,
    R.string.vault_setup_failed,
    R.string.vault_setup_no_lock,
    R.string.vault_setup_already,
    R.string.vault_keystore_failed,
    R.string.vault_broken_failed,
    R.string.vault_unlock_failed,
    R.string.vault_recovery_wrong,
    R.string.vault_pin_invalid,
    R.string.vault_pin_wrong,
    R.string.vault_reset_failed,
    R.string.vault_migration_failed,
    R.string.vault_l1_unavailable,
    R.string.vault_l1_needs_credential,
    R.string.vault_backup_export_failed,
    R.string.vault_backup_corrupt,
    R.string.vault_backup_restore_failed,
    R.string.vault_gallery_import_failed,
    R.string.vault_gallery_delete_kept,
    R.string.vault_image_open_failed -> true

    else -> false
}
