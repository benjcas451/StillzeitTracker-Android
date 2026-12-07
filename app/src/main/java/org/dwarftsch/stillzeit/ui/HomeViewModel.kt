package org.dwarftsch.stillzeit.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.dwarftsch.stillzeit.Entry
import org.dwarftsch.stillzeit.FlaschenArt
import org.dwarftsch.stillzeit.Seite
import org.dwarftsch.stillzeit.TodayStats
import org.dwarftsch.stillzeit.data.ApiException
import org.dwarftsch.stillzeit.data.AppSettings
import org.dwarftsch.stillzeit.data.CertSource
import org.dwarftsch.stillzeit.data.DataSourceMode
import org.dwarftsch.stillzeit.data.EntryService
import org.dwarftsch.stillzeit.data.Netzfehler
import org.dwarftsch.stillzeit.data.OfflineService
import org.dwarftsch.stillzeit.data.Verbindungswache
import org.dwarftsch.stillzeit.data.aktuellerZugang
import org.dwarftsch.stillzeit.data.createConfiguredEntryService
import org.dwarftsch.stillzeit.data.meldung
import org.dwarftsch.stillzeit.wear.WatchChangeBus
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

data class HomeUiState(
    val laedt: Boolean = true,
    val fehler: String? = null,
    val stats: TodayStats? = null,
    val eintraege: List<Entry> = emptyList(),
    /** Für die Schnell-Eingabe gewählte Uhrzeit; null = "Jetzt". */
    val schnellZeit: LocalTime? = null,
    /**
     * Ob Brei & Wasser gezeigt werden: die Einstellung der Familie vom Server
     * bzw. der Schalter am Gerät. Vor der ersten Antwort aus dem zuletzt
     * gemerkten Stand vorbelegt.
     */
    val breiWasserAktiv: Boolean = false,
    /** Grund der abgebrochenen Verbindung; null heisst „online“. */
    val offlineGrund: String? = null,
    /** Anzahl der Schreibzugriffe, die noch auf Übertragung warten. */
    val ausstehend: Int = 0,
    /** IDs, deren Stand noch nicht beim Server ist – die Liste markiert sie. */
    val ausstehendeIds: Set<Long> = emptySet(),
    /** Gewählter Zeitraum der Ansicht „Verlauf“. */
    val verlaufZeitraum: String = "30t",
    /** Zustand der Ansicht „Verlauf“; null, solange sie noch nie geöffnet war. */
    val verlauf: VerlaufZustand? = null,
)

