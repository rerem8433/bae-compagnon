package app.bae.compagnon

import android.content.SharedPreferences
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Regarde sur GitHub si une version plus récente est publiée, au plus deux fois par jour. Rien d'autre n'est envoyé
 * que la demande elle-même. Sans Internet, l'appli n'en dit rien et réessaie plus tard.
 */
class Version(private val prefs: SharedPreferences, private val installed: String) {
    @Volatile private var busy = false

    /** Version publiée plus récente que celle-ci, d'après la dernière vérification réussie. */
    val available: String? get() = prefs.getString("latest", null)?.takeIf { isNewer(it, installed) }

    /** [announce] est appelé sur un fil de fond, seulement après une vérification qui trouve plus récent. */
    fun check(announce: (String) -> Unit) {
        val sinceLast = System.currentTimeMillis() - prefs.getLong("latestCheck", 0)
        if (busy || sinceLast in 0 until EVERY_MS) return
        busy = true
        Thread {
            try {
                val latest = fetch()
                if (latest != null) {
                    prefs.edit().putString("latest", latest).putLong("latestCheck", System.currentTimeMillis()).apply()
                    if (isNewer(latest, installed)) announce(latest)
                }
            } finally {
                busy = false
            }
        }.start()
    }

    private fun fetch(): String? = try {
        val c = URL(API).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "BaeCompagnon")
        if (c.responseCode == 200) clean(JSONObject(c.inputStream.bufferedReader().use { it.readText() }).optString("tag_name")) else null
    } catch (_: Exception) {
        null
    }

    companion object {
        const val PAGE = "https://github.com/rerem8433/bae-compagnon/releases/latest"
        private const val API = "https://api.github.com/repos/rerem8433/bae-compagnon/releases/latest"
        private const val EVERY_MS = 12 * 3600_000L

        /** « v1.5.2 » donne « 1.5.2 » ; null si ce n'est pas un numéro de version. */
        fun clean(tag: String): String? = tag.trim().removePrefix("v").takeIf { Regex("""\d{1,6}(\.\d{1,6}){1,3}""").matches(it) }

        /** Compare nombre par nombre : 1.10 > 1.9, et 1.5.2.1 > 1.5.2. */
        fun isNewer(candidate: String, current: String): Boolean {
            val a = (clean(candidate) ?: return false).split(".").map { it.toInt() }
            val b = (clean(current) ?: return false).split(".").map { it.toInt() }
            for (i in 0 until maxOf(a.size, b.size)) {
                val d = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
                if (d != 0) return d > 0
            }
            return false
        }
    }
}
