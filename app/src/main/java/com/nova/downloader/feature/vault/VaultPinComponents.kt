package com.nova.downloader.feature.vault

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.RestorePage
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nova.downloader.R
import com.nova.downloader.core.designsystem.LocalReduceMotion
import com.nova.downloader.core.designsystem.NovaError
import com.nova.downloader.core.designsystem.NovaSerifDisplay
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.components.NovaAlertDialog
import com.nova.downloader.core.designsystem.components.NovaMicroCaptionText
import com.nova.downloader.core.designsystem.components.NovaPulseRing
import com.nova.downloader.core.designsystem.components.novaDialogButtonColors
import com.nova.downloader.core.designsystem.novaAccentText
import com.nova.downloader.core.designsystem.novaErrorInk
import com.nova.downloader.core.designsystem.novaGhostBorderColor
import com.nova.downloader.core.designsystem.novaObsidian
import com.nova.downloader.core.designsystem.novaOnObsidian
import com.nova.downloader.core.designsystem.NovaPapaya
import com.nova.downloader.core.designsystem.novaPapayaFill
import com.nova.downloader.core.designsystem.novaTextSecondary
import com.nova.downloader.core.vault.VaultAuthMode
import com.nova.downloader.core.vault.crypto.VaultEnvelopeFormat

private val VaultPinCardShape = RoundedCornerShape(24.dp)
private val VaultPinObsidianErrorInk = NovaError

@Composable
private fun vaultPinObsidianWell(): Color = novaObsidian()

internal enum class VaultPinCreateStage { CREATE, CONFIRM }

/** First-run encrypted PIN setup card: works even with no device screen lock. */
@Composable
internal fun VaultPinSetupHero(
    busy: Boolean,
    onStartSetup: () -> Unit,
    onRestoreBackup: (() -> Unit)? = null,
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
                .background(novaObsidian(), VaultPinCardShape)
                .padding(NovaSpacing.modulePadding)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = CircleShape,
                    color = vaultPinObsidianWell(),
                    modifier = Modifier.size(88.dp)
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.LockOpen,
                            contentDescription = null,
                            tint = NovaPapaya,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }
                Spacer(Modifier.height(NovaSpacing.md))
                NovaMicroCaptionText(
                    text = stringResource(R.string.neo_rest_vault_pin_label),
                    color = novaOnObsidian().copy(alpha = 0.72f)
                )
                Spacer(Modifier.height(NovaSpacing.xs))
                Text(
                    text = stringResource(R.string.vault_setup_title),
                    style = NovaSerifDisplay,
                    color = novaOnObsidian(),
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(NovaSpacing.xs))
                Text(
                    text = stringResource(R.string.vault_pin_setup_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = novaOnObsidian().copy(alpha = 0.8f),
                    textAlign = TextAlign.Center,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(NovaSpacing.xl))
                VaultPapayaButton(
                    text = stringResource(R.string.vault_pin_setup_cta),
                    enabled = !busy,
                    leadingIcon = Icons.Rounded.Pin,
                    onClick = onStartSetup
                )
                if (onRestoreBackup != null) {
                    Spacer(Modifier.height(NovaSpacing.sm))
                    OutlinedButton(
                        enabled = !busy,
                        onClick = onRestoreBackup,
                        border = BorderStroke(1.dp, novaOnObsidian().copy(alpha = 0.28f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = novaOnObsidian()),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("vault_restore_backup_button")
                    ) {
                        Icon(Icons.Rounded.RestorePage, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(NovaSpacing.xs))
                        Text(stringResource(R.string.vault_backup_restore_action))
                    }
                }
            }
        }
    }
}

/**
 * Interactive 2-step 6-digit PIN creation pad (Create -> Confirm).
 * Supports both tap keypad and hardware numeric keyboard entry.
 */
