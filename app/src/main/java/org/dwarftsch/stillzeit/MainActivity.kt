package org.dwarftsch.stillzeit

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import org.dwarftsch.stillzeit.ui.HomeScreen
import org.dwarftsch.stillzeit.ui.HomeViewModel
import org.dwarftsch.stillzeit.ui.SettingsScreen
import org.dwarftsch.stillzeit.ui.MhTheme

class MainActivity : ComponentActivity() {
    private var warSchonSichtbar = false

    override fun onStart() {
        super.onStart()
        // Zurück im Vordergrund: Der Haken „Brei & Wasser“ der Familie kann
        // inzwischen auf der Webseite oder einem anderen Gerät umgestellt
        // worden sein. Beim ersten Start lädt das ViewModel ohnehin alles.
        if (warSchonSichtbar) {
            ViewModelProvider(this)[HomeViewModel::class.java].einstellungenAbgleichen()
        }
        warSchonSichtbar = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MhTheme {
                val viewModel: HomeViewModel = viewModel()
                var zeigeEinstellungen by remember { mutableStateOf(false) }

                if (zeigeEinstellungen) {
                    // Beim Verlassen der Einstellungen die (womöglich neue)
                    // Datenquelle übernehmen — wie in der Flutter-App.
                    BackHandler {
                        zeigeEinstellungen = false
                        viewModel.datenquelleNeuAufbauen()
                    }
                    SettingsScreen(
                        settings = viewModel.settings,
                        certSource = viewModel.certSource,
                        onZurueck = {
                            zeigeEinstellungen = false
                            viewModel.datenquelleNeuAufbauen()
                        },
                    )
                } else {
                    HomeScreen(
                        viewModel = viewModel,
                        onEinstellungen = { zeigeEinstellungen = true },
                    )
                }
            }
        }
    }
}
