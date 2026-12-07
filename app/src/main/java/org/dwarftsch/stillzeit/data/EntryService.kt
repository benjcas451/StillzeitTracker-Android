package org.dwarftsch.stillzeit.data

import org.dwarftsch.stillzeit.Entry
import org.dwarftsch.stillzeit.FlaschenArt
import org.dwarftsch.stillzeit.Seite
import org.dwarftsch.stillzeit.TodayStats
import java.time.Instant

/** Fehler einer API-Anfrage (Statuscode + Meldung). */
class ApiException(message: String, val statusCode: Int? = null) : Exception(message) {
    override fun toString(): String =
        if (statusCode != null) "Fehler $statusCode: $message" else message.orEmpty()
}

/**
 * Ob Brei & Wasser gezeigt werden: Kennt der Server die Einstellung der
 * Familie, gilt sie – auf allen Geräten und der Webseite gleich. Sonst
 * (lokale Datenbank, älterer Server) entscheidet der Schalter am Gerät.
 */
fun breiWasserSichtbar(server: Boolean?, lokal: Boolean): Boolean = server ?: lokal

/**
 * Gemeinsame Schnittstelle für Eintrags-Quellen: die REST-API ([ApiService])
 * oder die lokale SQLite-Datenbank ([DemoService]).
 */
interface EntryService {
    /** Einträge von heute & gestern (neueste zuerst). */
    suspend fun getEntries(): List<Entry>

    /** Tagesstatistik für heute. */
    suspend fun getToday(): TodayStats

    /** Neuen Eintrag anlegen. */
    suspend fun createEntry(
        seite: Seite,
        menge: Int? = null,
        flaschenArt: FlaschenArt? = null,
        dauerMinuten: Int? = null,
        createTime: Instant? = null,
    ): Entry

    /** Menge und Inhalt eines Flaschen-Eintrags ändern. */
    suspend fun updateFlasche(id: Long, menge: Int, flaschenArt: FlaschenArt)

    /** Menge eines Brei-/Wasser-Eintrags ändern (ohne Flaschen-Art). */
    suspend fun updateMenge(id: Long, menge: Int)

    /** Dauer eines Still-Eintrags ändern. */
    suspend fun updateDauer(id: Long, dauerMinuten: Int)

    /** Eintrag löschen. */
    suspend fun deleteEntry(id: Long)

    /**
     * Fertig gerechnete Antwort für die Ansicht „Verlauf“ als Rohtext nach
     * dem Verlauf-Vertrag (`?action=verlauf&zeitraum=7t|30t|6m|1j`), oder
     * null, wenn diese Quelle keinen Server hat, der rechnet (lokale
     * Datenbank). Die App rechnet hier nichts selbst.
     */
    suspend fun getVerlauf(zeitraum: String): String? = null

    /**
     * Einstellung „Brei & Wasser“ der Familie vom Server
     * (`GET ?action=einstellungen`): derselbe Wert wie der Haken auf der
     * Webseite. Null, wenn diese Quelle keine solche Einstellung kennt
     * (lokale Datenbank, älterer Server) – dann gilt der Schalter am Gerät.
     */
    suspend fun getBreiWasserAktiv(): Boolean? = null

    /**
     * Setzt die Einstellung für die ganze Familie
     * (`POST ?action=einstellungen`) und liefert den neuen Stand.
     */
    suspend fun setBreiWasserAktiv(aktiv: Boolean): Boolean =
        throw ApiException("Diese Datenquelle kennt die Einstellung nicht.")

    /** Gibt Ressourcen frei (HTTP-Client bzw. Datenbank-Handle). */
    fun dispose()
}
