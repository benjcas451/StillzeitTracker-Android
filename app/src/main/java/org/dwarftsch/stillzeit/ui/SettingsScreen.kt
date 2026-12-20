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
Kurz gesagt

Im Modus "Lokal (SQLite)" bleibt alles auf diesem Gerät. Dann ist diese Seite nicht nötig.

In den Server-Modi speichert die App ihre Einträge auf einem eigenen Server, damit mehrere Geräte dieselben Daten sehen. Dafür braucht der Server eine kleine Schnittstelle (API), die die Aufrufe unten beantwortet. Diese Schnittstelle gehört nicht zur App, man richtet sie selbst ein.

Eigenen Server einrichten

1. Man braucht Webspace oder einen Server mit HTTPS, PHP und einer MariaDB- oder MySQL-Datenbank. Ein übliches Hosting-Paket genügt, wenn es neben GET und POST auch die Methoden PATCH und DELETE durchlässt. Die App ändert und löscht Einträge damit.
2. In der Datenbank die Tabelle anlegen. Der Befehl dafür steht unter "Aufbau Datenbank".
3. Einen Ordner anlegen, zum Beispiel https://example.org/stillzeit-tracker/api/, und dort eine Datei index.php ablegen, die die Aufrufe unten beantwortet. Diese Seite enthält alles, was ein Entwickler oder eine KI braucht, um die Datei zu schreiben.
4. Einen langen, zufälligen API-Key festlegen. Der Server antwortet nur, wenn die Anfrage ihn im Header "X-API-Key" mitbringt, sonst mit dem Status 401.
5. In der App die Datenquelle "Server (API-Key)" wählen, als API-URL den Ordner mit Schrägstrich am Ende eintragen (https://example.org/stillzeit-tracker/api/) und den Key hinterlegen. Die App hängt keinen Dateinamen an. Diese Adresse heißt unten <Basis-URL>.

Grundregeln

• Alle Antworten sind JSON in UTF-8. Zahlen stehen als Zahlen im JSON, nicht als Text in Anführungszeichen.
• Fehler kommen als {"error": "Text"} mit passendem HTTP-Status: 400 bei falscher Eingabe, 401 bei fehlendem oder falschem Key, 404 wenn es den Eintrag nicht gibt, 405 bei einer Methode, die der Server nicht kennt.
• Zeitpunkte speichert der Server in UTC. In den Antworten stehen sie als ISO 8601 mit Zeitzonen-Versatz, zum Beispiel 2026-06-10T14:30:00+02:00.
• "Heute" und "gestern" sind Kalendertage. Der Server der Entwickler rechnet sie in der Zeitzone Europe/Berlin.
• Ein Eintrag sieht in allen Antworten gleich aus:
  {"id": 42, "create_time": "2026-06-10T14:30:00+02:00", "seite": "Flasche", "menge": 120, "einheit": "ml", "flaschen_art": "Pre", "dauer_minuten": null}
  "seite": Links, Rechts, Beidseitig, Flasche, Brei oder Wasser, genau so geschrieben. Einträge mit einem anderen Wert blendet die App aus.
  "menge": nur bei Flasche und Wasser (in ml) und bei Brei (in g), sonst null.
  "einheit": "ml", "g" oder null, passend zu "seite". Fehlt das Feld, leitet die App die Einheit selbst ab.
  "flaschen_art": Pre oder Mutter, nur bei Flasche, sonst null.
  "dauer_minuten": Stilldauer in Minuten, nur bei Links, Rechts und Beidseitig, sonst null.

Diese Aufrufe braucht die App

• GET <Basis-URL>
  Füllt die Liste auf der Startseite.
  Antwort: {"entries": [Eintrag, Eintrag]}
  Der Server liefert die Einträge von heute und gestern, neueste zuerst. Ältere Einträge bleiben gespeichert und zählen im Verlauf mit.

• GET <Basis-URL>?action=heute
  Füllt die Zahlen unter "Heute".
  Antwort: {"gesamt": 8, "links": 3, "rechts": 2, "beidseitig": 1, "flasche": 2, "total_ml": 240, "total_minuten": 75, "brei": 1, "wasser": 2, "total_g_brei": 90, "total_ml_wasser": 60, "brei_wasser_aktiv": true}
  "links", "rechts", "beidseitig", "flasche", "brei" und "wasser" sind die Anzahl der Einträge heute.
  "gesamt" zählt nur die Milchmahlzeiten (Links, Rechts, Beidseitig, Flasche). Brei und Wasser zählen dort nicht mit.
  "total_ml" ist die Flaschenmenge heute, "total_minuten" die Stilldauer, "total_g_brei" und "total_ml_wasser" sind die Mengen an Brei und Wasser.
  "brei_wasser_aktiv" ist der Stand der Einstellung "Brei & Wasser", siehe unten.
  Fehlt eine Zahl, rechnet die App mit 0.

• POST <Basis-URL>
  Legt einen Eintrag an. Body je nach Art:
  {"seite": "Links", "dauer_minuten": 12}
  {"seite": "Links"}
  {"seite": "Flasche", "menge": 120, "flaschen_art": "Pre"}
  {"seite": "Brei", "menge": 90}
  {"seite": "Wasser", "menge": 30}
  Dazu wahlweise "create_time" als ISO 8601 mit Zeitzonen-Versatz, zum Beispiel "2026-06-10T14:30:00+02:00". Fehlt das Feld, nimmt der Server die aktuelle Zeit.
  Bei Flasche, Brei und Wasser ist "menge" Pflicht (0 oder mehr). "flaschen_art" und "dauer_minuten" sind freiwillig.
  Antwort: Status 201 und der neue Eintrag.
  Bei unbekannter Seite, fehlender Menge oder falscher Flaschenart kommt 400.

• PATCH <Basis-URL>?id=42
  Ändert einen Eintrag.
  Flasche: {"menge": 150, "flaschen_art": "Mutter"}
  Brei oder Wasser: {"menge": 120}
  Stilldauer: {"dauer_minuten": 15}
  Antwort: {"success": true, "id": 42} und dazu die geänderten Felder. Die App wertet nur aus, ob der Aufruf geklappt hat.
  Gibt es die ID nicht oder passt die Änderung nicht zur Art des Eintrags, kommt 404. "flaschen_art" bei einem Eintrag, der keine Flasche ist, ergibt 400.
  Kann die Wear-OS-Uhr kein PATCH senden, schickt sie POST mit dem Header "X-HTTP-Method-Override: PATCH". Der Server der Entwickler behandelt das wie PATCH.

• DELETE <Basis-URL>?id=42
  Löscht einen Eintrag.
  Antwort: {"success": true}. Gibt es die ID nicht, kommt 404.

• GET <Basis-URL>?action=einstellungen
  Liest die Einstellung "Brei & Wasser" der Familie: {"brei_wasser_aktiv": true} oder {"brei_wasser_aktiv": false}. Solange nie etwas gespeichert wurde, gilt false.

• POST <Basis-URL>?action=einstellungen
  Ändert die Einstellung. Body: {"brei_wasser_aktiv": true} oder {"brei_wasser_aktiv": false}. Es muss ein echter Wahrheitswert sein, kein Text und keine Zahl, sonst kommt 400.
  Antwort: der neue Stand, im selben Format wie beim Lesen.

• GET <Basis-URL>?action=verlauf&zeitraum=7t
  Liefert die fertig gerechneten Diagramme für die Ansicht "Verlauf". Zeiträume: 7t, 30t, 6m, 1j. Bei einem anderen Wert kommt 400.
  Der Aufbau der Antwort steht weiter unten. Die Antwort muss "version": 1 tragen. Fehlt dieser Aufruf auf dem Server, zeigt nur die Ansicht "Verlauf" eine Meldung statt der Diagramme, alles andere funktioniert.

Sprechen die Uhr-Apps den Server direkt an, nutzen sie dieselben Aufrufe: Liste, Anlegen und Ändern, die Apple Watch zusätzlich action=heute.

Brei & Wasser

Die Einstellung gilt für die ganze Familie und liegt auf dem Server. Die App liest sie bei jedem Laden aus action=heute und in den Einstellungen aus action=einstellungen. Der Schalter "Brei & Wasser erfassen" schreibt sie mit POST zurück.

• Eingeschaltet: Brei und Wasser sind als "seite" erlaubt und erscheinen in Liste, Tageszahlen und Verlauf.
• Ausgeschaltet: Der Server lehnt neue Brei- und Wasser-Einträge mit 400 ab und liefert vorhandene nirgends aus, auch nicht im Verlauf. In action=heute stehen "brei", "wasser", "total_g_brei" und "total_ml_wasser" dann auf 0. Gelöscht wird nichts. Nach dem Einschalten sind die Einträge wieder da.
• Ein eigener Server ohne diese Einstellung lässt "brei_wasser_aktiv" in action=heute weg und antwortet auf GET action=einstellungen mit einem leeren Objekt {}. Dann gilt der Schalter nur auf dem jeweiligen Gerät, und der Server sollte Brei und Wasser immer annehmen. Antwortet er auf action=einstellungen mit einem Fehler, lässt sich der Schalter in der App nicht umstellen.

Weitere Aufrufe des Servers

Die App nutzt sie nicht. Sie sind praktisch für andere Programme, etwa eine Haussteuerung.

• GET <Basis-URL>?action=last
  Letzter Eintrag, aufgebaut wie oben, dazu "zeit_kurz": "14:30". Ohne Einträge: {}

• DELETE <Basis-URL>?action=last
  Löscht den letzten Eintrag. Antwort: {"success": true} und dazu die Felder des gelöschten Eintrags samt "zeit_kurz". Ohne Einträge kommt 404.

• PATCH und DELETE mit der ID im Pfad statt als "?id=42": <Basis-URL>entries/42

• POST mit dem Header "X-HTTP-Method-Override: DELETE" wirkt wie DELETE. Das hilft Programmen, die kein DELETE senden können. Für PATCH gilt dasselbe.

Antwort von action=verlauf

Der Server rechnet alles aus, die App zeichnet nur. Beispiel, gekürzt:

{"version": 1, "app": "stillzeit", "zeitraum": "7t", "zeitzone": "Europe/Berlin",
 "von": "2026-06-04", "bis": "2026-06-10", "buendel": "tag",
 "achse": [{"von": "2026-06-04", "bis": "2026-06-04", "label": "Do", "lang": "Donnerstag, 04.06.2026", "teilweise": false}],
 "zusammenfassung": [{"name": "Ø Mahlzeiten pro Tag", "wert": 8.0, "einheit": ""}],
 "diagramme": [{"id": "mahlzeiten", "art": "balken", "titel": "Mahlzeiten pro Tag", "einheit": "", "gestapelt": true,
   "reihen": [{"id": "brust", "name": "Brust", "farbe": "data-1", "werte": [6, 7, null]}]}]}

• "achse" hat einen Eintrag je Balken, von alt nach neu. Bei 7t und 30t ist das ein Tag, bei 6m eine Kalenderwoche (26 Wochen), bei 1j ein Monat (12 Monate). "label" ist die kurze Beschriftung, "lang" die ausgeschriebene. "teilweise" ist wahr beim Abschnitt, der noch läuft: heute, die laufende Woche oder der laufende Monat.
• Bei Woche und Monat stehen die Werte als Durchschnitt pro Tag.
• "zusammenfassung" sind die Kennzahlen über den Diagrammen.
• Jedes Diagramm hat "id", "art", "titel" und "einheit".
  art "balken": "gestapelt" (wahr oder falsch) und "reihen". Jede Reihe hat "id", "name", "farbe" und "werte" mit genau so vielen Zahlen wie "achse". null bedeutet Lücke, 0 bedeutet nichts an diesem Tag.
  art "kurve": wie Balken, als Linie gezeichnet.
  art "kreis": "segmente" mit "id", "name", "farbe" und "wert".
• "farbe" ist ein Name von "data-1" bis "data-6", kein Farbwert.

Der Server der Entwickler liefert für den Stillzeit-Tracker: Balken "Mahlzeiten pro Tag" (gestapelt nach Brust, Flasche und Brei), Kurve "Stillzeit pro Tag" in Minuten, Kurve "Flasche pro Tag" in Millilitern und Kreis "Anteile" (Links, Rechts, Beidseitig, Flasche, Brei, Wasser). Die Kennzahlen heißen "Ø Mahlzeiten pro Tag", "Ø Stillzeit pro Tag" und "Ø Flasche pro Tag". Wasser zählt nicht als Mahlzeit. Die Reihe Brei erscheint nur, wenn es im Zeitraum Brei-Einträge gibt. Ist "Brei & Wasser" ausgeschaltet, fehlen Brei und Wasser überall. Die App zeichnet jedes Diagramm, das der Server schickt.

Anmeldung

• Die App sendet den Header "X-API-Key: <Key>" in allen Server-Modi mit, sobald ein Key eingetragen ist.
• "Server (API-Key)": Der Key ist der einzige Schutz. Unbedingt HTTPS verwenden.
• "Server (mTLS-API)": ein Client-Zertifikat (client.crt und client.key). Der Key ist hier ein freiwilliger Zusatz. Das Zertifikat prüft der Webserver, nicht die index.php. Der Server der Entwickler verlangt bei gültigem Zertifikat keinen Key.
• "Server (Cloudflare Access)": die Header "CF-Access-Client-Id: <ID>" und "CF-Access-Client-Secret: <Secret>". Cloudflare prüft sie, bevor die Anfrage den Server erreicht. Auch hier ist das Key-Feld in der App freiwillig. Der Server der Entwickler verlangt den Key aber weiterhin.
• Ohne gültige Anmeldung antwortet der Server mit 401 und {"error": "Unauthorized"}.
"""

/** Beschreibung der Datenbank auf dem Gerät und der Tabelle eines eigenen Servers (Dialog "Aufbau Datenbank"). */
private const val DB_INFO_TEXT = """
Es gibt zwei Datenbanken, je nach Datenquelle: eine auf diesem Gerät und eine auf dem eigenen Server.

Auf diesem Gerät (Modus "Lokal (SQLite)")

Die App speichert alle Einträge in der Datenbank stillzeit_demo.db im app-privaten Speicher. Andere Apps haben keinen Zugriff, es findet keine Synchronisation statt. Die App legt die Tabelle selbst an, man muss nichts einrichten.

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

Die Zahlen unter "Heute" rechnet die App aus diesen Einträgen. Die Liste zeigt heute und gestern. Ältere Einträge bleiben gespeichert und sind im JSON-Backup enthalten. Die Ansicht "Verlauf" zeigt in diesem Modus nur Beispieldaten, echte Diagramme rechnet ein Server. Ob Brei und Wasser angeboten werden, bestimmt hier der Schalter "Brei & Wasser erfassen" auf diesem Gerät.

Auf dem eigenen Server (Server-Modi)

Der Server braucht eine Tabelle mit denselben Feldern. Für MariaDB oder MySQL legt dieser Befehl sie an:

CREATE TABLE still_data (
  id INT AUTO_INCREMENT PRIMARY KEY,
  create_time DATETIME NOT NULL,
  seite VARCHAR(16) NOT NULL,
  menge INT NULL,
  flaschen_art VARCHAR(16) NULL,
  dauer_minuten INT NULL,
  KEY idx_create_time (create_time)
) CHARACTER SET utf8mb4;

• create_time: Zeitpunkt in UTC
• seite: Links, Rechts, Beidseitig, Flasche, Brei oder Wasser
• menge: nur bei Flasche und Wasser (ml) und bei Brei (g), sonst NULL
• flaschen_art: Pre oder Mutter, nur bei Flasche, sonst NULL
• dauer_minuten: Stilldauer in Minuten, nur bei Links, Rechts und Beidseitig, sonst NULL

Die Einheit (ml oder g) steht nicht in der Tabelle. Der Server leitet sie aus "seite" ab.

Wer eine ältere Tabelle ohne Flaschenart oder Dauer hat, ergänzt die Spalten so:

ALTER TABLE still_data ADD COLUMN flaschen_art VARCHAR(16) NULL AFTER menge;
ALTER TABLE still_data ADD COLUMN dauer_minuten INT NULL AFTER flaschen_art;

Die Einstellung "Brei & Wasser" ist ein einzelner Ja/Nein-Wert für die ganze Familie. Der Server der Entwickler legt ihn in einer kleinen Datei ab, nicht in der Datenbank. Ein eigener Server kann ihn ablegen, wo er will. Solange nichts gespeichert ist, gilt nein. Wird die Einstellung ausgeschaltet, bleiben Brei- und Wasser-Einträge in der Tabelle, der Server zeigt sie nur nicht mehr.

Welche Aufrufe der Server beantworten muss, steht unter "Aufbau API".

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
