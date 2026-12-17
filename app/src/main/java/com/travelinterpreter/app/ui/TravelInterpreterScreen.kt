package com.travelinterpreter.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.travelinterpreter.app.model.ActiveListeningState
import com.travelinterpreter.app.model.BannerSeverity
import com.travelinterpreter.app.model.ConversationSide
import com.travelinterpreter.app.model.ConversationUiState
import com.travelinterpreter.app.model.MicrophonePermissionDialogState
import com.travelinterpreter.app.model.StatusBanner
import com.travelinterpreter.app.model.TranscriptEntry
import com.travelinterpreter.app.model.TranslationStatus
import com.travelinterpreter.app.model.TravelLanguage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TravelInterpreterScreen(
    uiState: ConversationUiState,
    onSelectLanguageA: (TravelLanguage) -> Unit,
    onSelectLanguageB: (TravelLanguage) -> Unit,
    onSwapLanguages: () -> Unit,
    onSpeakSide: (ConversationSide) -> Unit,
    onFinishListening: () -> Unit,
    onCancelListening: () -> Unit,
    onToggleMute: () -> Unit,
    onReplayEntry: (String) -> Unit,
    onStopSpeaking: () -> Unit,
    onRetryEntry: (String) -> Unit,
    onClearConversation: () -> Unit,
    onDismissBanner: () -> Unit,
    onConfirmPermissionRationale: () -> Unit,
    onDismissPermissionDialog: () -> Unit,
    onOpenAppSettings: () -> Unit
) {
    var showClearConfirmation by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(uiState.transcript.size) {
        if (uiState.transcript.isNotEmpty()) {
            listState.animateScrollToItem(uiState.transcript.lastIndex)
        }
    }

    // Dedicated TalkBack live region so spoken status announcements work consistently across Android versions
    uiState.accessibilityAnnouncement?.let { announcement ->
        Box(
            modifier = Modifier
                .size(1.dp)
                .semantics {
                    liveRegion = if (announcement.assertive) {
                        LiveRegionMode.Assertive
                    } else {
                        LiveRegionMode.Polite
                    }
                    contentDescription = announcement.message
                }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Travel Interpreter",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.semantics { heading() }
                        )
                        if (uiState.isMuted) {
                            Text(
                                text = "Audio muted • Captions active",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = onToggleMute,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = if (uiState.isMuted) {
                                Icons.AutoMirrored.Filled.VolumeOff
                            } else {
                                Icons.AutoMirrored.Filled.VolumeUp
                            },
                            contentDescription = if (uiState.isMuted) {
                                "Unmute translated speech"
                            } else {
                                "Mute translated speech"
                            }
                        )
                    }
                    IconButton(
                        onClick = { showClearConfirmation = true },
                        enabled = uiState.transcript.isNotEmpty() && !uiState.isListening,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Clear conversation"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 3.dp,
                shadowElevation = 6.dp,
                color = MaterialTheme.colorScheme.surface
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(modifier = Modifier.widthIn(max = 760.dp)) {
                        val activeListening = uiState.activeListening
                        if (activeListening != null) {
                            ActiveListeningPanel(
                                listeningState = activeListening,
                                onFinishListening = onFinishListening,
                                onCancelListening = onCancelListening
                            )
                        } else {
                            DualSpeakControls(
                                languageA = uiState.languageA,
                                languageB = uiState.languageB,
                                onSpeakSide = onSpeakSide
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
            ) {
                LanguageSelectorBar(
                    languageA = uiState.languageA,
                    languageB = uiState.languageB,
                    enabled = !uiState.isListening,
                    onSelectLanguageA = onSelectLanguageA,
                    onSelectLanguageB = onSelectLanguageB,
                    onSwapLanguages = onSwapLanguages
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                uiState.statusBanner?.let { banner ->
                    StatusBannerCard(
                        banner = banner,
                        onDismiss = onDismissBanner
                    )
                }

                if (uiState.transcript.isEmpty()) {
                    EmptyTranscriptGuide(
                        languageA = uiState.languageA,
                        languageB = uiState.languageB,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(
                            items = uiState.transcript,
                            key = { it.id }
                        ) { entry ->
                            TranscriptEntryCard(
                                entry = entry,
                                isSpeaking = uiState.speakingEntryId == entry.id,
                                isMuted = uiState.isMuted,
                                onReplay = {
                                    if (uiState.speakingEntryId == entry.id) {
                                        onStopSpeaking()
                                    } else {
                                        onReplayEntry(entry.id)
                                    }
                                },
                                onRetry = { onRetryEntry(entry.id) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showClearConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearConfirmation = false },
            title = { Text("Clear conversation?") },
            text = {
                Text("This removes all current transcript captions from memory.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirmation = false
                        onClearConversation()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Clear")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmation = false }) {
                    Text("Keep")
                }
            }
        )
    }

    when (uiState.permissionDialog) {
        MicrophonePermissionDialogState.Hidden -> Unit

        is MicrophonePermissionDialogState.Rationale -> {
            AlertDialog(
                onDismissRequest = onDismissPermissionDialog,
                title = { Text("Microphone access needed") },
                text = {
                    Text(
                        "Travel Interpreter uses your microphone only when you tap a Speak button so it can recognize your spoken phrase and translate it."
                    )
                },
                confirmButton = {
                    Button(onClick = onConfirmPermissionRationale) {
                        Text("Continue")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismissPermissionDialog) {
                        Text("Not now")
                    }
                }
            )
        }

        MicrophonePermissionDialogState.PermanentlyDenied -> {
            AlertDialog(
                onDismissRequest = onDismissPermissionDialog,
                title = { Text("Enable Microphone in Settings") },
                text = {
                    Text(
                        "Microphone permission is turned off for Travel Interpreter. Open App Settings, select Permissions → Microphone, and allow access while using the app."
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onDismissPermissionDialog()
                            onOpenAppSettings()
                        }
                    ) {
                        Text("Open App Settings")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismissPermissionDialog) {
                        Text("Close")
                    }
                }
            )
        }
    }
}

@Composable
private fun LanguageSelectorBar(
    languageA: TravelLanguage,
    languageB: TravelLanguage,
    enabled: Boolean,
    onSelectLanguageA: (TravelLanguage) -> Unit,
    onSelectLanguageB: (TravelLanguage) -> Unit,
    onSwapLanguages: () -> Unit
) {
    val configuration = LocalConfiguration.current
    val useVerticalLayout = configuration.screenWidthDp < 360 || configuration.fontScale >= 1.35f

    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        if (useVerticalLayout) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LanguageDropdownField(
                    roleLabel = "Language A",
                    selectedLanguage = languageA,
                    enabled = enabled,
                    isPrimarySide = true,
                    onSelectLanguage = onSelectLanguageA,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    OutlinedButton(
                        onClick = onSwapLanguages,
                        enabled = enabled,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SwapHoriz,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Swap languages (${languageA.englishName} ↔ ${languageB.englishName})")
                    }
                }
                LanguageDropdownField(
                    roleLabel = "Language B",
                    selectedLanguage = languageB,
                    enabled = enabled,
                    isPrimarySide = false,
                    onSelectLanguage = onSelectLanguageB,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LanguageDropdownField(
                    roleLabel = "Language A",
                    selectedLanguage = languageA,
                    enabled = enabled,
                    isPrimarySide = true,
                    onSelectLanguage = onSelectLanguageA,
                    modifier = Modifier.weight(1f)
                )

                IconButton(
                    onClick = onSwapLanguages,
                    enabled = enabled,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.SwapHoriz,
                        contentDescription = "Swap selected languages, currently ${languageA.englishName} and ${languageB.englishName}"
                    )
                }

                LanguageDropdownField(
                    roleLabel = "Language B",
                    selectedLanguage = languageB,
                    enabled = enabled,
                    isPrimarySide = false,
                    onSelectLanguage = onSelectLanguageB,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun LanguageDropdownField(
    roleLabel: String,
    selectedLanguage: TravelLanguage,
    enabled: Boolean,
    isPrimarySide: Boolean,
    onSelectLanguage: (TravelLanguage) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val containerColor = if (isPrimarySide) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = if (isPrimarySide) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }

    Box(modifier = modifier) {
        OutlinedCard(
            onClick = { if (enabled) expanded = true },
            enabled = enabled,
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.outlinedCardColors(
                containerColor = containerColor,
                contentColor = contentColor
            ),
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 54.dp)
                .semantics {
                    contentDescription = "$roleLabel selector, currently ${selectedLanguage.englishName}"
                }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = roleLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = contentColor.copy(alpha = 0.85f)
                    )
                    Text(
                        text = selectedLanguage.englishName,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.Default.ArrowDropDown,
                    contentDescription = null
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            TravelLanguage.entries.forEach { language ->
                val isSelected = language == selectedLanguage
                DropdownMenuItem(
                    text = {
                        Text(
                            text = language.selectorDisplayLabel,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    trailingIcon = if (isSelected) {
                        {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Selected"
                            )
                        }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        onSelectLanguage(language)
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )
            }
        }
    }
}

@Composable
private fun DualSpeakControls(
    languageA: TravelLanguage,
    languageB: TravelLanguage,
    onSpeakSide: (ConversationSide) -> Unit
) {
    val configuration = LocalConfiguration.current
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val stackButtons = maxWidth < 380.dp || configuration.fontScale >= 1.3f
        val labelA = "Speak ${languageA.englishName}"
        val labelB = "Speak ${languageB.englishName}"

        if (stackButtons) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SpeakActionButton(
                    label = labelA,
                    contentDescription = "$labelA, translates into ${languageB.englishName}",
                    isPrimarySide = true,
                    onClick = { onSpeakSide(ConversationSide.SIDE_A) },
                    modifier = Modifier.fillMaxWidth()
                )
                SpeakActionButton(
                    label = labelB,
                    contentDescription = "$labelB, translates into ${languageA.englishName}",
                    isPrimarySide = false,
                    onClick = { onSpeakSide(ConversationSide.SIDE_B) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SpeakActionButton(
                    label = labelA,
                    contentDescription = "$labelA, translates into ${languageB.englishName}",
                    isPrimarySide = true,
                    onClick = { onSpeakSide(ConversationSide.SIDE_A) },
                    modifier = Modifier.weight(1f)
                )
                SpeakActionButton(
                    label = labelB,
                    contentDescription = "$labelB, translates into ${languageA.englishName}",
                    isPrimarySide = false,
                    onClick = { onSpeakSide(ConversationSide.SIDE_B) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SpeakActionButton(
    label: String,
    contentDescription: String,
    isPrimarySide: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = if (isPrimarySide) {
        ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        )
    } else {
        ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.secondary,
            contentColor = MaterialTheme.colorScheme.onSecondary
        )
    }

    Button(
        onClick = onClick,
        colors = colors,
        shape = RoundedCornerShape(16.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 62.dp)
            .semantics { this.contentDescription = contentDescription }
    ) {
        Icon(
            imageVector = Icons.Default.Mic,
            contentDescription = null,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ActiveListeningPanel(
    listeningState: ActiveListeningState,
    onFinishListening: () -> Unit,
    onCancelListening: () -> Unit
) {
    val direction = listeningState.direction
    val statusHeadline = if (listeningState.isFinishing) {
        "Finishing ${direction.sourceLanguageName} speech…"
    } else {
        "Listening in ${direction.sourceLanguageName} → ${direction.targetLanguageName}"
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
        ),
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary),
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                liveRegion = LiveRegionMode.Polite
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.GraphicEq,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary
                )
                Text(
                    text = statusHeadline,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "LIVE SPEECH PREVIEW (${direction.sourceLanguageName.uppercase()})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = listeningState.interimText.ifEmpty {
                            if (listeningState.isReadyForSpeech) {
                                "Speak clearly into the microphone…"
                            } else {
                                "Starting microphone…"
                            }
                        },
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = onFinishListening,
                    enabled = !listeningState.isFinishing,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 54.dp)
                        .semantics {
                            contentDescription =
                                "Done speaking ${direction.sourceLanguageName} and translate to ${direction.targetLanguageName}"
                        }
                ) {
                    Icon(imageVector = Icons.Default.Stop, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Done")
                }

                OutlinedButton(
                    onClick = onCancelListening,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.onTertiaryContainer),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 54.dp)
                        .semantics {
                            contentDescription = "Cancel listening without adding to conversation"
                        }
                ) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Cancel")
                }
            }
        }
    }
}

@Composable
private fun StatusBannerCard(
    banner: StatusBanner,
    onDismiss: () -> Unit
) {
    val (containerColor, contentColor, borderColor) = when (banner.severity) {
        BannerSeverity.ERROR -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            MaterialTheme.colorScheme.error
        )

        BannerSeverity.WARNING -> Triple(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            MaterialTheme.colorScheme.tertiary
        )

        BannerSeverity.INFO -> Triple(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.outline
        )
    }

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor
        ),
        border = BorderStroke(1.5.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = null,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = banner.message,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Dismiss message"
                )
            }
        }
    }
}

@Composable
private fun EmptyTranscriptGuide(
    languageA: TravelLanguage,
    languageB: TravelLanguage,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Translate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp)
            )
            Text(
                text = "Ready for two-way conversation",
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Tap “Speak ${languageA.englishName}” or “Speak ${languageB.englishName}” below. Spoken phrases will be transcribed, translated, and spoken aloud with clear dual-language captions.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun TranscriptEntryCard(
    entry: TranscriptEntry,
    isSpeaking: Boolean,
    isMuted: Boolean,
    onReplay: () -> Unit,
    onRetry: () -> Unit
) {
    val isSideA = entry.direction.side == ConversationSide.SIDE_A
    val accentBorderColor = if (isSideA) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.secondary
    }
    val headerContainerColor = if (isSideA) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val headerContentColor = if (isSideA) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }

    OutlinedCard(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.5.dp, accentBorderColor),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Surface(
                color = headerContainerColor,
                contentColor = headerContentColor,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = entry.direction.summaryLabel,
                        style = MaterialTheme.typography.labelLarge
                    )
                    if (isSpeaking) {
                        Text(
                            text = "Speaking…",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Original recognized utterance
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Original (${entry.direction.sourceLanguageName})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = entry.originalText,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                // Translated caption / progress / non-blocking retry state
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Translation (${entry.direction.targetLanguageName})",
                        style = MaterialTheme.typography.labelMedium,
                        color = accentBorderColor
                    )

                    when (val status = entry.translationStatus) {
                        TranslationStatus.Translating -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(vertical = 4.dp)
                            ) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Translating into ${entry.direction.targetLanguageName}…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        is TranslationStatus.Translated -> {
                            Text(
                                text = status.translatedText,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            entry.ttsWarning?.let { warning ->
                                Text(
                                    text = warning,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                val replayLabel = when {
                                    isSpeaking -> "Stop"
                                    isMuted -> "Replay (Muted)"
                                    else -> "Replay ${entry.direction.targetLanguageName}"
                                }
                                FilledTonalButton(
                                    onClick = onReplay,
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .semantics {
                                            contentDescription = if (isSpeaking) {
                                                "Stop speaking ${entry.direction.targetLanguageName} translation"
                                            } else {
                                                "Replay ${entry.direction.targetLanguageName} translation aloud"
                                            }
                                        }
                                ) {
                                    Icon(
                                        imageVector = if (isSpeaking) {
                                            Icons.Default.Stop
                                        } else {
                                            Icons.AutoMirrored.Filled.VolumeUp
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(text = replayLabel)
                                }
                            }
                        }

                        is TranslationStatus.Failed -> {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = status.errorMessage,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    if (status.retryable) {
                                        OutlinedButton(
                                            onClick = onRetry,
                                            border = BorderStroke(
                                                1.5.dp,
                                                MaterialTheme.colorScheme.onErrorContainer
                                            ),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                                            ),
                                            modifier = Modifier
                                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                                .semantics {
                                                    contentDescription =
                                                        "Retry translating original ${entry.direction.sourceLanguageName} phrase into ${entry.direction.targetLanguageName}"
                                                }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Refresh,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Retry translation")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
