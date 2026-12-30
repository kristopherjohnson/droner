package net.kristopherjohnson.droner

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import net.kristopherjohnson.droner.ui.DronerScreen
import net.kristopherjohnson.droner.ui.theme.DronerTheme

class MainActivity : ComponentActivity() {

    private val engine by lazy { (application as DronerApplication).droneEngine }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        // Playback works regardless of notification permission; granting simply makes
        // the background media notification visible in the shade on Android 13+.
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        setContent {
            DronerTheme {
                val uiState by engine.uiState.collectAsStateWithLifecycle()
                DronerScreen(
                    uiState = uiState,
                    onStart = {
                        requestNotificationPermissionIfNeeded()
                        engine.start()
                    },
                    onStop = { engine.stop() },
                    onSelectNote = { engine.setNote(it) },
                    onSelectOctave = { engine.setOctave(it) },
                    onVolumeChange = { engine.setVolume(it) },
                    onLowPassChange = { engine.setLowPassNormalized(it) },
                    onReverbChange = { engine.setReverbLevel(it) },
                    onChorusLevelChange = { engine.setChorusLevel(it) },
                    onChorusSpeedChange = { engine.setChorusSpeedNormalized(it) }
                )
            }
        }
    }

    override fun onPause() {
        super.onPause()
        engine.saveStateSync()
    }

    override fun onStop() {
        super.onStop()
        engine.saveStateSync()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
