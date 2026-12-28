package com.pixel.player.presentation.components.player

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.media.MediaRouter2
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixel.player.R
import com.pixel.player.presentation.components.SegmentedActionGroup
import com.pixel.player.presentation.components.pressMorphClip
import com.pixel.player.presentation.viewmodel.AudioOutputDevice
import com.pixel.player.presentation.viewmodel.AudioOutputKind
import com.pixel.player.presentation.viewmodel.AudioOutputViewModel
import com.pixel.player.ui.theme.RoundedSans
import kotlin.math.roundToInt
import timber.log.Timber

private enum class ConnectSheetTab { CAST, OUTPUT }
private enum class VolumeControlMode { SYSTEM, APP }

/**
 * Material 3 Expressive "Connect device" sheet with Cast / Output tabs, an active-device
 * highlight card with switchable System / App volume slider, connected audio outputs list,
 * system output picker, and Bluetooth Settings shortcut.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AudioOutputBottomSheet(
    sheetState: SheetState,
    onDismiss: () -> Unit,
    isPlaying: Boolean = false,
    viewModel: AudioOutputViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val outputs by viewModel.outputs.collectAsStateWithLifecycle()
    val appVolume by viewModel.appVolume.collectAsStateWithLifecycle()

    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val maxSystemVolume = remember(audioManager) {
        (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)
    }
    var systemVolumeFraction by remember(audioManager) {
        mutableFloatStateOf(
            ((audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0).toFloat() / maxSystemVolume)
                .coerceIn(0f, 1f)
        )
    }

    // Keep system volume slider synchronized with hardware volume buttons while the sheet is open.
    DisposableEffect(context, audioManager, maxSystemVolume) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val current = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: return
                systemVolumeFraction = (current.toFloat() / maxSystemVolume).coerceIn(0f, 1f)
            }
        }
        runCatching {
            ContextCompat.registerReceiver(
                context,
                receiver,
                IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
                ContextCompat.RECEIVER_EXPORTED
            )
        }
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    DisposableEffect(viewModel) {
        viewModel.setPickerActive(true)
        onDispose { viewModel.setPickerActive(false) }
    }

    var activeTab by rememberSaveable { mutableStateOf(ConnectSheetTab.OUTPUT) }
    var volumeMode by rememberSaveable { mutableStateOf(VolumeControlMode.SYSTEM) }

    val activeOutput = outputs.firstOrNull { it.isActive } ?: outputs.firstOrNull()
    val connectedBluetooth = outputs.firstOrNull { it.kind == AudioOutputKind.Bluetooth }

    PlayerSheetTheme {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            dragHandle = null,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header: "Connect device" + Refresh + Close
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.connect_device_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontFamily = RoundedSans,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconButton(
                            onClick = { viewModel.refreshOutputs() },
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.connect_device_refresh_cd),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cd_close),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // Segmented Cast | Output pill switcher
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ConnectTabChip(
                            selected = activeTab == ConnectSheetTab.CAST,
                            icon = Icons.Rounded.Cast,
                            label = stringResource(R.string.connect_device_tab_cast),
                            onClick = { activeTab = ConnectSheetTab.CAST },
                            modifier = Modifier.weight(1f)
                        )
                        ConnectTabChip(
                            selected = activeTab == ConnectSheetTab.OUTPUT,
                            icon = Icons.Rounded.Headphones,
                            label = stringResource(R.string.connect_device_tab_output),
                            onClick = { activeTab = ConnectSheetTab.OUTPUT },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = {
                        fadeIn(tween(160)) togetherWith fadeOut(tween(120))
                    },
                    label = "connectDeviceTab"
                ) { tab ->
                    when (tab) {
                        ConnectSheetTab.OUTPUT -> {
                            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                // Active device highlight card + System/App volume slider
                                ActiveDeviceVolumeCard(
                                    activeOutput = activeOutput,
                                    isPlaying = isPlaying,
                                    volumeMode = volumeMode,
                                    onVolumeModeChange = { volumeMode = it },
                                    sliderValue = if (volumeMode == VolumeControlMode.SYSTEM) {
                                        systemVolumeFraction
                                    } else {
                                        appVolume
                                    },
                                    sliderSteps = if (volumeMode == VolumeControlMode.SYSTEM) {
                                        (maxSystemVolume - 1).coerceAtLeast(0)
                                    } else {
                                        0
                                    },
                                    onSliderChange = { next ->
                                        if (volumeMode == VolumeControlMode.SYSTEM) {
                                            systemVolumeFraction = next
                                            val index = (next * maxSystemVolume).roundToInt()
                                                .coerceIn(0, maxSystemVolume)
                                            audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)
                                        } else {
                                            viewModel.setAppVolume(next)
                                        }
                                    }
                                )

                                // "Play on" device list
                                if (outputs.isNotEmpty()) {
                                    Text(
                                        text = stringResource(R.string.connect_device_play_on),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontFamily = RoundedSans,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(start = 4.dp)
                                    )
                                    AudioOutputList(
                                        outputs = outputs,
                                        onSelectOutput = viewModel::selectOutput
                                    )
                                }

                                // Quick actions: More devices + Bluetooth Settings
                                OutputUtilityCard(
                                    icon = Icons.Rounded.Devices,
                                    iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                    iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    title = stringResource(R.string.player_audio_output_more_devices),
                                    subtitle = stringResource(
                                        if (hasSystemOutputSwitcher()) {
                                            R.string.player_audio_output_more_devices_subtitle
                                        } else {
                                            R.string.player_audio_output_bluetooth_settings_subtitle
                                        }
                                    ),
                                    onClick = { openSystemOutputSwitcher(context) }
                                )

                                OutputUtilityCard(
                                    icon = Icons.Rounded.Bluetooth,
                                    iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                    iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    title = stringResource(R.string.connect_device_bluetooth_settings),
                                    subtitle = connectedBluetooth?.name
                                        ?: stringResource(R.string.connect_device_bluetooth_subtitle),
                                    onClick = {
                                        context.startSettings(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                                    }
                                )
                            }
                        }

                        ConnectSheetTab.CAST -> {
                            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Surface(
                                    shape = RoundedCornerShape(24.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(20.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Cast,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                            Column {
                                                Text(
                                                    text = stringResource(R.string.connect_device_cast_heading),
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontFamily = RoundedSans,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = stringResource(R.string.connect_device_cast_body),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Button(
                                            onClick = { openSystemOutputSwitcher(context) },
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(46.dp)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.connect_device_cast_open_picker),
                                                fontFamily = RoundedSans,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }

                                OutputUtilityCard(
                                    icon = Icons.Rounded.Wifi,
                                    iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                    iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    title = stringResource(R.string.connect_device_wifi_settings),
                                    subtitle = stringResource(R.string.connect_device_wifi_subtitle),
                                    onClick = {
                                        context.startSettings(Intent(Settings.ACTION_WIFI_SETTINGS))
                                    }
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun ConnectTabChip(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = tween(180),
        label = "connectTabContainer"
    )
    val content by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(180),
        label = "connectTabContent"
    )
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = container,
        modifier = modifier.height(44.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontFamily = RoundedSans,
                fontWeight = FontWeight.SemiBold,
                color = content
            )
        }
    }
}

@Composable
private fun ActiveDeviceVolumeCard(
    activeOutput: AudioOutputDevice?,
    isPlaying: Boolean,
    volumeMode: VolumeControlMode,
    onVolumeModeChange: (VolumeControlMode) -> Unit,
    sliderValue: Float,
    sliderSteps: Int,
    onSliderChange: (Float) -> Unit,
) {
    var dropdownExpanded by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val statusText = if (isPlaying) {
        stringResource(R.string.connect_device_status_playing)
    } else {
        stringResource(R.string.connect_device_status_paused)
    }

    Surface(
        shape = RoundedCornerShape(26.dp),
        color = colors.tertiaryContainer,
        contentColor = colors.onTertiaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(colors.onTertiaryContainer.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = activeOutput?.kind?.icon() ?: Icons.Rounded.PhoneAndroid,
                        contentDescription = null,
                        tint = colors.onTertiaryContainer,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeOutput?.name ?: stringResource(R.string.player_audio_output_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontFamily = RoundedSans,
                        fontWeight = FontWeight.Bold,
                        color = colors.onTertiaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = RoundedSans,
                        color = colors.onTertiaryContainer.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = null,
                        tint = colors.onTertiaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.connect_device_volume_label),
                        style = MaterialTheme.typography.labelLarge,
                        fontFamily = RoundedSans,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onTertiaryContainer
                    )
                }

                Box {
                    Surface(
                        onClick = { dropdownExpanded = true },
                        shape = CircleShape,
                        color = colors.onTertiaryContainer.copy(alpha = 0.14f),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(
                                    if (volumeMode == VolumeControlMode.SYSTEM) {
                                        R.string.connect_device_volume_mode_system_short
                                    } else {
                                        R.string.connect_device_volume_mode_app_short
                                    }
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = RoundedSans,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onTertiaryContainer
                            )
                            Icon(
                                imageVector = Icons.Rounded.ArrowDropDown,
                                contentDescription = null,
                                tint = colors.onTertiaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = dropdownExpanded,
                        onDismissRequest = { dropdownExpanded = false },
                        shape = RoundedCornerShape(18.dp),
                        containerColor = colors.surfaceContainerHighest
                    ) {
                        DropdownMenuItem(
                            leadingIcon = {
                                Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, modifier = Modifier.size(20.dp))
                            },
                            text = {
                                Text(
                                    text = stringResource(R.string.connect_device_volume_mode_system),
                                    fontFamily = RoundedSans
                                )
                            },
                            trailingIcon = {
                                if (volumeMode == VolumeControlMode.SYSTEM) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            },
                            onClick = {
                                onVolumeModeChange(VolumeControlMode.SYSTEM)
                                dropdownExpanded = false
                            }
                        )
                        DropdownMenuItem(
                            leadingIcon = {
                                Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(20.dp))
                            },
                            text = {
                                Text(
                                    text = stringResource(R.string.connect_device_volume_mode_app),
                                    fontFamily = RoundedSans
                                )
                            },
                            trailingIcon = {
                                if (volumeMode == VolumeControlMode.APP) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            },
                            onClick = {
                                onVolumeModeChange(VolumeControlMode.APP)
                                dropdownExpanded = false
                            }
                        )
                    }
                }
            }

            Slider(
                value = sliderValue.coerceIn(0f, 1f),
                onValueChange = onSliderChange,
                steps = sliderSteps,
                colors = SliderDefaults.colors(
                    thumbColor = colors.onTertiaryContainer,
                    activeTrackColor = colors.onTertiaryContainer,
                    inactiveTrackColor = colors.onTertiaryContainer.copy(alpha = 0.24f),
                    activeTickColor = colors.tertiaryContainer.copy(alpha = 0.7f),
                    inactiveTickColor = colors.onTertiaryContainer.copy(alpha = 0.55f),
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun AudioOutputList(
    outputs: List<AudioOutputDevice>,
    onSelectOutput: (Int) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    SegmentedActionGroup {
        outputs.forEach { output ->
            val containerColor = animateColorAsState(
                targetValue = if (output.isActive) colors.secondaryContainer else colors.surfaceContainerHigh,
                animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                label = "audioOutputRowContainer"
            )
            val contentColor = if (output.isActive) colors.onSecondaryContainer else colors.onSurface
            val interactionSource = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pressMorphClip(interactionSource)
                    .drawBehind { drawRect(containerColor.value) }
                    .selectable(
                        selected = output.isActive,
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        role = Role.RadioButton,
                        onClick = { onSelectOutput(output.id) }
                    )
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Icon(
                    imageVector = output.kind.icon(),
                    contentDescription = null,
                    tint = if (output.isActive) colors.onSecondaryContainer else colors.onSurfaceVariant
                )
                Text(
                    text = output.name,
                    style = if (output.isActive) {
                        MaterialTheme.typography.bodyLargeEmphasized
                    } else {
                        MaterialTheme.typography.bodyLarge
                    },
                    fontFamily = RoundedSans,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (output.isActive) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.presentation_batch_g_cd_selected),
                        tint = contentColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun OutputUtilityCard(
    icon: ImageVector,
    iconContainer: Color,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(iconContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = RoundedSans,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = RoundedSans,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/** Android 12 and 13 have an output switcher too, but no way for an app to open it. */
