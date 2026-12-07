package org.dwarftsch.stillzeit.data

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * Die Einstellung „Brei & Wasser“ der Familie gegen einen nachgestellten
 * Server: lesen, schreiben, Fehler als Meldung, und der Rückfall bei einem
 * Server, der die Einstellung nicht kennt.
 */
class EinstellungenAbrufTest {
    private lateinit var server: MockWebServer

    @Before fun start() { server = MockWebServer().apply { start() } }
    @After fun stopp() { server.shutdown() }

    private fun dienst() =
        ApiService(baseUrl = server.url("/stillzeit-tracker/api/").toString(), apiKey = "test-schluessel")

    private fun antwort(text: String, code: Int = 200) =
        MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(text)

    @Test
    fun `liest den Stand der Familie`() = runBlocking {
        server.enqueue(antwort("""{"brei_wasser_aktiv": true}"""))
        server.enqueue(antwort("""{"brei_wasser_aktiv": false}"""))
        assertEquals(true, dienst().getBreiWasserAktiv())
        val anfrage = server.takeRequest()
        assertEquals("GET", anfrage.method)
        assertEquals("/stillzeit-tracker/api/?action=einstellungen", anfrage.path)
        assertEquals("test-schluessel", anfrage.getHeader("X-API-Key"))
        assertEquals(false, dienst().getBreiWasserAktiv())
    }

    @Test
    fun `unbekannte Felder stoeren nicht`() = runBlocking {
        server.enqueue(antwort("""{"brei_wasser_aktiv": true, "spaeter": {"neu": 1}}"""))
        assertEquals(true, dienst().getBreiWasserAktiv())
    }

    @Test
    fun `Server ohne diese Einstellung liefert null`() = runBlocking {
        // Ein älterer Server kennt die Aktion nicht und antwortet mit der Liste.
        server.enqueue(antwort("""{"entries": []}"""))
        assertNull(dienst().getBreiWasserAktiv())
    }

    @Test
    fun `schreibt einen echten Wahrheitswert und liefert den neuen Stand`() = runBlocking {
        server.enqueue(antwort("""{"brei_wasser_aktiv": false}"""))
        assertEquals(false, dienst().setBreiWasserAktiv(false))
        val anfrage = server.takeRequest()
        assertEquals("POST", anfrage.method)
        assertEquals("/stillzeit-tracker/api/?action=einstellungen", anfrage.path)
        assertEquals("test-schluessel", anfrage.getHeader("X-API-Key"))
        assertTrue(anfrage.getHeader("Content-Type").orEmpty().startsWith("application/json"))
        val koerper = JSONObject(anfrage.body.readUtf8())
        assertEquals(1, koerper.length())
        // Der Server weist "true", 1 oder "ja" ab: es muss ein JSON-Wahrheitswert sein.
        assertEquals(false, koerper.get("brei_wasser_aktiv"))
    }

    @Test
    fun `Ablehnung beim Schreiben wird mit dem Text des Servers gemeldet`() = runBlocking {
        server.enqueue(antwort("""{"error": "Die Einstellungen konnten nicht gespeichert werden"}""", 500))
        try {
            dienst().setBreiWasserAktiv(true)
            fail("Fehler erwartet")
        } catch (fehler: ApiException) {
            assertEquals(500, fehler.statusCode)
            assertEquals("Die Einstellungen konnten nicht gespeichert werden", fehler.message)
        }
    }

    @Test
    fun `Schreiben gegen einen Server ohne die Einstellung meldet das`() = runBlocking {
        server.enqueue(antwort("""{"id": 7}"""))
        try {
            dienst().setBreiWasserAktiv(true)
            fail("Fehler erwartet")
        } catch (fehler: ApiException) {
            assertTrue(fehler.message.orEmpty().contains("Einstellung"))
        }
    }

    @Test
    fun `Tageszahlen nennen den Stand des Servers`() = runBlocking {
        val zahlen = """"gesamt":3,"links":1,"rechts":1,"beidseitig":0,"flasche":1,"total_ml":120,"total_minuten":25"""
        server.enqueue(antwort("""{$zahlen,"brei":1,"wasser":2,"total_g_brei":90,"total_ml_wasser":60,"brei_wasser_aktiv":true}"""))
        server.enqueue(antwort("""{$zahlen,"brei":0,"wasser":0,"total_g_brei":0,"total_ml_wasser":0,"brei_wasser_aktiv":false}"""))
        server.enqueue(antwort("""{$zahlen}"""))

        val an = dienst().getToday()
        assertEquals("/stillzeit-tracker/api/?action=heute", server.takeRequest().path)
        assertEquals(true, an.breiWasserVomServer)
        assertTrue(an.breiWasserAktiv)

        val aus = dienst().getToday()
        assertEquals(false, aus.breiWasserVomServer)
        assertFalse(aus.breiWasserAktiv)

        // Älterer Server: meldet die Option gar nicht – das ist nicht „aus“.
        val unbekannt = dienst().getToday()
        assertNull(unbekannt.breiWasserVomServer)
        assertFalse(unbekannt.breiWasserAktiv)
    }

    @Test
    fun `Sichtbarkeit folgt dem Server, sonst dem Schalter am Geraet`() {
        assertTrue(breiWasserSichtbar(server = true, lokal = false))
        assertFalse(breiWasserSichtbar(server = false, lokal = true))
        assertTrue(breiWasserSichtbar(server = null, lokal = true))
        assertFalse(breiWasserSichtbar(server = null, lokal = false))
    }
}
