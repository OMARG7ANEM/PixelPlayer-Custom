package com.pixel.player.presentation.components.player

import android.text.BidiFormatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixel.player.R
import com.pixel.player.data.service.TrackResumePrompt
import com.pixel.player.data.service.TrackResumePromptBus
import com.pixel.player.data.service.player.VideoPlaybackBridge
import com.pixel.player.presentation.viewmodel.PlayerViewModel
import com.pixel.player.ui.theme.RoundedSans
import com.pixel.player.utils.formatDuration

/**
 * Observes [TrackResumePromptBus] and presents the Material 3 Expressive
 * "Pick up where you left off?" dialog whenever a track with a saved position starts.
 */
@Composable
fun TrackResumePromptHost(playerViewModel: PlayerViewModel) {
    val prompt by TrackResumePromptBus.prompt.collectAsStateWithLifecycle()
    val isVideoFullscreen by VideoPlaybackBridge.isFullscreenOpen.collectAsStateWithLifecycle()
    // When Fullscreen Video is open, FullscreenVideoContent renders the prompt directly inside
    // its own top window layer so it is never trapped behind the video Dialog.
    if (isVideoFullscreen) return
    val current = prompt ?: return

    TrackResumePromptDialog(
        prompt = current,
        onResume = {
            TrackResumePromptBus.clear(current.mediaId)
            playerViewModel.seekTo(current.positionMs)
        },
        onStartOver = {
            // Playback already started from 0:00 while this prompt was shown, so clear the saved
            // resume point and dismiss without seeking back to 0:00 and replaying the first seconds.
            TrackResumePromptBus.startOver(current.mediaId)
        },
        onDismiss = {
            TrackResumePromptBus.clear(current.mediaId)
        }
    )
}

@Composable
private fun TrackResumePromptDialog(
    prompt: TrackResumePrompt,
    onResume: () -> Unit,
    onStartOver: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true)
    ) {
        TrackResumePromptCard(
            prompt = prompt,
            onResume = onResume,
            onStartOver = onStartOver,
        )
    }
}

@Composable
internal fun TrackResumePromptCard(
    prompt: TrackResumePrompt,
    onResume: () -> Unit,
    onStartOver: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val formattedTime = remember(prompt.positionMs) { formatDuration(prompt.positionMs) }
    val safeTitle = remember(prompt.songTitle) {
        BidiFormatter.getInstance().unicodeWrap(prompt.songTitle)
    }

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        modifier = modifier.fillMaxWidth()
    ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Rounded.Replay,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )

                Spacer(Modifier.height(16.dp))

                Text(
                    text = stringResource(R.string.resume_prompt_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontFamily = RoundedSans,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(10.dp))

                Text(
                    text = stringResource(R.string.resume_prompt_body, safeTitle, formattedTime),
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = RoundedSans,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(22.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onResume,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.resume_prompt_action_resume, formattedTime),
                            style = MaterialTheme.typography.labelLarge,
                            fontFamily = RoundedSans,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    FilledTonalButton(
                        onClick = onStartOver,
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.resume_prompt_action_start_over),
                            style = MaterialTheme.typography.labelLarge,
                            fontFamily = RoundedSans,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
}
