# Stillzeit (Android + Wear OS)

Native Android-App zum Erfassen von Still- und Flaschenmahlzeiten, mit
eigenständiger Wear-OS-App. Kotlin, Jetpack Compose, AGP 9 mit Built-in
Kotlin. Portiert von einer Flutter-App — Bestandsdaten und -einstellungen
werden beim Update nahtlos übernommen (Details unten).

Schwester-Repo: **StillzeitTracker-XCode** (iOS + watchOS, gleicher
Funktionsumfang, gleiches Design, gleiches Watch-Protokoll).

---

## Module

| Modul | Was | applicationId |
|---|---|---|
| `:app` | Telefon-App (Compose, Material 3) | `org.dwarftsch.stillzeit` |
| `:wear` | Wear-OS-App (Compose for Wear OS) | `org.dwarftsch.stillzeit` (namespace `…stillzeit.wear`) |

Beide Module tragen **dieselbe applicationId** — Voraussetzung dafür, dass
Play die Uhr-App als Wear-Variante derselben App ausliefert und die
Data-Layer-API Telefon und Uhr einander zuordnet. Deshalb niemals beide
Debug-Varianten wahllos installieren: `:wear:installDebug` würde auf einem
Telefon-Emulator die Telefon-App ersetzen. Immer gezielt per
`adb -s <gerät> install` arbeiten.

## Einrichtung auf einem neuen Gerät

1. Repo klonen, in **Android Studio** öffnen — fertig. Es gibt keine
   externen Abhängigkeiten außer Maven-Artefakten.
2. **JDK:** Der Gradle-Daemon provisioniert sich sein JDK (Version 25)
   selbst über `gradle/gradle-daemon-jvm.properties` (Foojay-Resolver).
   Zum *Starten* des Gradle-Launchers genügt irgendein JDK 17–25 —
   Achtung: ein zu neues JDK im PATH (z. B. 26) kann den Launcher brechen;
   dann `JAVA_HOME` z. B. auf das JBR von Android Studio setzen
   (`/Applications/Android Studio.app/Contents/jbr/Contents/Home`).
3. **Signing (nur für Release-Builds nötig):** `key.properties` nach dem
   Muster von `key.properties.example` im Repo-Root anlegen. Die Datei und
   der Keystore (`*.jks`) sind gitignored und dürfen **nie** eingecheckt
   werden. Ohne `key.properties` signieren Release-Builds automatisch mit
   dem Debug-Key (lokal baubar, aber nicht Play-tauglich).
   Wichtig: Telefon- und Uhr-App **müssen** denselben Upload-Key tragen,
   sonst verweigert die Data-Layer-API die Kommunikation.

## Bauen & Testen

```bash
# Debug-APKs
./gradlew :app:assembleDebug :wear:assembleDebug

# Release (signiert, falls key.properties vorhanden)
./gradlew :app:assembleRelease :wear:assembleRelease

# Play-Bundles; buildNumber steuert den versionCode (siehe Versionierung)
./gradlew :app:bundleRelease :wear:bundleRelease -PbuildNumber=123

# Wear-App gezielt auf dem Uhr-Emulator installieren und starten
adb -s <wear-emulator> install -r wear/build/outputs/apk/debug/wear-debug.apk
adb -s <wear-emulator> shell am start \
  -n org.dwarftsch.stillzeit/org.dwarftsch.stillzeit.wear.MainActivity
```

Die Wear-App verlangt keine gekoppelte Uhr zum Starten — ohne erreichbares
Telefon zeigt sie „Handy nicht erreichbar“ und einen Reconnect-Button.

## Versionierung

- `versionName`: manuell in `app/` und `wear/build.gradle.kts`.
  **Konvention:** Major/Minor (1.x.x, x.1.x) sind über alle Plattformen
  (Android **und** iOS) identisch; die Patch-Stelle darf pro Plattform
  divergieren.
- `versionCode`: `-PbuildNumber=<n>` (lokaler Fallback im Buildfile).
  Die CI übergibt `100 + github.run_number`; die Uhr addiert fest `+1000`.
  Play verlangt strikt steigende Codes **pro Formfaktor-Track**.

