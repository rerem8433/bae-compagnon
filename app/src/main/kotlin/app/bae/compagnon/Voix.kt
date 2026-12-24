package app.bae.compagnon

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.widget.Toast
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

/**
 * Écoute (reconnaissance vocale d'Android) et lecture à voix haute pour l'interface de Bae : assets/voix.js les lui
 * présente sous leurs noms de navigateur. Bae décide seul de ce que fait chaque mot, et demande toujours une
 * confirmation à l'écran pour « stop ». Tout se passe sur le fil principal.
 */
class Voix(private val a: Activity, private val js: (String) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeech: Pair<String, String>? = null

    private var wanted = false      // l'utilisateur a activé « Commandes »
    private var visible = true      // l'appli est au premier plan
    private var speaking = false    // l'appli parle : elle ne doit pas s'entendre elle-même
    private var lang = "fr-FR"
    private var offline = true      // d'abord sur le téléphone, sans envoyer la voix sur Internet
    private var failures = 0
    private var pickService = false
    private val restart = Runnable { listen() }

    // certains téléphones acceptent la demande d'écoute sans jamais répondre : ne pas afficher « j'écoute » pour rien
    private val noAnswer = Runnable { note("écoute : aucune réponse d'Android"); failed(NO_ANSWER) }

    // « suivant », « précédent », « répète » : inutile d'attendre qu'Android juge la phrase finie (1 à 2 s de plus)
    private var quickWord: String? = null
    private val quick = Runnable {
        val said = quickWord ?: return@Runnable
        // écoute fermée pour de bon : sa réponse finale, encore en route, ferait avancer de deux étapes
        recognizer.also { recognizer = null }?.destroy()
        heard(said)
        again(AGAIN_MS)
    }
    private fun dropQuick() { quickWord = null; main.removeCallbacks(quick) }

    /** Dit à la page si le micro écoute vraiment : le bouton « Commandes » pâlit quand parler ne sert à rien. */
    private fun ear(open: Boolean) { js("window.__baeOreille&&window.__baeOreille($open)") }

    private fun heard(said: String) {
        dropQuick(); ear(false)
        if (!wanted || speaking || !isCommandLike(said)) return
        Toast.makeText(a, "« $said »", Toast.LENGTH_SHORT).show()
        js("window.__baeEntendu&&window.__baeEntendu(${JSONObject.quote(said)})")
    }

    // ---------------------------------------------------------------- appelé par la page (fil quelconque)

    @JavascriptInterface fun ecouter(l: String) { main.post { start(l) } }
    @JavascriptInterface fun arreter() { main.post { stop() } }
    @JavascriptInterface fun dire(text: String, l: String) { main.post { speak(text, l) } }
    @JavascriptInterface fun message(text: String) { main.post { Toast.makeText(a, text, Toast.LENGTH_LONG).show() } }
    @JavascriptInterface fun taire() { main.post { silence() } }

    /** Derniers évènements, pour comprendre une panne : BaeVoix.trace() dans la page. */
    private val events = ArrayDeque<String>()
    @JavascriptInterface fun trace(): String = synchronized(events) { events.joinToString("\n") }
    fun report(): String = "Micro : ${if (micAllowed()) "autorisé" else "non autorisé"} · services : " +
        services().joinToString { it.packageName }.ifEmpty { "aucun" } + " · choisi dans Android : ${SpeechRecognizer.isRecognitionAvailable(a)}\n" +
        trace().ifEmpty { "Aucune écoute demandée pour l'instant." }

    private fun note(e: String) {
        Log.i(TAG, e)
        synchronized(events) { events.addLast("${System.currentTimeMillis() % 1_000_000} $e"); while (events.size > 30) events.removeFirst() }
    }

    // ---------------------------------------------------------------- écoute

    private fun start(l: String) {
        note("commandes vocales demandées ($l)")
        lang = l
        pickService = !SpeechRecognizer.isRecognitionAvailable(a)   // installé, mais pas choisi dans Android
        if (pickService && services().isEmpty()) {
            fail("Ce téléphone n'a pas de reconnaissance vocale. Installez « Reconnaissance et synthèse vocales » de Google."); return
        }
        wanted = true; failures = 0; offline = true
        if (!micAllowed())
            a.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
        else begin()
    }

    private fun micAllowed() = a.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun onPermission(granted: Boolean) {
        if (!wanted) return
        if (granted) begin() else fail("Sans le micro, pas de commandes vocales.")
    }

    private fun begin() {
        // les mains sont prises : l'écran du téléphone reste allumé tant qu'on écoute
        a.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        listen()
    }

    fun stop() {
        wanted = false
        dropQuick()
        main.removeCallbacks(restart); main.removeCallbacks(noAnswer)
        a.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        recognizer.also { recognizer = null }?.destroy()
    }

    private fun fail(message: String) {
        note("écoute arrêtée : $message")
        stop()
        Toast.makeText(a, message, Toast.LENGTH_LONG).show()
        js("window.__baeEcouteFinie&&window.__baeEcouteFinie()")
    }

    private fun listen() {
        main.removeCallbacks(restart)
        if (!wanted || !visible || speaking) return
        val r = recognizer ?: create().also { it.setRecognitionListener(Listener(it)); recognizer = it }
        try {
            r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, a.packageName)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, offline))
            main.removeCallbacks(noAnswer); main.postDelayed(noAnswer, ANSWER_MS)
        } catch (e: SecurityException) {
            fail("Écoute refusée par le téléphone.")
        }
    }

    private fun services() = a.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0).map { it.serviceInfo }

    /** Le service vocal choisi dans Android ; s'il n'y en a pas, le premier installé (celui de Google de préférence). */
    private fun create(): SpeechRecognizer {
        if (pickService) {
            val all = services()
            val s = all.firstOrNull { it.packageName == "com.google.android.googlequicksearchbox" } ?: all.firstOrNull { it.packageName == "com.google.android.tts" } ?: all.firstOrNull()
            if (s != null) note("écoute : service ${s.packageName}")
            if (s != null) return SpeechRecognizer.createSpeechRecognizer(a, ComponentName(s.packageName, s.name))
        }
        return SpeechRecognizer.createSpeechRecognizer(a)
    }

    private fun again(delayMs: Long) {
        main.removeCallbacks(restart)
        if (wanted) main.postDelayed(restart, delayMs)
    }

    private fun failed(error: Int) {
        dropQuick(); ear(false)
        // pas de service choisi dans Android, ou service muet : on en prend un nous-mêmes
        if (error == SpeechRecognizer.ERROR_CLIENT || error == NO_ANSWER) pickService = true
        recognizer.also { recognizer = null }?.destroy()
        if (++failures >= MAX_FAILURES) { fail("L'écoute ne marche pas sur ce téléphone (erreur $error). Vérifiez l'appli Google ou « Reconnaissance et synthèse vocales »."); return }
        again(1000L * failures)
    }

    /** Une écoute. [r] : Android peut encore parler d'une écoute déjà fermée, on n'en tient pas compte. */
    private inner class Listener(private val r: SpeechRecognizer) : RecognitionListener {
        override fun onResults(results: Bundle?) {
            if (r !== recognizer) return
            main.removeCallbacks(noAnswer)
            failures = 0
            heard(choose(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: emptyList()))
            again(AGAIN_MS)
        }

        override fun onError(error: Int) {
            if (r !== recognizer) return
            main.removeCallbacks(noAnswer)
            // Android abandonne alors qu'un mot net vient d'être entendu : on le garde
            val word = quickWord
            if (word != null && error in listOf(SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) { failures = 0; heard(word); again(AGAIN_MS); return }
            dropQuick(); ear(false)
            note("écoute : erreur $error (échecs $failures, hors ligne $offline, service choisi $pickService)")
            when (error) {
                // silence ou rien de reconnu : le cas normal quand personne ne parle
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> { failures = 0; again(AGAIN_MS); return }
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> if (!micAllowed()) { fail("Sans le micro, pas de commandes vocales."); return }
                // langue absente du téléphone : par Internet
                LANGUAGE_NOT_SUPPORTED, LANGUAGE_UNAVAILABLE -> if (offline) { offline = false; again(250); return }
            }
            failed(error)
        }

        override fun onReadyForSpeech(params: Bundle?) { if (r !== recognizer) return; main.removeCallbacks(noAnswer); note("écoute : prête"); ear(true) }
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partialResults: Bundle?) {
            if (r !== recognizer || !wanted || speaking) return
            val said = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim() ?: ""
            if (said.isEmpty() || said == quickWord) return
            dropQuick()
            // un court délai : « suivant » peut n'être que le début d'une phrase
            if (isMove(said)) { quickWord = said; main.postDelayed(quick, QUICK_MS) }
        }
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    // ---------------------------------------------------------------- lecture à voix haute

    private fun speak(text: String, l: String) {
        if (text.isBlank() || !visible) return
        val t = tts
        if (t == null) {
            pendingSpeech = text to l
            tts = TextToSpeech(a) { status -> main.post {
                ttsReady = status == TextToSpeech.SUCCESS
                note("voix : synthèse " + if (ttsReady) "prête" else "absente")
                val p = pendingSpeech; pendingSpeech = null
                if (ttsReady && p != null) speak(p.first, p.second)
                else if (!ttsReady) Toast.makeText(a, "Pas de synthèse vocale sur ce téléphone.", Toast.LENGTH_LONG).show()
            } }
            return
        }
        if (!ttsReady) { pendingSpeech = text to l; return }
        t.language = Locale.forLanguageTag(l)
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { main.post { spoken(utteranceId) } }
            @Deprecated("Android 6") override fun onError(utteranceId: String?) { main.post { spoken(utteranceId) } }
            override fun onError(utteranceId: String?, errorCode: Int) { main.post { spoken(utteranceId) } }
        })
        speaking = true
        dropQuick(); ear(false)
        note("voix : ${text.length} caractères")
        main.removeCallbacks(restart); main.removeCallbacks(noAnswer)
        recognizer?.cancel()
        val id = (++utterance).toString()
        if (t.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) spoken(id)
    }

    private var utterance = 0
    private fun spoken(id: String?) {
        if (id != utterance.toString()) return   // une phrase plus récente parle encore
        speaking = false
        note("voix : terminé")
        again(300)
    }

    private fun silence() {
        pendingSpeech = null
        if (!speaking) return
        tts?.stop(); utterance++; speaking = false
        again(300)
    }

    // ---------------------------------------------------------------- vie de l'appli

    fun onPause() { visible = false; dropQuick(); ear(false); main.removeCallbacks(restart); main.removeCallbacks(noAnswer); recognizer?.cancel(); silence() }
    fun onResume() { visible = true; if (wanted) again(300) }
    fun destroy() { stop(); tts?.shutdown(); tts = null; ttsReady = false; speaking = false }

    companion object {
        const val REQUEST_MIC = 41
        private const val TAG = "BaeVoix"
        private const val MAX_FAILURES = 4
        private const val NO_ANSWER = -1
        private const val ANSWER_MS = 5_000L
        private const val LANGUAGE_NOT_SUPPORTED = 12   // SpeechRecognizer, Android 12
        private const val LANGUAGE_UNAVAILABLE = 13
        private const val MAX_WORDS = 6
        private const val AGAIN_MS = 100L
        private const val QUICK_MS = 500L

        private fun norm(s: String) = Normalizer.normalize(s.lowercase().trim(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        private val MOVE = Regex("(etape )?(suivante?|precedente?|repete|next|previous|repeat|weiter|zuruck|wiederholen)")
        // les mots que Bae reconnaît (voiceCommand dans son app.js)
        private val KNOWN = Regex("suivant|apres|ensuite|next|weiter|nachste|precedent|retour|avant|prev|back|zuruck|vorher|repet|relis|redis|encore|repeat|again|wiederhol|" +
            "ajoute|c.?est (fait|bon)|termine|added|done|fertig|hinzugefugt|pause|reprend|continue|resume|minuteur|timer|stop|arrete")

        /** Changer d'étape ou la relire, et rien d'autre : ces mots ne touchent jamais au moteur. */
        fun isMove(said: String): Boolean = MOVE.matches(norm(said))

        /** Android propose plusieurs interprétations. La première compte ; les autres ne servent qu'à retrouver un « suivant » mal compris. */
        fun choose(heard: List<String>): String {
            val first = heard.firstOrNull()?.trim() ?: return ""
            if (!isCommandLike(first) || KNOWN.containsMatchIn(norm(first))) return first
            return heard.drop(1).firstOrNull { isMove(it) }?.trim() ?: first
        }

        /** Une commande est courte : une conversation à côté du téléphone ne doit rien déclencher. */
        fun isCommandLike(said: String): Boolean = said.split(Regex("\\s+")).count { it.isNotEmpty() } in 1..MAX_WORDS
    }
}
