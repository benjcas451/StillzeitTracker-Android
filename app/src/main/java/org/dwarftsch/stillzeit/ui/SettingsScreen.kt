package org.dwarftsch.stillzeit.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.dwarftsch.stillzeit.R
import org.dwarftsch.stillzeit.data.AppSettings
import org.dwarftsch.stillzeit.data.CertSource
import org.dwarftsch.stillzeit.data.DataSourceMode
import org.dwarftsch.stillzeit.data.DemoService
import org.dwarftsch.stillzeit.data.EntryService
import org.dwarftsch.stillzeit.data.LocalBackupService
import org.dwarftsch.stillzeit.data.breiWasserSichtbar
import org.dwarftsch.stillzeit.data.createConfiguredEntryService
import org.dwarftsch.stillzeit.data.meldung

/** Beschreibung der REST-API (für den Dialog "Aufbau API"). */
private const val API_INFO_TEXT = """
Die App spricht eine REST-API unter der eingestellten Basis-URL an. Alle Antworten sind JSON.

Endpunkte:

• GET <Basis-URL>
  Alle Einträge: {"entries": [...]}

• GET <Basis-URL>?action=heute
  Tagesstatistik: gesamt, links, rechts, beidseitig, flasche, total_ml, total_minuten.
  Dazu die Brei-/Wasser-Felder brei, wasser, total_g_brei, total_ml_wasser sowie
  brei_wasser_aktiv (Stand der Server-Option). "gesamt" zählt weiterhin nur
  Milchmahlzeiten, Brei und Wasser bleiben also außen vor.

• GET <Basis-URL>?action=last
  Letzter Eintrag (oder leeres Objekt)

• GET <Basis-URL>?action=einstellungen
  Einstellung der Familie: {"brei_wasser_aktiv": true|false}

• POST <Basis-URL>?action=einstellungen
  Einstellung ändern, Body {"brei_wasser_aktiv": true} oder {"brei_wasser_aktiv": false} (ein echter Wahrheitswert). Antwort ist der neue Stand. Derselbe Wert wie der Haken auf der Webseite.

• POST <Basis-URL>
  Neuen Eintrag anlegen, Body z. B.:
  {"seite": "Links", "dauer_minuten": 12}
  {"seite": "Links"}
  {"seite": "Flasche", "menge": 120, "flaschen_art": "Pre"}
  {"seite": "Brei", "menge": 90} bzw. {"seite": "Wasser", "menge": 30}
  Optional "create_time" als ISO 8601 mit Zeitzonen-Offset, z. B. 2026-06-10T14:30:00+02:00

• PATCH <Basis-URL>?id=42
  Flasche ändern: {"menge": 150, "flaschen_art": "Mutter"}
  Brei/Wasser ändern: {"menge": 120}
  Stilldauer ändern: {"dauer_minuten": 15}

• DELETE <Basis-URL>?id=42
  Eintrag löschen

Gültige Werte für "seite": Links, Rechts, Beidseitig, Flasche sowie – wenn die Einstellung "Brei & Wasser" der Familie aktiv ist (?action=einstellungen bzw. ?action=heute liefern "brei_wasser_aktiv") – Brei und Wasser. Ist sie aus, liefert der Server Brei und Wasser nirgends aus, auch nicht im Verlauf; gelöscht wird dabei nichts.

Authentifizierung je nach Datenquelle:
• Server (mTLS-API): Client-Zertifikat (client.crt + client.key), optional zusätzlich der Header "X-API-Key: <Key>"
• Server (API-Key): HTTP-Header "X-API-Key: <Key>"
• Server (Cloudflare Access): Header "CF-Access-Client-Id: <ID>" und "CF-Access-Client-Secret: <Secret>", optional zusätzlich "X-API-Key: <Key>"

Ein Eintrag hat die Felder id, create_time, seite, menge (bei Flasche/Wasser in ml, bei Brei in g), einheit ("ml", "g" oder null), flaschen_art (Pre oder Mutter, nur bei Flasche) und dauer_minuten (optionale Stilldauer in Minuten, nur bei Links/Rechts/Beidseitig). Fehler kommen als {"error": "..."} mit passendem HTTP-Statuscode.
"""