## CI / Releases (`.github/workflows/build-aab.yml`)

Manuell per *workflow_dispatch*. Ein Lauf:

1. baut signierte **APKs** (Telefon + Wear) und hängt sie an ein
   GitHub-Release (`v<version>-<run_number>`) — direkt installierbar; die
   `<version>` liest der Workflow aus `app/build.gradle.kts`, sie darf also
   nirgends im Workflow doppelt gepflegt werden,
2. baut zusätzlich **App Bundles** und lädt sie in die Play-Tracks —
   nur wenn der Schalter `play_upload` (Default: an) gesetzt ist.

Benötigte **Repository-Secrets** (nur Namen, Werte niemals dokumentieren):
`PLAY_KEYSTORE_BASE64`, `PLAY_KEYSTORE_PASSWORD`, `PLAY_KEY_ALIAS`,
`PLAY_KEY_PASSWORD`, `PLAY_SERVICE_ACCOUNT_JSON`.

**Play-Besonderheiten (hart erarbeitet, nicht ändern ohne Grund):**
- Wear OS braucht seit 2023 einen **eigenen Formfaktor-Track**. Telefon-
  und Wear-Bundle müssen in **getrennten Schritten** (= getrennten
  Play-Edits) hochgeladen werden, sonst scheitert der Commit des Edits
  mit „Internal error encountered“.
- Der Track-Name ist **case-sensitiv**: Telefon → `alpha`,
  Uhr → `wear:Alpha` (der Closed-Testing-Track heißt in der Console „Alpha“).
- Play verteilt aus dem Wear-Track automatisch an gekoppelte Uhren —
  Nutzer installieren nichts separat.

## Herkunft & Datenmigration (Flutter → nativ)

Die App ersetzt eine Flutter-App unter derselben applicationId. Beim
Update bleiben alle Nutzerdaten erhalten:

- **SQLite:** identische Datei `stillzeit_demo.db` (Standard-Datenbankpfad),
  identisches Schema, `user_version 3` inkl. Upgrade-Pfad von v1/v2.
  Zeitstempel als ISO 8601 UTC (lexikalisch sortierbar); der Parser
  toleriert auch die Mikrosekunden-Präzision alter Dart-Einträge.
- **Einstellungen:** einmalige Migration aus `FlutterSharedPreferences`
  (Keys mit Präfix `flutter.`) in die nativen Prefs, siehe `AppSettings`.
- **SAF-Berechtigung** des Zertifikats-Ordners überlebt das Update.

## Sicherung & Gerätewechsel (Auto-Backup / D2D)

`app/src/main/res/xml/data_extraction_rules.xml` (API 31+) und
`backup_rules.xml` (bis API 30) sind bewusst als **Whitelist** gepflegt —
sobald ein `<include>` gesetzt ist, wandert ausschließlich das Aufgeführte
mit. Vorher standen dort die unveränderten Android-Studio-Vorlagen, also
komplett auskommentiert und ohne `<device-transfer>`; damit war ungeregelt,
was in ein Cloud-Backup geht.

| | Cloud-Backup | Geräte-Transfer (D2D) |
|---|---|---|
| Einträge (`stillzeit_demo.db`) | ✅ | ✅ |
| `stillzeit_settings.xml` (Server-URL, **API-Keys**) | ❌ | ✅ |

Begründung: Das Cloud-Backup liegt bei Google, der Geräte-Transfer läuft
Ende-zu-Ende-verschlüsselt direkt zwischen zwei Geräten. Der API-Key steht
im Klartext in den Prefs und hat auf fremden Servern nichts zu suchen —
nach einer Cloud-Wiederherstellung sind die Einträge da, Server-Adresse und
Key müssen aber neu eingetragen werden.

Eingebunden wird jeweils der **ganze** Datenbank-Ordner (`domain="database"
path="."`), nicht nur die `.db`-Datei: SQLite läuft im WAL-Modus, ohne
`-wal` käme ein veralteter Stand zurück.

