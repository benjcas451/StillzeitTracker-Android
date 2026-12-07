package org.dwarftsch.stillzeit.data

import android.content.Context
import android.content.SharedPreferences

/** Welche Datenquelle die App verwendet. Namen identisch zur Flutter-App. */
enum class DataSourceMode(val gespeichert: String) {
    /** Die mTLS-Server-API. */
    API("api"),

    /** Server-API mit API-Key (X-API-Key-Header) statt Client-Zertifikat. */
    API_KEY("apiKey"),

    /**
     * Server-API hinter Cloudflare Access, ausgewiesen per Service Token
     * (`CF-Access-Client-Id`/`CF-Access-Client-Secret`).
     */
    CLOUDFLARE("cloudflare"),

    /** Immer die lokale SQLite-Datenbank. */
    DEMO("demo");

    companion object {
        fun fromGespeichert(value: String?): DataSourceMode =
            entries.firstOrNull { it.gespeichert == value } ?: DEMO
    }
}

/**
 * Lädt und speichert App-Einstellungen (SharedPreferences).
 *
 * Beim ersten Start nach dem Umstieg von der Flutter-App werden die dort
 * hinterlegten Werte übernommen: Flutters shared_preferences-Plugin speichert
 * unter `FlutterSharedPreferences` mit dem Präfix `flutter.`. Die Schlüssel-
 * namen selbst sind identisch geblieben.
 */
