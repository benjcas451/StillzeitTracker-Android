package org.dwarftsch.stillzeit.data

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.dwarftsch.stillzeit.ui.VerlaufLeser
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * Der Abruf für die Ansicht „Verlauf“ gegen einen nachgestellten Server:
 * richtige Adresse, Schutz wie bei den übrigen Aufrufen, Fehler als Meldung.
 * Die Antworten sind erfundene Beispiele nach Vertrag.
 */
class VerlaufAbrufTest {
    private lateinit var server: MockWebServer

    @Before fun start() { server = MockWebServer().apply { start() } }
    @After fun stopp() { server.shutdown() }

    private fun basis() = server.url("/stillzeit-tracker/api/").toString()
    private fun dienst() = ApiService(baseUrl = basis(), apiKey = "test-schluessel")

    /** Mitgelieferte Beispielantwort der App (src/main/assets/verlauf). */
    private fun beispiel(zeitraum: String): String =
        listOf("src/main/assets/verlauf", "app/src/main/assets/verlauf")
            .map { File(it, "stillzeit-$zeitraum.json") }
            .first { it.isFile }
            .readText()

    @Test
    fun `fragt den Verlauf mit Zeitraum und Schluessel ab`() = runBlocking {
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(beispiel("30t")))
        val antwort = VerlaufLeser.lesen(dienst().getVerlauf("30t"))
        val anfrage = server.takeRequest()
        assertEquals("GET", anfrage.method)
        assertEquals("/stillzeit-tracker/api/?action=verlauf&zeitraum=30t", anfrage.path)
        assertEquals("test-schluessel", anfrage.getHeader("X-API-Key"))
        assertEquals("stillzeit", antwort.app)
        assertEquals(30, antwort.achse.size)
        assertEquals(
            listOf("Mahlzeiten pro Tag", "Stillzeit pro Tag", "Flasche pro Tag", "Anteile"),
            antwort.diagramme.map { it.titel },
        )
    }

    @Test
    fun `jeder Zeitraum geht unveraendert in die Adresse`() = runBlocking {
        for (zeitraum in listOf("7t", "30t", "6m", "1j")) {
            server.enqueue(MockResponse().setBody(beispiel(zeitraum)))
            val antwort = VerlaufLeser.lesen(dienst().getVerlauf(zeitraum))
            assertEquals("/stillzeit-tracker/api/?action=verlauf&zeitraum=$zeitraum", server.takeRequest().path)
            assertEquals(zeitraum, antwort.zeitraum)
        }
    }

    @Test
    fun `Cloudflare-Token und Zusatz-Key gehen wie bei den uebrigen Aufrufen mit`() = runBlocking {
        server.enqueue(MockResponse().setBody(beispiel("7t")))
        ApiService(
            baseUrl = basis(),
            apiKey = "zusatz-schluessel",
            cfToken = CloudflareServiceToken("test-id", "test-geheimnis"),
        ).getVerlauf("7t")
        val anfrage = server.takeRequest()
        assertEquals("test-id", anfrage.getHeader("CF-Access-Client-Id"))
        assertEquals("test-geheimnis", anfrage.getHeader("CF-Access-Client-Secret"))
        assertEquals("zusatz-schluessel", anfrage.getHeader("X-API-Key"))
    }

    @Test
    fun `ohne Schluessel geht kein Schluessel-Kopf raus`() = runBlocking {
        server.enqueue(MockResponse().setBody(beispiel("7t")))
        ApiService(baseUrl = basis()).getVerlauf("7t")
        assertNull(server.takeRequest().getHeader("X-API-Key"))
    }

    @Test
    fun `Fehler des Servers kommt als Meldung mit Statuscode`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"Unbekannter Zeitraum"}"""))
        try {
            dienst().getVerlauf("9x")
            fail("Fehler erwartet")
        } catch (e: ApiException) {
            assertEquals(400, e.statusCode)
            assertTrue(e.message.orEmpty().contains("Unbekannter Zeitraum"))
            // Kein Netzwerkfehler: ein alter Stand darf das nicht überdecken.
            assertNull(Netzfehler.aus(e))
        }
    }

    @Test
    fun `abgelehnter Schluessel ist kein Netzwerkfehler`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"Unauthorized"}"""))
        try {
            dienst().getVerlauf("30t")
            fail("Fehler erwartet")
        } catch (e: ApiException) {
            assertEquals(401, e.statusCode)
            assertNull(Netzfehler.aus(e))
        }
    }

    @Test
    fun `Antwort ohne JSON-Objekt wird gemeldet statt gezeichnet`() = runBlocking {
        server.enqueue(MockResponse().setBody("[]"))
        try {
            dienst().getVerlauf("30t")
            fail("Fehler erwartet")
        } catch (e: ApiException) {
            assertNull(Netzfehler.aus(e))
        }
    }

    @Test
    fun `fehlende Verbindung ist ein Netzwerkfehler`() = runBlocking {
        val adresse = basis()
        server.shutdown()
        try {
            ApiService(baseUrl = adresse, apiKey = "test-schluessel").getVerlauf("30t")
            fail("Fehler erwartet")
        } catch (e: Exception) {
            assertTrue(Netzfehler.aus(e) != null)
        }
    }

    @Test
    fun `lokale Datenbank hat keinen Server und liefert keinen Verlauf`() = runBlocking {
        val ohneServer = object : EntryService {
            override suspend fun getEntries() = emptyList<org.dwarftsch.stillzeit.Entry>()
            override suspend fun getToday() = throw UnsupportedOperationException()
            override suspend fun createEntry(
                seite: org.dwarftsch.stillzeit.Seite,
                menge: Int?,
                flaschenArt: org.dwarftsch.stillzeit.FlaschenArt?,
                dauerMinuten: Int?,
                createTime: java.time.Instant?,
            ) = throw UnsupportedOperationException()
            override suspend fun updateFlasche(id: Long, menge: Int, flaschenArt: org.dwarftsch.stillzeit.FlaschenArt) = Unit
            override suspend fun updateMenge(id: Long, menge: Int) = Unit
            override suspend fun updateDauer(id: Long, dauerMinuten: Int) = Unit
            override suspend fun deleteEntry(id: Long) = Unit
            override fun dispose() = Unit
        }
        assertNull(ohneServer.getVerlauf("30t"))
    }
}