`cert_folder_uri` (SAF-Ordner der mTLS-Zertifikate) ist in beiden Fällen
wertlos — die persistierte Leseberechtigung gilt nur auf dem Gerät, das sie
erteilt hat. `CertSource` prüft `persistedUriPermissions` und fragt den
Ordner sauber neu ab.

Beim Ändern der Regeln daran denken: **jedes neue `<include>` erweitert die
Whitelist, jede neue Prefs-Datei fehlt sonst stillschweigend.**

Die In-App-Erklärung dazu steht in `DB_INFO_TEXT` (Einstellungen → „Aufbau
Datenbank“) und muss mitgezogen werden.

## Architektur (`:app`)

```
Models.kt                    Seite/FlaschenArt/Entry/TodayStats, ISO-Parser
data/EntryService.kt         gemeinsames Interface der Datenquellen
data/DemoService.kt          lokale SQLite (sqflite-kompatibel)
data/ApiService.kt           REST-Client (OkHttp; PATCH + mTLS)
data/Netzfehler.kt           Einordnung: nie gesendet vs. mehrdeutig
data/OfflineSpeicher.kt      Warteschlange + Lesestand je Zugang (JSON)
data/OfflineService.kt       Offline-Hülle um die Server-Quelle,
                             Verbindungswache (ConnectivityManager)
data/CloudflareServiceToken.kt Service-Token-Header + Erkennung der
                             Access-Abweisung (Redirect auf die Login-Seite)
data/ClientCertificates.kt   PEM (crt/key) -> SSLSocketFactory, inkl. PKCS#1->#8
data/CertSource.kt           SAF-Ordner mit client.crt/client.key
data/AppSettings.kt          Prefs + Flutter-Migration
data/LocalBackupService.kt   JSON-Backup, Format kompatibel zu iOS/Flutter (Import max. 16 MB)
wear/WearRequestService.kt   Data-Layer-RPC-Endpunkt für die Uhr
ui/…                         Compose-UI (MhTheme, MhBausteine, Home, Settings, Dialoge)
ui/MhVerlauf.kt, MhDiagramm.kt Ansicht „Verlauf“ (Baustein aus dem Guide-Bausatz)
```

**Datenquellen (vom Nutzer wählbar):** Server per mTLS-Client-Zertifikat,
Server per API-Key (`X-API-Key`-Header), Server hinter Cloudflare Access per
Service Token oder lokale SQLite ohne Sync.

Im mTLS-Modus lässt sich seit 2.2.2 **zusätzlich** ein API-Key hinterlegen
(Prefs-Schlüssel `mtls_api_key`, getrennt von `api_key` des API-Key-Modus) —
für Server, die beides prüfen. Bleibt das Feld leer, geht wie bisher kein
`X-API-Key`-Header raus.

Der Cloudflare-Modus (seit 2.3.0) sendet `CF-Access-Client-Id` und
`CF-Access-Client-Secret` (Prefs-Schlüssel `cf_access_client_id`,
`cf_access_client_secret`). Beide Hälften gehen nur gemeinsam raus — ein
halbes Token weist Cloudflare genauso ab wie gar keines. Auch hier ist ein
Zusatz-Key möglich (`cloudflare_api_key`), für Server, die hinter Access
weiter ihren eigenen Key verlangen.

**Access-Abweisung:** Ohne gültiges Token antwortet Cloudflare nicht mit
einem Fehler, sondern leitet auf die Login-Seite des Teams um. OkHttp bzw.
`HttpURLConnection` folgen dem, sodass eine HTML-Seite mit Status 200
ankommt. `ApiService` und die Uhr erkennen das am Host der finalen Anfrage
(Subdomain von `cloudflareaccess.com`) bzw. an einem 403 mit `cf-ray`-Header
und melden es als Token-Problem. Die Uhr behandelt den Fall wie „Server
nicht erreichbar“ und weicht auf das Telefon aus: die Anfrage wurde am Rand
abgefangen, hat den Server also nachweislich nie erreicht.

## Offline-Betrieb

Bricht die Verbindung weg, bleibt die App benutzbar. `OfflineService` legt
sich dafür über die Server-Quelle (nur in den Server-Modi, nicht im Demo).