/** Beschreibung der lokalen SQLite-Datenbank (für den Dialog "Aufbau Datenbank"). */
private const val DB_INFO_TEXT = """
Im Modus "Lokal (SQLite)" speichert die App alle Einträge in der Datenbank stillzeit_demo.db im app-privaten Speicher. Andere Apps haben keinen Zugriff, es findet keine Synchronisation statt.

Tabelle "entries":

• id
  INTEGER, Primärschlüssel (Auto-Increment)

• create_time
  TEXT, Zeitpunkt als ISO 8601 in UTC gespeichert (dadurch chronologisch sortierbar), Anzeige in lokaler Zeit

• seite
  TEXT: Links, Rechts, Beidseitig, Flasche, Brei oder Wasser

• menge
  INTEGER, Menge (Flasche/Wasser in ml, Brei in g) – sonst NULL

• flaschen_art
  TEXT, Pre oder Mutter – nur bei Flasche gesetzt, bei älteren Einträgen ggf. NULL

• dauer_minuten
  INTEGER, optionale Stilldauer in Minuten – nur bei Links/Rechts/Beidseitig gesetzt, sonst NULL

Die Server-API verwendet dasselbe Datenmodell, Einträge sind also identisch aufgebaut (id, create_time, seite, menge, flaschen_art, dauer_minuten).

Sicherung & Gerätewechsel

Android sichert die App automatisch. Was dabei mitgeht, legt die App bewusst unterschiedlich fest:

• Cloud-Backup (über das Google-Konto)
  Nur die Einträge (SQLite). Die Einstellungen bleiben außen vor, weil dort der API-Key steht – der soll nicht auf fremde Server. Nach einer Wiederherstellung aus der Cloud sind also alle Einträge da, Server-Adresse und API-Key müssen aber neu eingetragen werden.

• Direkter Gerätewechsel (altes Gerät → neues Gerät)
  Zusätzlich die Einstellungen inklusive API-Key. Diese Übertragung läuft Ende-zu-Ende-verschlüsselt unmittelbar zwischen den beiden Geräten.

Den Zertifikats-Ordner für mTLS muss man in beiden Fällen neu auswählen: die Leseberechtigung darauf gilt nur auf dem Gerät, auf dem sie erteilt wurde, und lässt sich technisch nicht mitnehmen.

Davon unabhängig bleibt das manuelle JSON-Backup weiter unten – es nimmt die Einträge mit, egal wohin. Beim Wiederherstellen sind Dateien bis 16 MB zulässig; alles darüber lehnt die App ab, statt beim Einlesen den Arbeitsspeicher zu sprengen.
"""

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    certSource: CertSource,
    onZurueck: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var mode by remember { mutableStateOf(settings.mode) }
    var apiUrl by remember { mutableStateOf(settings.apiBaseUrl) }
    var apiKeyUrl by remember { mutableStateOf(settings.apiKeyBaseUrl) }
    var apiKey by remember { mutableStateOf(settings.apiKey) }
    var mtlsApiKey by remember { mutableStateOf(settings.mtlsApiKey) }
    var cloudflareUrl by remember { mutableStateOf(settings.cloudflareBaseUrl) }
    var cloudflareApiKey by remember { mutableStateOf(settings.cloudflareApiKey) }
    var cfClientId by remember { mutableStateOf(settings.cfAccessClientId) }
    var cfClientSecret by remember { mutableStateOf(settings.cfAccessClientSecret) }
    var certsOk by remember { mutableStateOf(false) }
    var beschaeftigt by remember { mutableStateOf(false) }
    var infoDialog by remember { mutableStateOf<Pair<String, String>?>(null) }
    var restoreBestaetigen by remember { mutableStateOf(false) }

    fun zeige(text: String) {
        scope.launch { snackbar.showSnackbar(text) }
    }

    suspend fun pruefeZertifikate(): Boolean =
        runCatching { certSource.readCredentials() }.isSuccess

    LaunchedEffect(Unit) { certsOk = pruefeZertifikate() }

    // Ordner-Auswahl für die mTLS-Zertifikate (Storage Access Framework).
    val ordnerWahl = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            runCatching { certSource.uebernehmeOrdner(uri) }
                .onFailure { zeige("Fehler bei der Ordnerauswahl: ${it.meldung()}") }
            scope.launch {
                certsOk = pruefeZertifikate()
                zeige(if (certsOk) "Zertifikate gefunden" else "Keine Zertifikate gefunden")
            }
        }
    }

    // Backup-Export: Ziel-Datei über den System-Speichern-Dialog wählen.
    val backupSpeichern = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            beschaeftigt = true
            scope.launch {
                runCatching {
                    val json = LocalBackupService.exportJson(DemoService(context).exportRows())
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use {
                            it.write(json.toByteArray(Charsets.UTF_8))
                        } ?: error("Datei ließ sich nicht schreiben.")
                    }
                }.fold(
                    onSuccess = { zeige("Backup gespeichert") },
                    onFailure = { zeige("Backup fehlgeschlagen: ${it.meldung()}") },
                )
                beschaeftigt = false
            }
        }
    }

    // Backup-Restore: Quelldatei wählen, validieren, Bestand ersetzen.
    val backupOeffnen = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            beschaeftigt = true
            scope.launch {
                runCatching {
                    val text = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use {
                            LocalBackupService.leseBegrenzt(it)
                        } ?: error("Datei ließ sich nicht lesen.")
                    }
                    val rows = LocalBackupService.parseUndValidiere(text)
                    DemoService(context).replaceAll(rows)
                    rows.size
                }.fold(
                    onSuccess = { zeige("$it Einträge wiederhergestellt") },
                    onFailure = { zeige("Wiederherstellung fehlgeschlagen: ${it.meldung()}") },
                )
                beschaeftigt = false
            }
        }
    }

    Scaffold(
        topBar = { MhKopf(titel = "Einstellungen", onZurueck = onZurueck) },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = Mh.farben.bg,
    ) { innenAbstand ->
        val f = Mh.farben
        Column(
            modifier = Modifier
                .padding(innenAbstand)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Mh.rand)
                .padding(bottom = Mh.abstand8),
        ) {
            MhGruppenLabel("Datenquelle")
            ModusZeile(
                gewaehlt = mode == DataSourceMode.API,
                titel = "Server (mTLS-API)",
                untertitel = "Synchronisation per Client-Zertifikat",
            ) { mode = DataSourceMode.API; settings.mode = mode }
            MhTrennlinie()
            ModusZeile(
                gewaehlt = mode == DataSourceMode.API_KEY,
                titel = "Server (API-Key)",
                untertitel = "API-Key empfohlen (statt Zertifikat)",
            ) { mode = DataSourceMode.API_KEY; settings.mode = mode }
            MhTrennlinie()
            ModusZeile(
                gewaehlt = mode == DataSourceMode.CLOUDFLARE,
                titel = "Server (Cloudflare Access)",
                untertitel = "Zugang per Service Token",
            ) { mode = DataSourceMode.CLOUDFLARE; settings.mode = mode }
            MhTrennlinie()
            ModusZeile(
                gewaehlt = mode == DataSourceMode.DEMO,
                titel = "Lokal (SQLite)",
                untertitel = "Einträge bleiben nur auf diesem Gerät",
            ) { mode = DataSourceMode.DEMO; settings.mode = mode }

            if (mode == DataSourceMode.API_KEY) {
                MhGruppenLabel("Server (API-Key)")
                Column(verticalArrangement = Arrangement.spacedBy(Mh.abstand4)) {
                    UrlFeld(wert = apiKeyUrl, onAenderung = {
                        apiKeyUrl = it
                        settings.apiKeyBaseUrl = it
                    })
                    ApiKeyFeld(
                        wert = apiKey,
                        hinweis = "Empfohlen. Ohne API-Key nur für interne Testzwecke.",
                        onAenderung = {
                            apiKey = it
                            settings.apiKey = it
                        },
                    )
                }
            }

            // Cloudflare Access prüft das Service Token am Rand und reicht die
            // Anfrage erst danach an den Server weiter. Der Zusatz-Key ist wie
            // im mTLS-Modus optional — für Server, die dahinter weiter ihren
            // eigenen Key verlangen.
            if (mode == DataSourceMode.CLOUDFLARE) {
                MhGruppenLabel("Server (Cloudflare Access)")
                Column(verticalArrangement = Arrangement.spacedBy(Mh.abstand4)) {
                    UrlFeld(wert = cloudflareUrl, onAenderung = {
                        cloudflareUrl = it
                        settings.cloudflareBaseUrl = it
                    })
                    ApiKeyFeld(
                        wert = cfClientId,
                        titel = "Client-ID",
                        hinweis = "Client-ID des Service Tokens, endet üblicherweise auf „.access“.",
                        onAenderung = {
                            cfClientId = it
                            settings.cfAccessClientId = it
                        },
                    )
                    ApiKeyFeld(
                        wert = cfClientSecret,
                        titel = "Client-Secret",
                        hinweis = "Beide Teile nötig. Service Tokens laufen ab, " +
                            "standardmäßig nach einem Jahr.",
                        onAenderung = {
                            cfClientSecret = it
                            settings.cfAccessClientSecret = it
                        },
                    )
                    ApiKeyFeld(
                        wert = cloudflareApiKey,
                        hinweis = "Nur nötig, wenn der Server hinter Cloudflare " +
                            "zusätzlich einen Key erwartet.",
                        onAenderung = {
                            cloudflareApiKey = it
                            settings.cloudflareApiKey = it
                        },
                    )
                }
            }

            if (mode == DataSourceMode.API) {
                MhGruppenLabel("Server (mTLS-API)")
                Column(verticalArrangement = Arrangement.spacedBy(Mh.abstand4)) {
                    UrlFeld(wert = apiUrl, onAenderung = {
                        apiUrl = it
                        settings.apiBaseUrl = it
                    })
                    // Zusätzlich zum Client-Zertifikat: Server, die beides prüfen,
                    // brauchen den Key im X-API-Key-Header. Leer lassen = nur mTLS.
                    ApiKeyFeld(
                        wert = mtlsApiKey,
                        hinweis = "Nur nötig, wenn der Server zusätzlich zum " +
                            "Zertifikat einen Key erwartet. Leer lassen für reines mTLS.",
                        onAenderung = {
                            mtlsApiKey = it
                            settings.mtlsApiKey = it
                        },
                    )
                }
                Spacer(Modifier.height(Mh.abstand4))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = Mh.abstand2),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MhSymbol(
                        if (certsOk) R.drawable.ic_mh_check else R.drawable.ic_mh_alert,
                        null,
                        farbe = if (certsOk) f.successFg else f.danger,
                    )
                    Spacer(Modifier.width(Mh.abstand3))
                    Column {
                        Text(
                            if (certsOk) "Zertifikate gefunden" else "Keine Zertifikate gefunden",
                            style = MhTypo.body,
                            color = f.textStrong,
                        )
                        Text(
                            certSource.locationLabel ?: "Kein Ordner ausgewählt",
                            style = MhTypo.small,
                            color = f.textSecondary,
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Mh.abstand2),
                    verticalArrangement = Arrangement.spacedBy(Mh.abstand2),
                ) {
                    MhZweitButton(
                        "Zertifikats-Ordner wählen",
                        { ordnerWahl.launch(null) },
                        symbol = R.drawable.ic_mh_folder,
                    )
                    MhTextButton(
                        "Erneut prüfen",
                        {
                            scope.launch {
                                certsOk = pruefeZertifikate()
                                zeige(if (certsOk) "Zertifikate gefunden" else "Keine Zertifikate gefunden")
                            }
                        },
                        symbol = R.drawable.ic_mh_refresh,
                    )
                }
            }

            MhGruppenLabel("Brei & Wasser")
            // Im Server-Betrieb ist das die Einstellung der Familie: derselbe
            // Haken wie auf der Webseite, gespeichert auf dem Server. Nur wo
            // kein Server sie führt (lokaler Modus, älterer Server), gilt der
            // Schalter allein auf diesem Gerät.
            var lokalAktiviert by remember { mutableStateOf(settings.breiWasserAktiviert) }
            var serverStand by remember(mode) { mutableStateOf(settings.serverBreiWasser()) }
            var speichert by remember { mutableStateOf(false) }
            val verlaufSpeicher = remember { VerlaufSpeicher(context) }
            val serverBetrieb = mode != DataSourceMode.DEMO

            suspend fun <T> mitDienst(aufruf: suspend (EntryService) -> T): T {
                val dienst = createConfiguredEntryService(context, settings, certSource)
                try {
                    return aufruf(dienst)
                } finally {
                    dienst.dispose()
                }
            }

            fun uebernimm(neu: Boolean?) {
                // Der gespeicherte Verlauf gehört zum alten Stand.
                if (neu != settings.serverBreiWasser()) verlaufSpeicher.leeren()
                settings.merkeServerBreiWasser(neu)
                serverStand = neu
            }

            // Beim Öffnen (und nach einem Wechsel der Datenquelle) frisch vom
            // Server lesen: der Haken kann woanders umgestellt worden sein.
            LaunchedEffect(mode) {
                if (!serverBetrieb) return@LaunchedEffect
                runCatching { mitDienst { it.getBreiWasserAktiv() } }.onSuccess { uebernimm(it) }
            }

            fun umschalten(neu: Boolean) {
                if (!serverBetrieb) {
                    lokalAktiviert = neu
                    settings.breiWasserAktiviert = neu
                    return
                }
                if (speichert) return
                speichert = true
                scope.launch {
                    try {
                        val ergebnis = mitDienst { dienst ->
                            // Kennt der Server die Einstellung nicht, bleibt
                            // der Schalter eine Sache dieses Geräts.
                            if (dienst.getBreiWasserAktiv() == null) null else dienst.setBreiWasserAktiv(neu)
                        }
                        uebernimm(ergebnis)
                        if (ergebnis == null) {
                            lokalAktiviert = neu
                            settings.breiWasserAktiviert = neu
                        }
                    } catch (fehler: Throwable) {
                        zeige("Brei & Wasser nicht geändert: ${fehler.meldung()}")
                    } finally {
                        speichert = false
                    }
                }
            }

            val angezeigt = breiWasserSichtbar(server = serverStand.takeIf { serverBetrieb }, lokal = lokalAktiviert)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .toggleable(
                        value = angezeigt,
                        enabled = !speichert,
                        role = Role.Switch,
                        onValueChange = ::umschalten,
                    )
                    .padding(vertical = Mh.abstand2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Brei & Wasser erfassen",
                        style = MhTypo.body.copy(fontWeight = FontWeight.Medium),
                        color = f.textStrong,
                    )
                    Text(
                        if (serverBetrieb && serverStand != null) {
                            "Zusätzliche Auswahl für Brei (g) und Wasser (ml). Gilt für die " +
                                "ganze Familie – auch auf der Webseite und anderen Geräten."
                        } else {
                            "Zusätzliche Auswahl für Brei (g) und Wasser (ml)."
                        },
                        style = MhTypo.small,
                        color = f.textSecondary,
                    )
                }
                Spacer(Modifier.width(Mh.abstand3))
                Switch(
                    checked = angezeigt,
                    onCheckedChange = null,
                    enabled = !speichert,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = f.onPrimary,
                        checkedTrackColor = f.primary,
                        checkedBorderColor = f.primary,
                        uncheckedThumbColor = f.textTertiary,
                        uncheckedTrackColor = f.surfaceSubtle,
                        uncheckedBorderColor = f.borderStrong,
                    ),
                )
            }
            // Ein Server ohne diese Einstellung kann Brei und Wasser trotzdem
            // mit 400 ablehnen. Das ist ein Hinweis, kein Riegel.
            if (serverBetrieb && serverStand == null && lokalAktiviert) {
                MhHinweis(
                    "Dieser Server hat die Einstellung für deine Familie nicht gemeldet. " +
                        "Der Schalter gilt deshalb nur auf diesem Gerät; legst du Brei " +
                        "oder Wasser an, kann der Server den Eintrag ablehnen.",
                    art = MhHinweisArt.Warnung,
                    modifier = Modifier.padding(top = Mh.abstand2),
                )
            }

            if (mode == DataSourceMode.DEMO) {
                MhGruppenLabel("Backup")
                Column(verticalArrangement = Arrangement.spacedBy(Mh.abstand2)) {
                    MhZweitButton(
                        if (beschaeftigt) "Bitte warten …" else "Zu Google Drive speichern",
                        { backupSpeichern.launch(LocalBackupService.dateiname()) },
                        symbol = R.drawable.ic_mh_upload,
                        enabled = !beschaeftigt,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    MhZweitButton(
                        "Backup wiederherstellen",
                        { restoreBestaetigen = true },
                        symbol = R.drawable.ic_mh_download,
                        enabled = !beschaeftigt,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "Im Dateidialog Google Drive als Ziel wählen.",
                        style = MhTypo.small,
                        color = f.textSecondary,
                    )
                }
            }

            MhGruppenLabel("Erklärung")
            MhListenZeile(
                "Aufbau API",
                symbol = R.drawable.ic_mh_cloud,
                pfeil = true,
                onClick = { infoDialog = "Aufbau API" to API_INFO_TEXT.trim() },
            )
            MhTrennlinie()
            MhListenZeile(
                "Aufbau Datenbank",
                symbol = R.drawable.ic_mh_info,
                pfeil = true,
                onClick = { infoDialog = "Aufbau Datenbank" to DB_INFO_TEXT.trim() },
            )
        }
    }

    infoDialog?.let { (titel, text) ->
        InfoDialog(titel = titel, text = text, onSchliessen = { infoDialog = null })
    }

    if (restoreBestaetigen) {
        AlertDialog(
            onDismissRequest = { restoreBestaetigen = false },
            title = { Text("Backup wiederherstellen", style = MhTypo.h2) },
            text = {
                Text(
                    "Alle aktuell lokal gespeicherten Einträge werden durch den Inhalt " +
                        "des Backups ersetzt. Dieser Vorgang kann nicht rückgängig gemacht werden.",
                    style = MhTypo.body,
                )
            },
            confirmButton = {
                MhTextButton("Backup auswählen", {
                    restoreBestaetigen = false
                    backupOeffnen.launch(arrayOf("application/json"))
                })
            },
            dismissButton = {
                MhTextButton("Abbrechen", { restoreBestaetigen = false }, farbe = Mh.farben.textSecondary)
            },
        )
    }
}