/** Zeiträume der Ansicht „Verlauf“, wie der Server sie kennt. */
val VERLAUF_ZEITRAEUME = listOf("7t", "30t", "6m", "1j")

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    val settings = AppSettings(application)
    val certSource = CertSource(application, settings)

    private val state = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = state

    private val meldungenFlow = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** Snackbar-Meldungen (Fehler etc.). */
    val meldungen: SharedFlow<String> = meldungenFlow

    /** Zeigt einen Hinweis über denselben Snackbar-Kanal wie Fehler. */
    fun hinweis(text: String) {
        meldungenFlow.tryEmit(text)
    }

    /** Aktive Datenquelle: API (mTLS/API-Key/Cloudflare) oder lokale SQLite-DB. */
    private var service: EntryService? = null

    /** Beobachtet den Zustand der aktuellen Offline-Hülle; null im Demo. */
    private var zustandBeobachter: Job? = null

    /** Letzte Antwort je Zugang und Zeitraum für die Ansicht „Verlauf“. */
    private val verlaufSpeicher = VerlaufSpeicher(application)

    /** Laufender Abruf des Verlaufs; ein neuer bricht den alten ab. */
    private var verlaufLauf: Job? = null

    private val wache = Verbindungswache(application)

    init {
        // Schreibzugriffe der Uhr lösen ein Neuladen aus.
        viewModelScope.launch {
            WatchChangeBus.aenderungen.drop(1).collect { aktualisieren() }
        }
        // Sobald wieder ein Netz da ist, die Warteschlange abarbeiten – ohne
        // dass der Nutzer etwas antippen muss.
        wache.starten()
        viewModelScope.launch {
            wache.wiederVerbunden.collect { aktualisieren() }
        }
        datenquelleNeuAufbauen()
    }

    override fun onCleared() {
        wache.beenden()
        service?.dispose()
        super.onCleared()
    }

    /**
     * Baut die Datenquelle anhand der Einstellung neu auf (z. B. nach dem
     * Verlassen der Einstellungen) und lädt anschließend neu.
     */
    fun datenquelleNeuAufbauen() {
        service?.dispose()
        zustandBeobachter?.cancel()
        val neu = createConfiguredEntryService(
            getApplication(), settings, certSource, offlineFaehig = true,
        )
        service = neu
        // Buttons sofort korrekt zeigen, bevor die erste Antwort da ist. Der
        // Offline-Hinweis des alten Zugangs darf dabei nicht stehen bleiben.
        state.value = state.value.copy(
            breiWasserAktiv = settings.breiWasserAktivFuerAktuellenZugang(),
            offlineGrund = null,
            ausstehend = 0,
            ausstehendeIds = emptySet(),
            // Der Verlauf des alten Zugangs gehört nicht zum neuen.
            verlauf = null,
        )
        if (neu is OfflineService) {
            zustandBeobachter = viewModelScope.launch {
                neu.zustand.collect { zustand ->
                    state.value = state.value.copy(
                        offlineGrund = zustand.grund,
                        ausstehend = zustand.ausstehend,
                        ausstehendeIds = zustand.ausstehendeIds,
                    )
                }
            }
        }
        aktualisieren()
    }

    fun aktualisieren() {
        val aktiverService = service ?: return
        // Ein geladener Verlauf wäre nach einem neuen Eintrag veraltet: verwerfen,
        // die Ansicht lädt ihn neu, sobald sie offen ist. Der laufende Abruf wird
        // abgebrochen, damit er nach einem Wechsel des Zugangs nichts mehr einträgt.
        verlaufLauf?.cancel()
        state.value = state.value.copy(laedt = true, fehler = null, verlauf = null)
        viewModelScope.launch {
            // Erst das Liegengebliebene loswerden, dann laden: sonst zeigte die
            // Liste einen Serverstand ohne die eigenen Einträge.
            warteschlangeAbarbeiten(aktiverService)
            runCatching {
                coroutineScope {
                    val stats = async { aktiverService.getToday() }
                    val eintraege = async { aktiverService.getEntries() }
                    stats.await() to eintraege.await()
                }
            }.fold(
                onSuccess = { (stats, eintraege) ->
                    // Die Einstellung der Familie kommt vom Server und gilt
                    // überall gleich; meldet er sie nicht, entscheidet der
                    // Schalter am Gerät.
                    uebernimmServerBreiWasser(stats.breiWasserVomServer)
                    val sichtbar = settings.breiWasserAktivFuerAktuellenZugang()
                    state.value = state.value.copy(
                        laedt = false,
                        stats = stats.copy(breiWasserAktiv = sichtbar),
                        // Nach Zeitpunkt sortiert: die Tagesüberschriften der
                        // Liste setzen eine chronologische Reihenfolge voraus.
                        // Doppelte IDs (fehlerhafte Serverantwort) fliegen
                        // raus – LazyColumn verlangt eindeutige Schlüssel.
                        eintraege = eintraege
                            .distinctBy { it.id }
                            .sortedByDescending { it.createTime },
                        breiWasserAktiv = sichtbar,
                    )
                },
                onFailure = { fehler ->
                    state.value = state.value.copy(laedt = false, fehler = fehler.meldung())
                },
            )
        }
    }

    /**
     * Merkt den Stand der Familien-Einstellung. Hat er sich geändert, verfällt
     * der gespeicherte Verlauf: er zeigte sonst ohne Verbindung noch Brei und
     * Wasser (oder ließe sie vermissen).
     */
    private fun uebernimmServerBreiWasser(neu: Boolean?) {
        if (neu != settings.serverBreiWasser()) verlaufSpeicher.leeren()
        settings.merkeServerBreiWasser(neu)
    }

    /**
     * Fragt die Einstellung der Familie neu ab, wenn die App wieder nach vorn
     * kommt: der Haken kann inzwischen auf der Webseite oder einem anderen
     * Gerät umgestellt worden sein. Nur bei einer Änderung wird neu geladen;
     * ohne Verbindung oder ohne Server bleibt alles, wie es ist.
     */
    fun einstellungenAbgleichen() {
        val aktiverService = service ?: return
        if (settings.mode == DataSourceMode.DEMO) return
        viewModelScope.launch {
            val neu = runCatching { aktiverService.getBreiWasserAktiv() }.getOrNull() ?: return@launch
            if (neu == settings.serverBreiWasser()) return@launch
            uebernimmServerBreiWasser(neu)
            aktualisieren()
        }
    }

    /**
     * Schickt die offenen Schreibzugriffe zum Server. Verworfene Aktionen
     * (vom Server inhaltlich zurückgewiesen) meldet sie einmal gesammelt.
     */
    private suspend fun warteschlangeAbarbeiten(dienst: EntryService) {
        if (dienst !is OfflineService) return
        val verworfen = dienst.nachholen()
        if (verworfen.isEmpty()) return
        meldungenFlow.tryEmit(
            if (verworfen.size == 1) {
                "Eine wartende Änderung wurde vom Server abgelehnt: ${verworfen.first()}"
            } else {
                "${verworfen.size} wartende Änderungen wurden vom Server abgelehnt."
            },
        )
    }

    // --- Verlauf -------------------------------------------------------------

    fun setzeVerlaufZeitraum(zeitraum: String) {
        if (zeitraum !in VERLAUF_ZEITRAEUME) return
        state.value = state.value.copy(verlaufZeitraum = zeitraum)
        ladeVerlauf()
    }

    /**
     * Holt die fertig gerechnete Antwort vom Server und zeigt sie. Die App
     * rechnet nichts selbst:
     * - Lokale Datenbank (Demo): fest mitgelieferte Beispielantwort, als
     *   Beispiel gekennzeichnet.
     * - Ohne Verbindung: letzte geladene Antwort dieses Zeitraums mit „Stand: …“.
     */
    fun ladeVerlauf() {
        val aktiverService = service ?: return
        val zeitraum = state.value.verlaufZeitraum
        verlaufLauf?.cancel()
        state.value = state.value.copy(verlauf = VerlaufZustand.Laedt)
        verlaufLauf = viewModelScope.launch {
            val zugang = aktuellerZugang(settings)
            val zustand = if (zugang == null) {
                beispielVerlauf(beispielText(zeitraum))
            } else {
                ladeVerlaufVomServer(
                    // Schlüssel je Zugang, damit nach einem Serverwechsel kein fremder Stand erscheint.
                    schluessel = "${zugang.hashCode()}/$zeitraum",
                    ablage = verlaufSpeicher,
                    istNetzfehler = { Netzfehler.aus(it) != null },
                    fehlertext = { it.meldung() },
                ) {
                    aktiverService.getVerlauf(zeitraum)
                        ?: throw ApiException("Diese Datenquelle liefert keinen Verlauf.")
                }
            }
            state.value = state.value.copy(verlauf = zustand)
        }
    }

    private fun beispielText(zeitraum: String): String? = runCatching {
        getApplication<Application>().assets.open("verlauf/stillzeit-$zeitraum.json")
            .bufferedReader().use { it.readText() }
    }.getOrNull()

    fun setzeSchnellZeit(zeit: LocalTime?) {
        state.value = state.value.copy(schnellZeit = zeit)
    }

    /** Gewählte Uhrzeit als heutiger Zeitpunkt, oder null für "Jetzt". */
    private fun schnellZeitpunkt(): Instant? = state.value.schnellZeit?.let { zeit ->
        LocalDate.now().atTime(zeit).atZone(ZoneId.systemDefault()).toInstant()
    }

    fun anlegen(seite: Seite, menge: Int? = null, flaschenArt: FlaschenArt? = null, dauerMinuten: Int? = null) {
        fuehreAktionAus {
            it.createEntry(
                seite = seite,
                menge = menge,
                flaschenArt = flaschenArt,
                dauerMinuten = dauerMinuten,
                createTime = schnellZeitpunkt(),
            )
        }
    }

    fun flascheAendern(eintrag: Entry, menge: Int, flaschenArt: FlaschenArt) {
        fuehreAktionAus { it.updateFlasche(eintrag.id, menge, flaschenArt) }
    }

    fun mengeAendern(eintrag: Entry, menge: Int) {
        fuehreAktionAus { it.updateMenge(eintrag.id, menge) }
    }

    fun dauerAendern(eintrag: Entry, dauerMinuten: Int) {
        fuehreAktionAus { it.updateDauer(eintrag.id, dauerMinuten) }
    }

    fun loeschen(eintrag: Entry) {
        fuehreAktionAus { it.deleteEntry(eintrag.id) }
    }

    /**
     * Führt eine schreibende Aktion aus und lädt danach neu. Eine gewählte
     * Schnell-Eingabe-Zeit wird danach auf "Jetzt" zurückgesetzt.
     */
    private fun fuehreAktionAus(aktion: suspend (EntryService) -> Any?) {
        val aktiverService = service ?: return
        viewModelScope.launch {
            runCatching { aktion(aktiverService) }.fold(
                onSuccess = {
                    if (state.value.schnellZeit != null) {
                        state.value = state.value.copy(schnellZeit = null)
                    }
                    aktualisieren()
                },
                onFailure = { meldungenFlow.tryEmit("Fehler: ${it.meldung()}") },
            )
        }
    }
}