**Lesen:** Nach jedem erfolgreichen Laden liegt der Stand als JSON in
`filesDir/offline/`, getrennt nach Einträgen und Statistik (die Oberfläche
lädt beide nebenläufig). Scheitert das Laden an einem Netzwerkfehler, zeigt
die App diesen Stand statt einer leeren Liste. Ob die Anfrage ankam, spielt
beim Lesen keine Rolle.

**Schreiben:** Was nicht rausging, landet in einer Warteschlange und geht
raus, sobald die Verbindung steht. Entscheidend ist `Netzfehler`:

| Fall | Exception | Verhalten |
|---|---|---|
| nie gesendet | `UnknownHostException`, `ConnectException`, `NoRouteToHostException`, `SSLException` | in die Warteschlange |
| mehrdeutig | `SocketTimeoutException`, jede andere `IOException` | Fehlermeldung wie bisher |

Der Unterschied verhindert Duplikate: Bei einem Abbruch mitten in der
Übertragung könnte der Server den Eintrag längst haben, ein zweiter Versuch
legte dann einen zweiten an. Die API kennt keinen Idempotenz-Schlüssel,
deshalb bleibt es in diesen Fällen bei der Meldung. Alles, was keine
`IOException` ist (etwa eine `ApiException` mit HTTP-Status), gilt nicht als
Verbindungsproblem.

**Warteschlange.** Neue Einträge bekommen eine negative lokale ID und
erscheinen sofort in der Liste (mit Uhr-Symbol). Änderungen und Löschungen an
einem noch wartenden Eintrag werden direkt in dessen `Anlegen`-Aktion
eingearbeitet bzw. werfen sie ganz raus — dadurch beziehen sich alle
`Aendern`/`Loeschen`-Aktionen immer auf echte Server-IDs, und beim Abarbeiten
kann keine unbekannte ID auftauchen. Solange etwas ansteht, geht auch ein
neuer Schreibzugriff hinten dran statt am Stau vorbei; sonst käme die
Reihenfolge durcheinander. Geschrieben wird über eine Nebendatei mit
anschliessendem Umbenennen, damit ein Absturz mitten im Schreiben nicht die
halbe Warteschlange hinterlässt.

**Abgearbeitet** wird vor jedem Laden und sobald der `ConnectivityManager`
wieder ein Netz meldet. Beim ersten Verbindungsfehler bricht der Durchlauf
ab, der Rest bleibt in der Reihenfolge stehen. Weist der Server eine Aktion
inhaltlich zurück (etwa ein längst gelöschter Eintrag), fliegt sie raus und
wird einmal gemeldet — sonst blockierte sie die Warteschlange für immer.

Die Ablage hängt am Zugang (Modus + Basis-URL). Ein Serverwechsel zeigt also
nicht die Einträge des anderen und lädt keine Warteschlange dorthin hoch, wo
sie nicht hingehört.

**Die Uhr bleibt aussen vor.** `WearRequestService` holt sich die Quelle ohne
Offline-Hülle: die Uhr führt eine eigene Outbox und bekäme sonst ein
„erledigt“ gemeldet, während der Eintrag noch beim Telefon liegt. Scheitert
die Übertragung, meldet der Service das weiterhin an die Uhr, die den Eintrag
dann selbst aufbewahrt und erneut schickt.

## Ansicht „Verlauf“

Unter „Eintragen | Verlauf“ zeigt die App Diagramme über 7 Tage, 30 Tage,
6 Monate und 1 Jahr: Mahlzeiten pro Tag, Stillzeit pro Tag, Flasche pro Tag
und die Anteile. **Der Server rechnet alles aus, die App zeichnet nur**
(Format: [`docs/verlauf-vertrag.md`](docs/verlauf-vertrag.md), Version 1). Kommt auf
dem Server ein Diagramm dazu, erscheint es ohne neues Release.

- `ui/MhVerlauf.kt`: Modell, Einlesen, Skala und Zahlformat, Zwischenspeicher,
  Ablauf „Server, sonst letzter Stand“. `ui/MhDiagramm.kt`: Balken, Kurve,
  Ring, Legende, Hinweis beim Antippen, Werte als Tabelle. Beide Dateien
  kommen unverändert aus dem Guide-Bausatz (`native/android`).