@Composable
internal fun VaultPinSetupPadContent(
    busy: Boolean,
    resetToken: Int,
    onSubmitPin: (CharArray) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    var stage by remember(resetToken) { mutableStateOf(VaultPinCreateStage.CREATE) }
    var firstPin by remember(resetToken) { mutableStateOf<CharArray?>(null) }
    var digits by remember(resetToken) { mutableStateOf("") }
    var mismatch by remember(resetToken) { mutableStateOf(false) }

    DisposableEffect(resetToken) {
        onDispose {
            firstPin?.fill('\u0000')
            firstPin = null
        }
    }

    fun handleDigit(digit: Int) {
        if (busy || digits.length >= VaultEnvelopeFormat.PIN_LENGTH) return
        mismatch = false
        val next = digits + digit.toString()
        digits = next
        if (next.length == VaultEnvelopeFormat.PIN_LENGTH) {
            if (stage == VaultPinCreateStage.CREATE) {
                firstPin?.fill('\u0000')
                firstPin = next.toCharArray()
                digits = ""
                stage = VaultPinCreateStage.CONFIRM
            } else {
                val candidate = next.toCharArray()
                val expected = firstPin
                if (expected != null && candidate.contentEquals(expected)) {
                    expected.fill('\u0000')
                    firstPin = null
                    digits = ""
                    onSubmitPin(candidate)
                } else {
                    candidate.fill('\u0000')
                    expected?.fill('\u0000')
                    firstPin = null
                    digits = ""
                    stage = VaultPinCreateStage.CREATE
                    mismatch = true
                }
            }
        }
    }

    fun handleBackspace() {
        if (busy || digits.isEmpty()) return
        mismatch = false
        digits = digits.dropLast(1)
    }

    fun handleClear() {
        if (busy) return
        digits = ""
        mismatch = false
    }

    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .onPreviewKeyEvent { event ->
                handlePinKeyEvent(event, ::handleDigit, ::handleBackspace)
            }
            .padding(horizontal = NovaSpacing.screenMargin, vertical = NovaSpacing.md),
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(novaObsidian(), VaultPinCardShape)
                .padding(NovaSpacing.modulePadding)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                NovaMicroCaptionText(
                    text = stringResource(
                        R.string.vault_pin_step_label,
                        if (stage == VaultPinCreateStage.CREATE) 1 else 2,
                        2
                    ),
                    color = NovaPapaya
                )
                Spacer(Modifier.height(NovaSpacing.xs))
                Text(
                    text = stringResource(
                        if (stage == VaultPinCreateStage.CREATE) {
                            R.string.vault_pin_create_title
                        } else {
                            R.string.vault_pin_confirm_title
                        }
                    ),
                    style = NovaSerifDisplay,
                    color = novaOnObsidian(),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(NovaSpacing.xs))
                Text(
                    text = stringResource(
                        when {
                            busy -> R.string.vault_pin_verifying
                            mismatch -> R.string.vault_pin_mismatch
                            stage == VaultPinCreateStage.CREATE -> R.string.vault_pin_create_subtitle
                            else -> R.string.vault_pin_confirm_subtitle
                        }
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (mismatch) {
                        VaultPinObsidianErrorInk
                    } else {
                        novaOnObsidian().copy(alpha = 0.8f)
                    },
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(NovaSpacing.lg))
                VaultPinDots(
                    enteredCount = digits.length,
                    isError = mismatch,
                    verifying = busy,
                    errorShakeTrigger = if (mismatch) 1 else 0
                )
                Spacer(Modifier.height(NovaSpacing.lg))
                VaultPinKeypad(
                    enabled = !busy,
                    canBackspace = digits.isNotEmpty(),
                    onDigit = ::handleDigit,
                    onBackspace = ::handleBackspace,
                    onClear = ::handleClear
                )
                Spacer(Modifier.height(NovaSpacing.sm))
                TextButton(enabled = !busy, onClick = onCancel) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        color = novaOnObsidian().copy(alpha = 0.78f),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

/**
 * Full-height 6-digit PIN unlock gate for `PIN_V2` vaults.
 */
@Composable
internal fun VaultPinUnlockContent(
    busy: Boolean,
    feedback: VaultPinFeedback,
    showUninstallWarning: Boolean,
    clearDigitsToken: Int,
    onSubmitPin: (CharArray) -> Unit,
    onEditPin: () -> Unit,
    onForgotPin: () -> Unit,
    hasL1SystemLock: Boolean = false,
    onUnlockWithL1: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var digits by remember(clearDigitsToken) { mutableStateOf("") }
    var shakeCount by remember { mutableIntStateOf(0) }

    LaunchedEffect(feedback.wrongAttempts) {
        if (feedback.wrongAttempts > 0) {
            digits = ""
            shakeCount += 1
        }
    }

    val lockedOut = feedback.lockoutSecondsRemaining > 0 || feedback.requiresEscalatedRecovery

    fun handleDigit(digit: Int) {
        if (busy || lockedOut || digits.length >= VaultEnvelopeFormat.PIN_LENGTH) return
        if (feedback.wrongAttempts > 0) onEditPin()
        val next = digits + digit.toString()
        digits = next
        if (next.length == VaultEnvelopeFormat.PIN_LENGTH) {
            digits = ""
            onSubmitPin(next.toCharArray())
        }
    }

    fun handleBackspace() {
        if (busy || lockedOut || digits.isEmpty()) return
        digits = digits.dropLast(1)
    }

    fun handleClear() {
        if (busy || lockedOut) return
        digits = ""
    }

    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .onPreviewKeyEvent { event ->
                handlePinKeyEvent(event, ::handleDigit, ::handleBackspace)
            }
            .padding(horizontal = NovaSpacing.screenMargin, vertical = NovaSpacing.md),
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(novaObsidian(), VaultPinCardShape)
                .padding(NovaSpacing.modulePadding)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier.size(68.dp),
                    contentAlignment = Alignment.Center
                ) {
                    NovaPulseRing(
                        modifier = Modifier.fillMaxSize(),
                        color = NovaPapaya
                    )
                    Surface(
                        shape = CircleShape,
                        color = vaultPinObsidianWell(),
                        modifier = Modifier.size(52.dp)
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = NovaPapaya,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(NovaSpacing.xs))
                NovaMicroCaptionText(
                    text = stringResource(R.string.neo_rest_vault_pin_label),
                    color = novaOnObsidian().copy(alpha = 0.72f)
                )
                Spacer(Modifier.height(NovaSpacing.xs))
                Text(
                    text = stringResource(R.string.vault_pin_unlock_title),
                    style = NovaSerifDisplay,
                    color = novaOnObsidian(),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(NovaSpacing.xs))
                Text(
                    text = unlockPinStatusMessage(busy, feedback),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (feedback.hasError && !busy) {
                        VaultPinObsidianErrorInk
                    } else {
                        novaOnObsidian().copy(alpha = 0.8f)
                    },
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vault_pin_status_text")
                )
                Spacer(Modifier.height(NovaSpacing.md))
                VaultPinDots(
                    enteredCount = digits.length,
                    isError = feedback.hasError && !busy,
                    verifying = busy,
                    errorShakeTrigger = shakeCount
                )
                Spacer(Modifier.height(NovaSpacing.md))
                VaultPinKeypad(
                    enabled = !busy && !lockedOut,
                    canBackspace = digits.isNotEmpty(),
                    onDigit = ::handleDigit,
                    onBackspace = ::handleBackspace,
                    onClear = ::handleClear
                )
                if (hasL1SystemLock && onUnlockWithL1 != null) {
                    Spacer(Modifier.height(NovaSpacing.md))
                    if (feedback.requiresEscalatedRecovery) {
                        VaultPapayaButton(
                            text = stringResource(R.string.vault_l1_unlock_action),
                            enabled = !busy,
                            leadingIcon = Icons.Rounded.Fingerprint,
                            onClick = onUnlockWithL1
                        )
                    } else {
                        OutlinedButton(
                            enabled = !busy,
                            onClick = onUnlockWithL1,
                            border = BorderStroke(1.dp, NovaPapaya.copy(alpha = 0.55f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = NovaPapaya),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("vault_l1_unlock_button")
                        ) {
                            Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(NovaSpacing.xs))
                            Text(stringResource(R.string.vault_l1_unlock_action))
                        }
                    }
                }
                Spacer(Modifier.height(NovaSpacing.sm))
                TextButton(
                    enabled = !busy,
                    onClick = onForgotPin,
                    modifier = Modifier.testTag("vault_forgot_pin_button")
                ) {
                    Text(
                        text = stringResource(R.string.vault_pin_forgot),
                        color = NovaPapaya,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
        if (showUninstallWarning) {
            Spacer(Modifier.height(NovaSpacing.md))
            UninstallWarningNote()
        }
    }
}

@Composable
private fun unlockPinStatusMessage(busy: Boolean, feedback: VaultPinFeedback): String = when {
    busy -> stringResource(R.string.vault_pin_verifying)
    feedback.requiresEscalatedRecovery -> stringResource(R.string.vault_pin_escalated_lock)
    feedback.lockoutSecondsRemaining > 0 -> stringResource(
        R.string.vault_pin_locked_out,
        formatCooldown(feedback.lockoutSecondsRemaining)
    )
    feedback.wrongAttempts > 0 && feedback.attemptsUntilWait in 1..4 -> pluralStringResource(
        R.plurals.vault_pin_attempts_remaining,
        feedback.attemptsUntilWait,
        feedback.attemptsUntilWait
    )
    feedback.wrongAttempts > 0 -> stringResource(R.string.vault_pin_wrong)
    else -> stringResource(R.string.vault_pin_unlock_subtitle)
}

private fun formatCooldown(seconds: Int): String = if (seconds >= 60) {
    val minutes = seconds / 60
    val remSeconds = seconds % 60
    if (remSeconds == 0) "${minutes}m" else "${minutes}m ${remSeconds}s"
} else {
    "${seconds}s"
}

@Composable
internal fun VaultPinDots(
    enteredCount: Int,
    isError: Boolean,
    verifying: Boolean,
    errorShakeTrigger: Int
) {
    val reduceMotion = LocalReduceMotion.current
    val shakeOffset = remember { Animatable(0f) }

    LaunchedEffect(errorShakeTrigger) {
        if (errorShakeTrigger > 0 && !reduceMotion) {
            shakeOffset.snapTo(0f)
            listOf(-12f, 12f, -8f, 8f, -4f, 0f).forEach { target ->
                shakeOffset.animateTo(target, animationSpec = tween(durationMillis = 36))
            }
        }
    }

    val cd = stringResource(R.string.vault_pin_dots_cd, enteredCount)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .graphicsLayer { translationX = shakeOffset.value }
                .semantics { contentDescription = cd }
                .testTag("vault_pin_dots")
        ) {
            repeat(VaultEnvelopeFormat.PIN_LENGTH) { index ->
                val filled = verifying || index < enteredCount
                val dotColor = when {
                    isError && !verifying -> VaultPinObsidianErrorInk
                    filled -> NovaPapaya
                    else -> Color.Transparent
                }
                val borderColor = when {
                    isError && !verifying -> VaultPinObsidianErrorInk
                    filled -> NovaPapaya
                    else -> novaOnObsidian().copy(alpha = 0.36f)
                }
                Box(
                    Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                        .border(1.5.dp, borderColor, CircleShape)
                )
            }
        }
        if (verifying) {
            Spacer(Modifier.height(NovaSpacing.sm))
            LinearProgressIndicator(
                color = NovaPapaya,
                trackColor = vaultPinObsidianWell(),
                modifier = Modifier
                    .width(120.dp)
                    .height(3.dp)
                    .clip(CircleShape)
            )
        }
    }
}

@Composable
internal fun VaultPinKeypad(
    enabled: Boolean,
    canBackspace: Boolean,
    onDigit: (Int) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit
) {
    val rows = listOf(
        listOf(1, 2, 3),
        listOf(4, 5, 6),
        listOf(7, 8, 9)
    )
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth()
    ) {
        rows.forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                row.forEach { digit ->
                    VaultPinDigitButton(
                        digit = digit,
                        enabled = enabled,
                        onClick = { onDigit(digit) }
                    )
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            VaultPinUtilityButton(
                label = stringResource(R.string.vault_pin_clear),
                enabled = enabled && canBackspace,
                onClick = onClear,
                testTag = "vault_pin_key_clear"
            )
            VaultPinDigitButton(
                digit = 0,
                enabled = enabled,
                onClick = { onDigit(0) }
            )
            VaultPinBackspaceButton(
                enabled = enabled && canBackspace,
                onClick = onBackspace
            )
        }
    }
}

