package app.bae.compagnon

import android.content.SharedPreferences
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Regarde sur GitHub si une version plus récente est publiée, au plus une fois par heure, ou à la demande. Rien d'autre n'est envoyé
 * que la demande elle-même. Sans Internet, l'appli n'en dit rien et réessaie plus tard.
 */
class Version(private val prefs: SharedPreferences, private val installed: String) {
    @Volatile private var busy = false

    /** Version publiée plus récente que celle-ci, d'après la dernière vérification réussie. */
    val available: String? get() = prefs.getString("latest", null)?.takeIf { isNewer(it, installed) }

    /** Vérification discrète à l'ouverture. [announce] (fil de fond) : version plus récente, pas encore annoncée aujourd'hui. */
    fun check(announce: (String) -> Unit) {
        if (busy || !due(prefs.getLong("latestCheck", 0), System.currentTimeMillis(), CHECK_MS)) return
        busy = true
        Thread {
            try {
                val latest = refresh()
                val now = System.currentTimeMillis()
                if (latest != null && isNewer(latest, installed) && (latest != prefs.getString("announced", null) || due(prefs.getLong("announcedAt", 0), now, ANNOUNCE_MS))) {
                    announced(latest)
                    announce(latest)
                }
            } finally {
                busy = false
            }
        }.start()
    }

    /** Vérification demandée dans le menu : toujours faite, et toujours une réponse. [done] (fil de fond) : dernière version publiée, null si GitHub ne répond pas. */
    fun search(done: (String?) -> Unit) {
        Thread {
            val latest = refresh()
            if (latest != null && isNewer(latest, installed)) announced(latest)
            done(latest)
        }.start()
    }

    private fun refresh(): String? = fetch()?.also { prefs.edit().putString("latest", it).putLong("latestCheck", System.currentTimeMillis()).apply() }

    private fun announced(version: String) = prefs.edit().putString("announced", version).putLong("announcedAt", System.currentTimeMillis()).apply()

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
        private const val CHECK_MS = 3600_000L
        private const val ANNOUNCE_MS = 24 * 3600_000L

        /** Assez de temps écoulé ? Une date dans le futur (horloge du téléphone corrigée depuis) ne bloque rien. */
        fun due(last: Long, now: Long, every: Long): Boolean = now - last !in 0 until every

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