- **Ohne Verbindung** erscheint die zuletzt geladene Antwort des Zeitraums mit
  „Stand: …“; gibt es keine, ein Satz statt leerer Diagramme. Die Ablage hängt
  wie die Warteschlange am Zugang (Modus + Basis-URL).
- **Lokale Datenbank (Demo):** fest mitgelieferte Beispielantwort
  (`assets/verlauf/stillzeit-*.json`, erfundene Zahlen), als Beispiel
  gekennzeichnet. Die App rechnet auch dort nichts selbst.
- Geladen wird, sobald die Ansicht offen ist. Nach einem neuen Eintrag (auch
  von der Uhr) und wenn das Netz zurückkommt, holt die App den Verlauf neu.
- Die Uhr-App hat keinen Verlauf.

## Watch-Protokoll (Data-Layer-API)

Die Uhr sendet `MessageClient.sendRequest` an den Pfad
`/stillzeit/request`; `WearRequestService` antwortet. JSON, UTF-8:

```
Anfrage:  {"action": "...", "arguments": { ... }}
Antwort:  {"ok": true, "data": { ... }}  bzw.  {"ok": false, "error": "..."}
```

Aktionen: `getConnection` (überträgt die Server-Konfiguration des Telefons
an die Uhr, bei mTLS inkl. PEM als Base64, im Cloudflare-Modus inkl.
`cf_access_client_id`/`cf_access_client_secret`, jeweils – falls hinterlegt –
mit dem zusätzlichen `api_key`, dazu `brei_wasser_aktiv` – der Stand von
„Brei & Wasser“, wie er auf dem Telefon gilt; ein `mode`, den die Uhr nicht kennt, gilt ihr als „nichts zu
übernehmen“ und sie bleibt im Relay), `getDashboard` (letzte 12 Einträge, neueste zuerst, plus
`brei_wasser_aktiv`), `createEntry`, `updateEntry`. Das Telefon meldet die
Capability `stillzeit_phone_app` (res/values/wear.xml). **Dieses Protokoll ist
byte-identisch zur iOS/watchOS-Strecke** — Änderungen immer in beiden
Repos nachziehen.

## REST-API & Datenmodell

Basis-URL konfiguriert der Nutzer in den Einstellungen. Alle Antworten JSON.

| Endpunkt | Zweck |
|---|---|
| `GET <base>` | Einträge von heute und gestern (Kalendertage in Europe/Berlin), neueste zuerst: `{"entries": [...]}` |
| `GET <base>?action=heute` | Tagesstatistik (gesamt, links, rechts, beidseitig, flasche, total_ml, total_minuten + brei, wasser, total_g_brei, total_ml_wasser, brei_wasser_aktiv) |
| `GET <base>?action=verlauf&zeitraum=7t\|30t\|6m\|1j` | Fertig gerechnete Antwort für die Ansicht „Verlauf“ (Verlauf-Vertrag Version 1): Achse, Kennzahlen, Diagramme; 400 bei unbekanntem Zeitraum |
| `GET <base>?action=last` | letzter Eintrag, zusätzlich mit `zeit_kurz`; ohne Einträge `{}` (von der App nicht genutzt) |
| `DELETE <base>?action=last` | letzten Eintrag löschen (von der App nicht genutzt) |
| `GET <base>?action=einstellungen` | Einstellung der Familie: `{"brei_wasser_aktiv": true\|false}` |
| `POST <base>?action=einstellungen` | Einstellung ändern, Body `{"brei_wasser_aktiv": true}` bzw. `false` (echter Wahrheitswert); Antwort ist der neue Stand |
| `POST <base>` | Eintrag anlegen |
| `PATCH <base>?id=42` | Menge (Flasche/Brei/Wasser; Flaschenart nur Flasche) bzw. Dauer ändern |
| `DELETE <base>?id=42` | Eintrag löschen |