@Composable
private fun VaultPinDigitButton(
    digit: Int,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val reduceMotion = LocalReduceMotion.current
    val cd = stringResource(R.string.vault_pin_digit_cd, digit)
    val scale = if (pressed && !reduceMotion && enabled) 0.94f else 1f
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(58.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .alpha(if (enabled) 1f else 0.38f)
            .clip(CircleShape)
            .background(if (pressed && enabled) NovaPapaya.copy(alpha = 0.22f) else vaultPinObsidianWell())
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClickLabel = cd,
                onClick = onClick
            )
            .semantics { contentDescription = cd }
            .testTag("vault_pin_key_$digit")
    ) {
        Text(
            text = digit.toString(),
            style = TextStyle(
                fontFeatureSettings = "tnum",
                fontWeight = FontWeight.Medium,
                fontSize = MaterialTheme.typography.headlineSmall.fontSize
            ),
            color = novaOnObsidian()
        )
    }
}

@Composable
private fun VaultPinUtilityButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(58.dp)
            .alpha(if (enabled) 0.9f else 0.32f)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .testTag(testTag)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = novaOnObsidian(),
            maxLines = 1
        )
    }
}

@Composable
private fun VaultPinBackspaceButton(
    enabled: Boolean,
    onClick: () -> Unit
) {
    val cd = stringResource(R.string.vault_pin_backspace)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(58.dp)
            .alpha(if (enabled) 0.9f else 0.32f)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = cd }
            .testTag("vault_pin_key_backspace")
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.Backspace,
            contentDescription = null,
            tint = novaOnObsidian(),
            modifier = Modifier.size(22.dp)
        )
    }
}