/** Auswahlzeile mit Optionsfeld: Titel, Nebentext, ganze Zeile tippbar. */
@Composable
private fun ModusZeile(
    gewaehlt: Boolean,
    titel: String,
    untertitel: String,
    onWahl: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .selectable(selected = gewaehlt, role = Role.RadioButton, onClick = onWahl)
            .padding(vertical = Mh.abstand2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = gewaehlt,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = Mh.farben.primary,
                unselectedColor = Mh.farben.borderStrong,
            ),
        )
        Spacer(Modifier.width(Mh.abstand3))
        Column {
            Text(titel, style = MhTypo.body.copy(fontWeight = FontWeight.Medium), color = Mh.farben.textStrong)
            Text(untertitel, style = MhTypo.small, color = Mh.farben.textSecondary)
        }
    }
}

/** Eingabefeld für einen API-Key: verdeckt, mit Auge zum Aufdecken. */
@Composable
private fun ApiKeyFeld(
    wert: String,
    hinweis: String,
    onAenderung: (String) -> Unit,
    titel: String = "API-Key (optional)",
) {
    var sichtbar by remember { mutableStateOf(false) }
    MhFeld(titel, hinweis = hinweis) {
        OutlinedTextField(
            value = wert,
            onValueChange = onAenderung,
            singleLine = true,
            textStyle = MhTypo.body,
            colors = mhFeldFarben(),
            shape = MhFeldForm,
            visualTransformation = if (sichtbar) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            trailingIcon = {
                MhSymbolButton(
                    if (sichtbar) R.drawable.ic_mh_eye_off else R.drawable.ic_mh_eye,
                    if (sichtbar) "Verbergen" else "Anzeigen",
                    { sichtbar = !sichtbar },
                )
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Eingabefeld für eine API-Basis-URL. */
@Composable
private fun UrlFeld(wert: String, onAenderung: (String) -> Unit) {
    MhFeld("API-URL", hinweis = "Basis-URL der API inkl. abschließendem /") {
        OutlinedTextField(
            value = wert,
            onValueChange = onAenderung,
            singleLine = true,
            textStyle = MhTypo.body,
            colors = mhFeldFarben(),
            shape = MhFeldForm,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
