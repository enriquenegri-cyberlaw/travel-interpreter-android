package com.travelinterpreter.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.travelinterpreter.app.ui.ConversationViewModel
import com.travelinterpreter.app.ui.TravelInterpreterScreen
import com.travelinterpreter.app.ui.theme.TravelInterpreterTheme

class MainActivity : ComponentActivity() {

    private val viewModel: ConversationViewModel by viewModels {
        ConversationViewModel.Factory(applicationContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val lifecycleOwner = LocalLifecycleOwner.current

            // Request RECORD_AUDIO only when ViewModel emits a request after the user taps Speak.
            val micPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { isGranted ->
                val showRationaleAfterDenial = !isGranted &&
                    ActivityCompat.shouldShowRequestPermissionRationale(
                        this@MainActivity,
                        Manifest.permission.RECORD_AUDIO
                    )
                viewModel.onRecordPermissionResult(
                    granted = isGranted,
                    shouldShowPermissionRationaleAfterDenial = showRationaleAfterDenial
                )
            }

            LaunchedEffect(viewModel) {
                viewModel.permissionRequests.collect {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }

            // Stop active microphone capture and TTS playback cleanly when the app moves to background.
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_STOP && !isChangingConfigurations) {
                        viewModel.onAppBackgrounded()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            TravelInterpreterTheme {
                TravelInterpreterScreen(
                    uiState = uiState,
                    onSelectLanguageA = viewModel::selectLanguageA,
                    onSelectLanguageB = viewModel::selectLanguageB,
                    onSwapLanguages = viewModel::swapLanguages,
                    onSpeakSide = { side ->
                        val granted = ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED

                        val showRationale = !granted &&
                            ActivityCompat.shouldShowRequestPermissionRationale(
                                this@MainActivity,
                                Manifest.permission.RECORD_AUDIO
                            )

                        viewModel.onSpeakClicked(
                            side = side,
                            hasRecordAudioPermission = granted,
                            shouldShowPermissionRationale = showRationale
                        )
                    },
                    onFinishListening = viewModel::finishListening,
                    onCancelListening = viewModel::cancelListening,
                    onToggleMute = viewModel::toggleMute,
                    onReplayEntry = viewModel::replayTranslation,
                    onStopSpeaking = viewModel::stopSpeaking,
                    onRetryEntry = viewModel::retryTranslation,
                    onClearConversation = viewModel::clearConversation,
                    onDismissBanner = viewModel::dismissBanner,
                    onConfirmPermissionRationale = viewModel::onPermissionRationaleConfirmed,
                    onDismissPermissionDialog = viewModel::dismissPermissionDialog,
                    onOpenAppSettings = ::openAppSettings
                )
            }
        }
    }

    private fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null)
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            startActivity(intent)
        } catch (_: Throwable) {
            // Ignore if settings activity is unavailable on restricted device profiles.
        }
    }
}