class AppSettings(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("stillzeit_settings", Context.MODE_PRIVATE)

    init {
        migriereVonFlutter(context.applicationContext)
    }

    var mode: DataSourceMode
        get() = DataSourceMode.fromGespeichert(prefs.getString(KEY_MODE, null))
        set(value) = prefs.edit().putString(KEY_MODE, value.gespeichert).apply()

    /** API-Key für den Modus [DataSourceMode.API_KEY]; leer, wenn keiner hinterlegt ist. */
    var apiKey: String
        get() = prefs.getString(KEY_API_KEY, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_API_KEY, value.trim()).apply()

    /**
     * Optionaler API-Key **zusätzlich** zum Client-Zertifikat im Modus
     * [DataSourceMode.API]. Manche Server prüfen beides: mTLS sichert den
     * Transportweg, der Key identifiziert darüber hinaus den Zugang. Eigener
     * Schlüssel, damit der Wechsel zwischen den beiden Server-Modi nicht den
     * jeweils anderen Key überschreibt.
     */
    var mtlsApiKey: String
        get() = prefs.getString(KEY_MTLS_API_KEY, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_MTLS_API_KEY, value.trim()).apply()

    /** Basis-URL der mTLS-API; leer, solange keine hinterlegt ist. */
    var apiBaseUrl: String
        get() = ladeUrl(KEY_API_BASE_URL)
        set(value) = prefs.edit().putString(KEY_API_BASE_URL, value.trim()).apply()

    /** Basis-URL der API-Key-API; leer, solange keine hinterlegt ist. */
    var apiKeyBaseUrl: String
        get() = ladeUrl(KEY_API_KEY_BASE_URL)
        set(value) = prefs.edit().putString(KEY_API_KEY_BASE_URL, value.trim()).apply()

    /** Basis-URL der API hinter Cloudflare Access; leer, solange keine hinterlegt ist. */
    var cloudflareBaseUrl: String
        get() = ladeUrl(KEY_CLOUDFLARE_BASE_URL)
        set(value) = prefs.edit().putString(KEY_CLOUDFLARE_BASE_URL, value.trim()).apply()

    /**
     * Optionaler API-Key **zusätzlich** zum Service Token im Modus
     * [DataSourceMode.CLOUDFLARE]. Cloudflare Access prüft am Rand, der Server
     * dahinter kann darüber hinaus seinen eigenen Key verlangen. Eigener
     * Schlüssel aus demselben Grund wie bei [mtlsApiKey].
     */
    var cloudflareApiKey: String
        get() = prefs.getString(KEY_CLOUDFLARE_API_KEY, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_CLOUDFLARE_API_KEY, value.trim()).apply()

    /**
     * Client-ID des Cloudflare Service Tokens; endet üblicherweise auf
     * `.access`.
     */
    var cfAccessClientId: String
        get() = prefs.getString(KEY_CF_CLIENT_ID, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_CF_CLIENT_ID, value.trim()).apply()

    /** Client-Secret des Cloudflare Service Tokens. */
    var cfAccessClientSecret: String
        get() = prefs.getString(KEY_CF_CLIENT_SECRET, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_CF_CLIENT_SECRET, value.trim()).apply()

    /**
     * Das hinterlegte Service Token, oder null solange eine Hälfte fehlt –
     * mit einer Hälfte weist Cloudflare die Anfrage genauso ab wie ganz ohne.
     */
    fun cfServiceToken(): CloudflareServiceToken? =
        CloudflareServiceToken.of(cfAccessClientId, cfAccessClientSecret)

    /** SAF-Ordner-URI der Zertifikate; null, solange keiner gewählt wurde. */
    var certFolderUri: String?
        get() = prefs.getString(KEY_CERT_FOLDER_URI, null)
        set(value) = prefs.edit().putString(KEY_CERT_FOLDER_URI, value).apply()

    /**
     * Schalter „Brei & Wasser“ am Gerät (Default aus). Er gilt nur dort, wo
     * kein Server die Einstellung der Familie führt: im lokalen Modus und bei
     * einem Server, der sie nicht kennt. Siehe [breiWasserAktivFuerAktuellenZugang].
     */
    var breiWasserAktiviert: Boolean
        get() = prefs.getBoolean(KEY_BREI_WASSER_AKTIVIERT, false)
        set(value) = prefs.edit().putBoolean(KEY_BREI_WASSER_AKTIVIERT, value).apply()

    /**
     * Ob Brei & Wasser gezeigt werden. Im Server-Betrieb gilt die Einstellung
     * der Familie vom Server – derselbe Haken wie auf der Webseite, auf allen
     * Geräten gleich. Kennt der Server sie nicht (oder im lokalen Modus),
     * entscheidet der Schalter am Gerät.
     */
    fun breiWasserAktivFuerAktuellenZugang(): Boolean =
        breiWasserSichtbar(server = serverBreiWasser(), lokal = breiWasserAktiviert)

    /**
     * Zuletzt vom Server gemeldeter Stand der Familien-Einstellung für den
     * aktuellen Zugang (Modus + Basis-URL). Null, solange der Server sie nie
     * gemeldet hat, und immer im lokalen Modus.
     */
    fun serverBreiWasser(): Boolean? {
        if (mode == DataSourceMode.DEMO) return null
        val key = breiWasserCacheKey()
        return if (prefs.contains(key)) prefs.getBoolean(key, false) else null
    }

    /**
     * Stand des Servers merken (nach `?action=heute` bzw.
     * `?action=einstellungen`); null vergisst ihn wieder, wenn der Server die
     * Einstellung nicht (mehr) meldet. Im lokalen Modus ohne Wirkung.
     */
    fun merkeServerBreiWasser(aktiv: Boolean?) {
        if (mode == DataSourceMode.DEMO) return
        val key = breiWasserCacheKey()
        prefs.edit().apply { if (aktiv == null) remove(key) else putBoolean(key, aktiv) }.apply()
    }

    private fun breiWasserCacheKey(): String {
        val baseUrl = when (mode) {
            DataSourceMode.API -> apiBaseUrl
            DataSourceMode.API_KEY -> apiKeyBaseUrl
            DataSourceMode.CLOUDFLARE -> cloudflareBaseUrl
            DataSourceMode.DEMO -> ""
        }
        return "$KEY_BREI_WASSER_SERVER:${mode.gespeichert}:$baseUrl"
    }

    private fun ladeUrl(key: String): String {
        val url = prefs.getString(key, "").orEmpty().trim()
        if (url.isEmpty()) return ""
        return if (url.endsWith("/")) url else "$url/"
    }

    private fun migriereVonFlutter(context: Context) {
        if (prefs.getBoolean(KEY_MIGRIERT, false)) return

        val flutter = context.getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
        val editor = prefs.edit()
        for (key in listOf(KEY_MODE, KEY_API_KEY, KEY_API_BASE_URL, KEY_API_KEY_BASE_URL, KEY_CERT_FOLDER_URI)) {
            val wert = flutter.getString("flutter.$key", null)
            if (wert != null && !prefs.contains(key)) {
                editor.putString(key, wert)
            }
        }
        editor.putBoolean(KEY_MIGRIERT, true).apply()
    }

    private companion object {
        const val KEY_MODE = "data_source_mode"
        const val KEY_API_KEY = "api_key"
        const val KEY_MTLS_API_KEY = "mtls_api_key"
        const val KEY_API_BASE_URL = "api_base_url"
        const val KEY_API_KEY_BASE_URL = "api_key_base_url"
        const val KEY_CLOUDFLARE_BASE_URL = "cloudflare_base_url"
        const val KEY_CLOUDFLARE_API_KEY = "cloudflare_api_key"
        const val KEY_CF_CLIENT_ID = "cf_access_client_id"
        const val KEY_CF_CLIENT_SECRET = "cf_access_client_secret"
        const val KEY_CERT_FOLDER_URI = "cert_folder_uri"
        const val KEY_MIGRIERT = "migriert_von_flutter"
        const val KEY_BREI_WASSER_AKTIVIERT = "brei_wasser_aktiviert"
        // Bis 2.4.0 lag unter "brei_wasser_aktiv:…" ein Wert, der „aus“ und
        // „nicht gemeldet“ nicht unterschied; deshalb ein neuer Name.
        const val KEY_BREI_WASSER_SERVER = "brei_wasser_server"
    }
}