Eintrag: `id`, `create_time` (ISO 8601 mit Zeitzonen-Offset), `seite`
(`Links`/`Rechts`/`Beidseitig`/`Flasche` sowie `Brei`/`Wasser`, wenn die
pro Familie schaltbare Server-Option aktiv ist — `?action=heute` liefert
`brei_wasser_aktiv` und die Zusatzfelder `brei`, `wasser`, `total_g_brei`,
`total_ml_wasser`; `gesamt` zählt weiterhin nur Milchmahlzeiten), `menge`
(Flasche/Wasser in ml, Brei in g), `einheit` (`ml`/`g`/null),
`flaschen_art` (`Pre`/`Mutter`, nur Flasche), `dauer_minuten` (nur
Still-Einträge). Fehler: `{"error": "..."}` mit passendem HTTP-Status.
Die Query-Form (`?id=42`) ist Absicht — sie funktioniert auf allen Hosts
inklusive der Legacy-Route ohne `/api/`. Die lokale Tabelle `entries`
spiegelt exakt dieses Modell.

Die App nutzt alle Aufrufe der Tabelle außer den beiden mit `?action=last`; die sind für andere Programme da
(z. B. Home Assistant). `POST` liefert `201` und den neuen Eintrag, `PATCH` und `DELETE` liefern
`{"success": true, …}`. `POST` mit dem Header `X-HTTP-Method-Override: PATCH` bzw. `DELETE` wirkt wie die
jeweilige Methode.

### Eigenen Server einrichten

Die Server-Seite gehört nicht zu diesem Repo. Wer einen eigenen Server betreiben will, braucht HTTPS, PHP und
MariaDB/MySQL, diese Tabelle und unter der Basis-URL (ein Ordner, z. B.
`https://example.org/stillzeit-tracker/api/`) eine `index.php`, die die Aufrufe oben beantwortet und den Header
`X-API-Key` prüft (sonst `401`). Der Webspace muss `PATCH` und `DELETE` durchlassen. Die Einstellung
„Brei & Wasser“ ist ein einzelner Ja/Nein-Wert je Familie und muss nicht in der Datenbank liegen. Dieselbe
Anleitung steht in der App unter Einstellungen → „Aufbau API“ und „Aufbau Datenbank“.

```sql
CREATE TABLE still_data (
  id INT AUTO_INCREMENT PRIMARY KEY,
  create_time DATETIME NOT NULL,       -- UTC
  seite VARCHAR(16) NOT NULL,          -- Links, Rechts, Beidseitig, Flasche, Brei, Wasser
  menge INT NULL,                      -- Flasche/Wasser in ml, Brei in g
  flaschen_art VARCHAR(16) NULL,       -- Pre, Mutter (nur Flasche)
  dauer_minuten INT NULL,              -- nur Links, Rechts, Beidseitig
  KEY idx_create_time (create_time)
) CHARACTER SET utf8mb4;
```

## Sichtbarkeit von „Brei & Wasser“

Seit 2.5.0 gilt **ein Haken für die ganze Familie**, gespeichert auf dem
Server: derselbe wie auf der Webseite (Stillzeit → Einstellungen). Wer ihn in
der App unter Einstellungen → „Brei & Wasser“ umstellt, ändert ihn für alle
Geräte und die Webseite; umgekehrt übernimmt die App eine Änderung von dort.

- **Lesen:** bei jedem Laden aus `?action=heute` (`brei_wasser_aktiv`), beim
  Öffnen der Einstellungen und beim Zurückkehren in den Vordergrund aus
  `?action=einstellungen`. Der letzte Stand je Zugang (Modus + Basis-URL)
  bleibt gemerkt, damit die Buttons auch ohne Verbindung stimmen.
- **Schreiben:** `POST ?action=einstellungen`. Das geht nur mit Verbindung
  und wartet nie in der Offline-Schlange; scheitert es, bleibt der Schalter,
  wie er war, und die App meldet den Grund.
- **Ist der Haken aus,** liefert der Server Brei und Wasser nirgends aus
  (Liste, Tageszahlen, Verlauf); die App filtert nichts selbst. Gelöscht wird
  nichts – nach dem Einschalten sind die Einträge wieder da. Der
  zwischengespeicherte Verlauf wird bei einer Änderung verworfen.