private fun handlePinKeyEvent(
    event: androidx.compose.ui.input.key.KeyEvent,
    onDigit: (Int) -> Unit,
    onBackspace: () -> Unit
): Boolean {
    if (event.type != KeyEventType.KeyUp) return false
    val digit = when (event.key) {
        Key.Zero, Key.NumPad0 -> 0
        Key.One, Key.NumPad1 -> 1
        Key.Two, Key.NumPad2 -> 2
        Key.Three, Key.NumPad3 -> 3
        Key.Four, Key.NumPad4 -> 4
        Key.Five, Key.NumPad5 -> 5
        Key.Six, Key.NumPad6 -> 6
        Key.Seven, Key.NumPad7 -> 7
        Key.Eight, Key.NumPad8 -> 8
        Key.Nine, Key.NumPad9 -> 9
        else -> -1
    }
    if (digit >= 0) {
        onDigit(digit)
        return true
    }
    if (event.key == Key.Backspace) {
        onBackspace()
        return true
    }
    return false
}

/** Recovery-code + new 6-digit PIN dialog ("Forgot PIN? Use recovery code"). */
@Composable
internal fun VaultRecoveryResetPinDialog(
    error: Boolean,
    busy: Boolean,
    failedUnlock: Boolean,
    onSubmit: (code: CharArray, newPin: CharArray) -> Unit,
    onEdit: () -> Unit,
    onDismiss: () -> Unit
) {
    var codeText by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }

    val pinMatches = newPin.length == VaultEnvelopeFormat.PIN_LENGTH && newPin == confirmPin
    val showMismatch = confirmPin.length == VaultEnvelopeFormat.PIN_LENGTH && newPin != confirmPin

    NovaAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (failedUnlock) R.string.vault_recovery_needed_title
                    else R.string.vault_pin_reset_title
                )
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.vault_pin_reset_text))
                Spacer(Modifier.height(NovaSpacing.md))
                OutlinedTextField(
                    value = codeText,
                    onValueChange = {
                        codeText = it.take(80)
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
                Spacer(Modifier.height(NovaSpacing.sm))
                NewPinPairFields(
                    newPin = newPin,
                    onNewPinChange = { newPin = it },
                    confirmPin = confirmPin,
                    onConfirmPinChange = { confirmPin = it },
                    showMismatch = showMismatch
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = codeText.isNotBlank() && pinMatches && !busy,
                colors = novaDialogButtonColors(),
                onClick = { onSubmit(codeText.toCharArray(), newPin.toCharArray()) }
            ) { Text(stringResource(R.string.vault_pin_reset_submit)) }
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

/** Shared validated New PIN + Confirm PIN fields for L1/L2/L3 reset & rotation dialogs. */
@Composable
private fun NewPinPairFields(
    newPin: String,
    onNewPinChange: (String) -> Unit,
    confirmPin: String,
    onConfirmPinChange: (String) -> Unit,
    showMismatch: Boolean
) {
    PinInputField(
        value = newPin,
        onValueChange = onNewPinChange,
        label = stringResource(R.string.vault_pin_new_label),
        isError = false
    )
    Spacer(Modifier.height(NovaSpacing.sm))
    PinInputField(
        value = confirmPin,
        onValueChange = onConfirmPinChange,
        label = stringResource(R.string.vault_pin_confirm_label),
        isError = showMismatch
    )
    if (showMismatch) {
        Spacer(Modifier.height(NovaSpacing.xs))
        Text(
            text = stringResource(R.string.vault_pin_field_mismatch),
            style = MaterialTheme.typography.bodySmall,
            color = novaErrorInk()
        )
    }
}

/** Set a new 6-digit PIN after OS Screen Lock (L1) verification. */
@Composable
internal fun VaultL1ResetPinDialog(
    busy: Boolean,
    onSubmit: (CharArray) -> Unit,
    onDismiss: () -> Unit
) {
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    val valid = newPin.length == VaultEnvelopeFormat.PIN_LENGTH && newPin == confirmPin
    val showMismatch = confirmPin.length == VaultEnvelopeFormat.PIN_LENGTH && newPin != confirmPin

    NovaAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.vault_l1_reset_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.vault_l1_reset_text))
                Spacer(Modifier.height(NovaSpacing.sm))
                NewPinPairFields(
                    newPin = newPin,
                    onNewPinChange = { newPin = it },
                    confirmPin = confirmPin,
                    onConfirmPinChange = { confirmPin = it },
                    showMismatch = showMismatch
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid && !busy,
                colors = novaDialogButtonColors(),
                onClick = { onSubmit(newPin.toCharArray()) }
            ) { Text(stringResource(R.string.vault_pin_reset_submit)) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = novaDialogButtonColors()
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

/** Single-PIN confirmation dialog used for attaching L1 or exporting an L3 backup. */
@Composable
internal fun VaultConfirmPinActionDialog(
    title: String,
    text: String,
    confirmLabel: String,
    busy: Boolean,
    feedback: VaultPinFeedback,
    outcome: VaultPinActionOutcome,
    onSubmit: (CharArray) -> Unit,
    onEdit: () -> Unit,
    onDismiss: () -> Unit
) {
    var pin by remember { mutableStateOf("") }

    LaunchedEffect(outcome) {
        if (outcome == VaultPinActionOutcome.SUCCEEDED) {
            onDismiss()
        }
    }

    NovaAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(text)
                Spacer(Modifier.height(NovaSpacing.md))
                PinInputField(
                    value = pin,
                    onValueChange = {
                        pin = it
                        onEdit()
                    },
                    label = stringResource(R.string.vault_pin_current_label),
                    isError = outcome == VaultPinActionOutcome.WRONG_PIN
                )
                if (outcome == VaultPinActionOutcome.WRONG_PIN ||
                    feedback.lockoutSecondsRemaining > 0 ||
                    feedback.requiresEscalatedRecovery
                ) {
                    Spacer(Modifier.height(NovaSpacing.xs))
                    Text(
                        text = unlockPinStatusMessage(busy = false, feedback = feedback),
                        style = MaterialTheme.typography.bodySmall,
                        color = novaErrorInk()
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && pin.length == VaultEnvelopeFormat.PIN_LENGTH &&
                    feedback.lockoutSecondsRemaining <= 0 && !feedback.requiresEscalatedRecovery,
                colors = novaDialogButtonColors(),
                onClick = { onSubmit(pin.toCharArray()) }
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = novaDialogButtonColors()
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

/** Restore an encrypted L3 `.novabak` backup with L2 recovery code + new 6-digit PIN. */
@Composable
internal fun VaultRestoreBackupDialog(
    errorRes: Int?,
    busy: Boolean,
    outcome: VaultPinActionOutcome,
    onSubmit: (code: CharArray, newPin: CharArray) -> Unit,
    onEdit: () -> Unit,
    onDismiss: () -> Unit
) {
    var codeText by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }

    LaunchedEffect(outcome) {
        if (outcome == VaultPinActionOutcome.SUCCEEDED) {
            onDismiss()
        }
    }

    val pinMatches = newPin.length == VaultEnvelopeFormat.PIN_LENGTH && newPin == confirmPin
    val showMismatch = confirmPin.length == VaultEnvelopeFormat.PIN_LENGTH && newPin != confirmPin

    NovaAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.vault_backup_restore_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.vault_backup_restore_text))
                Spacer(Modifier.height(NovaSpacing.md))
                OutlinedTextField(
                    value = codeText,
                    onValueChange = {
                        codeText = it.take(80)
                        onEdit()
                    },
                    label = { Text(stringResource(R.string.vault_recovery_input_label)) },
                    placeholder = { Text(stringResource(R.string.vault_recovery_hint)) },
                    singleLine = true,
                    isError = errorRes != null,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorRes != null) {
                    Spacer(Modifier.height(NovaSpacing.xs))
                    Text(
                        text = stringResource(errorRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = novaErrorInk()
                    )
                }
                Spacer(Modifier.height(NovaSpacing.sm))
                NewPinPairFields(
                    newPin = newPin,
                    onNewPinChange = { newPin = it },
                    confirmPin = confirmPin,
                    onConfirmPinChange = { confirmPin = it },
                    showMismatch = showMismatch
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = codeText.isNotBlank() && pinMatches && !busy,
                colors = novaDialogButtonColors(),
                onClick = { onSubmit(codeText.toCharArray(), newPin.toCharArray()) }
            ) { Text(stringResource(R.string.vault_backup_restore_submit)) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = novaDialogButtonColors()
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

/** Change 6-digit PIN while unlocked (`Change PIN` from the Security dialog). */
@Composable
internal fun VaultChangePinDialog(
    busy: Boolean,
    feedback: VaultPinFeedback,
    outcome: VaultPinActionOutcome,
    onSubmit: (currentPin: CharArray, newPin: CharArray) -> Unit,
    onEdit: () -> Unit,
    onDismiss: () -> Unit
) {
    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }

    LaunchedEffect(outcome) {
        if (outcome == VaultPinActionOutcome.SUCCEEDED) {
            onDismiss()
        }
    }

    val valid = currentPin.length == VaultEnvelopeFormat.PIN_LENGTH &&
        newPin.length == VaultEnvelopeFormat.PIN_LENGTH &&
        newPin == confirmPin &&
        feedback.lockoutSecondsRemaining <= 0
    val showMismatch = confirmPin.length == VaultEnvelopeFormat.PIN_LENGTH && newPin != confirmPin

    NovaAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.vault_pin_change_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PinInputField(
                    value = currentPin,
                    onValueChange = {
                        currentPin = it
                        onEdit()
                    },
                    label = stringResource(R.string.vault_pin_current_label),
                    isError = outcome == VaultPinActionOutcome.WRONG_PIN
                )
                if (outcome == VaultPinActionOutcome.WRONG_PIN || feedback.lockoutSecondsRemaining > 0) {
                    Spacer(Modifier.height(NovaSpacing.xs))
                    Text(
                        text = unlockPinStatusMessage(busy = false, feedback = feedback),
                        style = MaterialTheme.typography.bodySmall,
                        color = novaErrorInk()
                    )
                }
                Spacer(Modifier.height(NovaSpacing.sm))
                PinInputField(
                    value = newPin,
                    onValueChange = { newPin = it },
                    label = stringResource(R.string.vault_pin_new_label),
                    isError = false
                )
                Spacer(Modifier.height(NovaSpacing.sm))
                PinInputField(
                    value = confirmPin,
                    onValueChange = { confirmPin = it },
                    label = stringResource(R.string.vault_pin_confirm_label),
                    isError = showMismatch
                )
                if (showMismatch) {
                    Spacer(Modifier.height(NovaSpacing.xs))
                    Text(
                        text = stringResource(R.string.vault_pin_field_mismatch),
                        style = MaterialTheme.typography.bodySmall,
                        color = novaErrorInk()
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid && !busy,
                colors = novaDialogButtonColors(),
                onClick = { onSubmit(currentPin.toCharArray(), newPin.toCharArray()) }
            ) { Text(stringResource(R.string.vault_pin_change_submit)) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = novaDialogButtonColors()
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

/** Confirms the current 6-digit PIN before issuing a fresh recovery code. */
@Composable
internal fun VaultRegenerateRecoveryPinDialog(
    busy: Boolean,
    feedback: VaultPinFeedback,
    outcome: VaultPinActionOutcome,
    onSubmit: (CharArray) -> Unit,
    onEdit: () -> Unit,
    onDismiss: () -> Unit
) {
    var pin by remember { mutableStateOf("") }

    LaunchedEffect(outcome) {
        if (outcome == VaultPinActionOutcome.SUCCEEDED) {
            onDismiss()
        }
    }

    NovaAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.vault_pin_regenerate_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.vault_pin_regenerate_text))
                Spacer(Modifier.height(NovaSpacing.md))
                PinInputField(
                    value = pin,
                    onValueChange = {
                        pin = it
                        onEdit()
                    },
                    label = stringResource(R.string.vault_pin_current_label),
                    isError = outcome == VaultPinActionOutcome.WRONG_PIN
                )
                if (outcome == VaultPinActionOutcome.WRONG_PIN || feedback.lockoutSecondsRemaining > 0) {
                    Spacer(Modifier.height(NovaSpacing.xs))
                    Text(
                        text = unlockPinStatusMessage(busy = false, feedback = feedback),
                        style = MaterialTheme.typography.bodySmall,
                        color = novaErrorInk()
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && pin.length == VaultEnvelopeFormat.PIN_LENGTH &&
                    feedback.lockoutSecondsRemaining <= 0,
                colors = novaDialogButtonColors(),
                onClick = { onSubmit(pin.toCharArray()) }
            ) { Text(stringResource(R.string.vault_recovery_replace)) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = novaDialogButtonColors()
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

/** Security management dialog for unlocked vaults (Change PIN / L1 / L2 / L3 backup). */
@Composable
internal fun VaultSecurityDialog(
    authMode: VaultAuthMode,
    check: VaultRecoveryCheck?,
    busy: Boolean,
    onChangePin: () -> Unit,
    onUpgradeToPin: () -> Unit,
    onVerifyRecovery: (CharArray) -> Unit,
    onClearCheck: () -> Unit,
    onRegenerateRecovery: () -> Unit,
    onDismiss: () -> Unit,
    hasL1SystemLock: Boolean = false,
    canAttachL1SystemLock: Boolean = false,
    onAttachL1SystemLock: (() -> Unit)? = null,
    onExportBackup: (() -> Unit)? = null
) {
    var typed by remember { mutableStateOf("") }
    NovaAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (authMode == VaultAuthMode.PIN_V2) R.string.vault_pin_security_title
                    else R.string.vault_recovery_manager_title
                )
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (authMode == VaultAuthMode.PIN_V2) {
                    Text(
                        text = stringResource(R.string.vault_pin_security_text),
                        style = MaterialTheme.typography.bodySmall,
                        color = novaTextSecondary()
                    )
                    Spacer(Modifier.height(NovaSpacing.sm))
                    VaultSecurityOutlinedButton(
                        text = stringResource(R.string.vault_pin_change_action),
                        icon = Icons.Rounded.Pin,
                        enabled = !busy,
                        onClick = onChangePin
                    )
                    Spacer(Modifier.height(NovaSpacing.md))
                    HorizontalDivider(color = novaGhostBorderColor())
                    Spacer(Modifier.height(NovaSpacing.md))
                    Text(
                        text = stringResource(R.string.vault_l1_security_title),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(Modifier.height(NovaSpacing.xs))
                    Text(
                        text = stringResource(
                            when {
                                hasL1SystemLock -> R.string.vault_l1_enabled_note
                                canAttachL1SystemLock -> R.string.vault_l1_available_note
                                else -> R.string.vault_l1_no_screen_lock
                            }
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = novaTextSecondary()
                    )
                    if (!hasL1SystemLock && canAttachL1SystemLock && onAttachL1SystemLock != null) {
                        Spacer(Modifier.height(NovaSpacing.xs))
                        VaultSecurityOutlinedButton(
                            text = stringResource(R.string.vault_l1_add_action),
                            icon = Icons.Rounded.Fingerprint,
                            enabled = !busy,
                            onClick = onAttachL1SystemLock
                        )
                    }
                    if (onExportBackup != null) {
                        Spacer(Modifier.height(NovaSpacing.md))
                        HorizontalDivider(color = novaGhostBorderColor())
                        Spacer(Modifier.height(NovaSpacing.md))
                        Text(
                            text = stringResource(R.string.vault_backup_security_title),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Spacer(Modifier.height(NovaSpacing.xs))
                        Text(
                            text = stringResource(R.string.vault_backup_security_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = novaTextSecondary()
                        )
                        Spacer(Modifier.height(NovaSpacing.xs))
                        VaultSecurityOutlinedButton(
                            text = stringResource(R.string.vault_backup_export_action),
                            icon = Icons.Rounded.Backup,
                            enabled = !busy,
                            onClick = onExportBackup
                        )
                    }
                    Spacer(Modifier.height(NovaSpacing.md))
                    HorizontalDivider(color = novaGhostBorderColor())
                    Spacer(Modifier.height(NovaSpacing.md))
                } else if (authMode == VaultAuthMode.DEVICE_CREDENTIAL_V1) {
                    Text(
                        text = stringResource(R.string.vault_pin_upgrade_v1_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = novaTextSecondary()
                    )
                    Spacer(Modifier.height(NovaSpacing.xs))
                    VaultSecurityOutlinedButton(
                        text = stringResource(R.string.vault_pin_upgrade_v1),
                        icon = Icons.Rounded.Pin,
                        enabled = !busy,
                        onClick = onUpgradeToPin
                    )
                    Spacer(Modifier.height(NovaSpacing.md))
                    HorizontalDivider(color = novaGhostBorderColor())
                    Spacer(Modifier.height(NovaSpacing.md))
                }

                Text(
                    text = stringResource(R.string.vault_recovery_manager_text),
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(NovaSpacing.sm))
                OutlinedTextField(
                    value = typed,
                    onValueChange = {
                        typed = it.take(80)
                        onClearCheck()
                    },
                    label = { Text(stringResource(R.string.vault_recovery_input_label)) },
                    placeholder = { Text(stringResource(R.string.vault_recovery_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                if (check != null) {
                    Spacer(Modifier.height(NovaSpacing.xs))
                    Text(
                        text = stringResource(
                            when (check) {
                                VaultRecoveryCheck.VERIFIED -> R.string.vault_recovery_verified
                                VaultRecoveryCheck.WRONG -> R.string.vault_recovery_wrong
                                VaultRecoveryCheck.FAILED -> R.string.vault_recovery_check_failed
                            }
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (check == VaultRecoveryCheck.VERIFIED) {
                            novaAccentText()
                        } else {
                            novaErrorInk()
                        }
                    )
                }
                Spacer(Modifier.height(NovaSpacing.sm))
                Text(
                    text = stringResource(R.string.vault_recovery_replace_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = novaTextSecondary()
                )
                TextButton(
                    enabled = !busy,
                    colors = novaDialogButtonColors(),
                    onClick = onRegenerateRecovery
                ) {
                    Text(stringResource(R.string.vault_recovery_replace))
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && typed.isNotBlank(),
                colors = novaDialogButtonColors(),
                onClick = { onVerifyRecovery(typed.toCharArray()) }
            ) {
                Text(stringResource(R.string.vault_recovery_verify))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = novaDialogButtonColors()
            ) {
                Text(stringResource(R.string.vault_recovery_manager_close))
            }
        }
    )
}

@Composable
private fun VaultSecurityOutlinedButton(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val accent = novaAccentText()
    OutlinedButton(
        enabled = enabled,
        onClick = onClick,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = accent),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(NovaSpacing.xs))
        Text(text)
    }
}

@Composable
private fun PinInputField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    isError: Boolean
) {
    OutlinedTextField(
        value = value,
        onValueChange = { raw ->
            val filtered = raw.filter { it in '0'..'9' }.take(VaultEnvelopeFormat.PIN_LENGTH)
            onValueChange(filtered)
        },
        label = { Text(label) },
        singleLine = true,
        isError = isError,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun VaultPapayaButton(
    text: String,
    enabled: Boolean,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector?,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = novaPapayaFill(),
        contentColor = com.nova.downloader.core.designsystem.novaPapayaInk(),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .alpha(if (enabled) 1f else 0.5f)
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
                color = com.nova.downloader.core.designsystem.novaPapayaInk(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