private fun hasSystemOutputSwitcher(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
        Build.VERSION.SDK_INT == Build.VERSION_CODES.R

/** The system's output switcher, else Bluetooth settings to connect a paired device. */
private fun openSystemOutputSwitcher(context: Context) {
    val isShown = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
            runCatching { MediaRouter2.getInstance(context).showSystemOutputSwitcher() }.getOrDefault(false)
        Build.VERSION.SDK_INT == Build.VERSION_CODES.R -> context.startSettings(
            Intent(ACTION_MEDIA_OUTPUT_PANEL).putExtra(EXTRA_PANEL_PACKAGE_NAME, context.packageName)
        )
        else -> false
    }
    if (!isShown) context.startSettings(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
}

/** Returns whether there is an activity for [intent]. */
private fun Context.startSettings(intent: Intent): Boolean = try {
    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (e: ActivityNotFoundException) {
    Timber.w(e, "No activity to pick an audio output")
    false
}

/** The output panel of Android 11's Settings app, whose names are not in the SDK. */
private const val ACTION_MEDIA_OUTPUT_PANEL = "com.android.settings.panel.action.MEDIA_OUTPUT"
private const val EXTRA_PANEL_PACKAGE_NAME = "com.android.settings.panel.extra.PACKAGE_NAME"

internal fun AudioOutputKind.icon(): ImageVector = when (this) {
    AudioOutputKind.PhoneSpeaker -> Icons.Rounded.PhoneAndroid
    AudioOutputKind.Wired -> Icons.Rounded.Headphones
    AudioOutputKind.Usb -> Icons.Rounded.Usb
    AudioOutputKind.Bluetooth -> Icons.Rounded.Bluetooth
    AudioOutputKind.HearingAid -> Icons.Rounded.Hearing
    AudioOutputKind.Other -> Icons.Rounded.Speaker
}