- **Kein Server, der die Einstellung führt** (lokaler Modus, älterer Server
  ohne `brei_wasser_aktiv`): Dann gilt der Schalter nur auf diesem Gerät, wie
  bis 2.4.0. Im Server-Betrieb warnen die Einstellungen dabei, dass der
  Server Brei- und Wasser-Einträge ablehnen kann.
- **Uhr:** bekommt den Stand des Telefons per `getDashboard` (Relay) bzw.
  beim Verbindungsimport (Direktmodus). Im Direktmodus fragt die Uhr den
  Server nicht selbst nach der Einstellung; nach einer Änderung auf der Uhr
  unter „Server-Verbindung“ einmal „Erneut importieren“.

Die Entscheidung steckt in `breiWasserSichtbar(server, lokal)`
(`data/EntryService.kt`).

## Design-System „Minze & Honig“ (2.0)

Maßgeblich ist der Guide im Repo `DesignGuide` (`DESIGN_GUIDE.md`,
`tokens/design-tokens.json`); die Web-Fassung des Stillzeit-Trackers ist die
Referenz für Aufbau und Wirkung. Im Code:

- **Telefon:** `app/…/ui/MhTheme.kt` (Rollen hell/dunkel `MhHell`/`MhDunkel`,
  Material-Farbschema, Typo `MhTypo`, Maße `Mh.*`, `MhTheme {}`) und
  `app/…/ui/MhBausteine.kt` (Kopf, Buttons, Segmentschalter, Auswahl,
  Listen, Statistik, Hinweise, Felder). Bildschirme benutzen nur Rollen
  (`Mh.farben.*`), nie Skalenwerte.
- **Uhr:** `wear/…/wear/ui/MhTheme.kt` (Dunkel-Rollen, Wear-Farben und
  -Typo). Auf der Uhr sind nur Farben und Schrift umgestellt, der Aufbau ist
  unverändert; der schwarze Fenstergrund bleibt (Wear-Konvention).

Kernregeln:

- **Farbe ist Signal, keine Fläche.** Grund weiß bzw. `#1F2221`, Flächen im
  Dunkeln `#262A28`, Haarlinien `#E7EBE8` bzw. `#343A36`. Keine
  Pastell-Buttons, -Kacheln oder getönten Karten.
- **Eine Hauptaktion je Ansicht** („Eintrag anlegen“): Minze-700 mit weißer
  Schrift, im Dunkeln Minze-400 mit dunkler Schrift. Alles andere ist
  Haarlinie (Zweitbutton) oder Text.
- **Eintragsarten als Datenfarbe mit Text daneben** (Punkt 10 dp bzw.
  Symbol auf der Uhr): Stillen (Links/Rechts/Beidseitig) = `data1` Minze,
  Flasche = `data2` Honig, Brei/Wasser = `data3` Flieder.
- **Typografie:** ausschließlich **Figtree** in 400/500/600, keine Kursive
  (eingebettet, OFL — Lizenz in `app/src/main/assets/OFL_FIGTREE.txt` und
  `licenses/Figtree-OFL.txt`). Große Zahlen dünn (400) in Textfarbe, Einheit
  klein in Nebentextfarbe.
- **Symbole:** eigene Liniensymbole `res/drawable/ic_mh_*.xml` (1,5 px
  Strich, Farbe aus dem Kontext) statt Emojis und Material-Icons.
- **Form:** Radius 6 (Auswahl) / 10 (Buttons, Felder) / 14 (Karten) /
  20 (Dialoge). Touch-Ziele mindestens 48 dp.
- Hell/Dunkel folgt dem System. Kontraste nach Guide Abschnitt 10 (WCAG AA);
  Farbe nie als einziger Informationsträger.

## Sicherheit / was nie ins Repo darf

`key.properties`, `*.jks`, Play-Service-Account-JSON, API-Keys,
Server-URLs von Nutzern. Die `.gitignore` deckt das ab — bei neuen
Secrets zuerst dort eintragen, dann anlegen.
