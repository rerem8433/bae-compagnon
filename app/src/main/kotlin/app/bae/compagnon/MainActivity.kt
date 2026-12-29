package app.bae.compagnon

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputFilter
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.io.SequenceInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Bae Compagnon : tutoriel au premier lancement, fenêtre de connexion (adresse IP, port, code d'appairage),
 * puis l'interface web du robot Bae dans un navigateur intégré, en portrait comme en paysage.
 */
class MainActivity : Activity() {

    private val main = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("compagnon", Context.MODE_PRIVATE) }
    private lateinit var root: FrameLayout
    private var web: WebView? = null
    private var tutoPage = -1
    @Volatile private var pendingToken: String? = null
    private val voix by lazy { Voix(this) { code -> web?.takeIf { isRobot(it.url) }?.evaluateJavascript(code, null) } }
    private val voixJs by lazy { assets.open("voix.js").bufferedReader().use { it.readText() } }

    private val updates by lazy { Version(prefs, version) }

    private val host: String get() = prefs.getString("host", "") ?: ""
    private val port: Int get() = prefs.getInt("port", DEFAULT_PORT)
    private val base: String get() = "http://$host:$port"

    /** Adresse du robot ? Android écrit « http://IP/ » sans le port quand c'est 80 : on compare hôte et port, pas le texte. */
    private fun isRobot(url: String?): Boolean {
        val u = Uri.parse(url ?: return false)
        return u.scheme == "http" && u.host == host && (if (u.port == -1) 80 else u.port) == port
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Bae accepte 7 connexions par téléphone et coupe les suivantes : ne pas garder les nôtres ouvertes à côté de la page
        System.setProperty("http.keepAlive", "false")
        root = FrameLayout(this).apply { setBackgroundColor(BG) }
        setContentView(root)
        when {
            !prefs.getBoolean("tutoDone", false) -> showTuto(0)
            host.isEmpty() -> showConnect()
            else -> showWeb()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // la page web suit la rotation sans se recharger ; le tutoriel se remet en page pour l'orientation
        if (tutoPage >= 0) showTuto(tutoPage)
    }

    // ------------------------------------------------------------------ tutoriel

    private class Page(val image: Int, val title: String, val text: String)

    private val pages = listOf(
        Page(R.drawable.tuto_1, "1. Ouvrez les Réglages",
            "Sur l'écran du robot, dans Bae, touchez « Réglages » (1), tout en bas de la barre de gauche."),
        Page(R.drawable.tuto_2, "2. Choisissez « Téléphone »",
            "Dans la liste des réglages, touchez « Téléphone » (2).\n\n" +
                "Si « Serveur pour l'appli téléphone » est sur « Non », touchez ce bouton pour le passer sur « Oui »."),
        Page(R.drawable.tuto_3, "3. Notez l'adresse et le port",
            "Vous y trouvez l'adresse IP (3), sur la ligne « Si le nom ne marche pas sur ton téléphone », et le port (4).\n\n" +
                "Touchez ensuite « Appairer un téléphone » (5)."),
        Page(R.drawable.tuto_4, "4. Notez le code",
            "Un code à 6 chiffres (6) s'affiche pendant 3 minutes, pour un seul téléphone. " +
                "Laissez cet écran ouvert sur le robot : le quitter annule le code.\n\n" +
                "Vous allez saisir ces informations maintenant. C'est à faire une seule fois : ce téléphone reste appairé, " +
                "même si le robot redémarre.\n\n" +
                "Avec Bae 1.6 ou plus ancien, le code est déjà affiché, mais il change à chaque redémarrage du robot."),
    )

    private fun showTuto(index: Int) {
        tutoPage = index
        destroyWeb()
        root.removeAllViews()
        val p = pages[index]
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        val image = ImageView(this).apply {
            setImageResource(p.image)
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = round(Color.BLACK, 16f)
            clipToOutline = true
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text("Étape ${index + 1} sur ${pages.size}", 13f, ACCENT, bold = true))
            addView(text(p.title, 22f, TEXT, bold = true), lp(top = 6))
            addView(text(p.text, 16f, TEXT2), lp(top = 12))
        }
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            if (index > 0) addView(button("Précédent", primary = false) { showTuto(index - 1) })
            val last = index == pages.size - 1
            addView(button(if (last) "J'ai noté" else "Suivant", primary = true) {
                if (last) { prefs.edit().putBoolean("tutoDone", true).apply(); tutoPage = -1; showConnect() } else showTuto(index + 1)
            }, lp(left = 12))
        }

        val content = LinearLayout(this).apply {
            orientation = if (landscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(ImageView(this@MainActivity).apply { setImageResource(R.drawable.bae_icon) }, LinearLayout.LayoutParams(dp(36), dp(36)))
            addView(text("Bae Compagnon", 18f, TEXT, bold = true), lp(left = 10))
        }
        if (landscape) {
            content.addView(image, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.25f).apply { gravity = Gravity.CENTER_VERTICAL })
            val side = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(header)
                addView(texts, lp(top = 16))
                addView(buttons, lp(top = 20))
            }
            content.addView(side, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(20); gravity = Gravity.CENTER_VERTICAL })
        } else {
            content.addView(header)
            content.addView(image, lp(top = 18))
            content.addView(texts, lp(top = 18))
            content.addView(buttons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(20) })
        }
        root.addView(ScrollView(this).apply { isFillViewport = true; addView(content) })
    }

    // ------------------------------------------------------------------ connexion

    private fun showConnect(message: String? = null) {
        if (web == null && tutoPage < 0) {
            root.removeAllViews()
            root.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                addView(ImageView(this@MainActivity).apply { setImageResource(R.drawable.bae_icon) }, LinearLayout.LayoutParams(dp(96), dp(96)))
                addView(text("Bae Compagnon", 22f, TEXT, bold = true).apply { gravity = Gravity.CENTER }, lp(top = 14))
                addView(button("Se connecter au robot", primary = true) { showConnect() }, lp(top = 24))
                addView(button("Revoir le tutoriel", primary = false) { showTuto(0) }, lp(top = 10))
            })
        }

        val ipField = field(host.ifEmpty { wifiPrefix() }, "Adresse IP, par ex. 192.168.1.20", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        val portField = field(port.toString(), "Port", InputType.TYPE_CLASS_NUMBER).apply { filters = arrayOf(InputFilter.LengthFilter(5)) }
        val codeField = field("", "Code d'appairage (6 chiffres)", InputType.TYPE_CLASS_NUMBER).apply { filters = arrayOf(InputFilter.LengthFilter(6)) }
        val status = text(message ?: "", 14f, if (message != null) WARN else TEXT2)
        val search = button("Chercher le robot", primary = false) {}

        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), 0)
            addView(label("Adresse IP"))
            addView(ipField, wide(top = 4))
            addView(label("Port"), lp(top = 12))
            addView(portField, wide(top = 4))
            addView(label("Code d'appairage"), lp(top = 12))
            addView(codeField, wide(top = 4))
            addView(text("Sur le robot : Réglages › Téléphone › « Appairer un téléphone ». Le code reste affiché 3 minutes. Laissez vide si ce téléphone est déjà appairé.", 12f, TEXT2), lp(top = 4))
            addView(search, lp(top = 14))
            addView(status, lp(top = 10))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Connexion au robot")
            .setView(ScrollView(this).apply { addView(form) })
            .setPositiveButton("Connexion", null)
            .setNegativeButton("Annuler", null)
            .create()

        search.setOnClickListener {
            val p = portField.text.toString().trim().toIntOrNull() ?: DEFAULT_PORT
            val prefix = subnet()
            if (prefix == null) { status.setTextColor(WARN); status.text = "Connectez d'abord le téléphone au Wi-Fi de la maison."; return@setOnClickListener }
            search.isEnabled = false
            status.setTextColor(TEXT2); status.text = "Recherche sur $prefix.1 à $prefix.254, port $p…"
            Thread {
                val found = scan(prefix, p)
                main.post {
                    search.isEnabled = true
                    if (found != null) { ipField.setText(found); status.setTextColor(OK); status.text = "Robot Bae trouvé : $found" }
                    else { status.setTextColor(WARN); status.text = "Aucun robot Bae trouvé sur le port $p. Vérifiez que le robot est allumé, sur le même Wi-Fi, et le port affiché sur le robot." }
                }
            }.start()
        }
        dialog.setOnShowListener {
            val ok = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            ok.setTextColor(ACCENT)
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(TEXT2)
            ok.setOnClickListener {
                val ip = ipField.text.toString().trim()
                val p = portField.text.toString().trim().toIntOrNull()
                val code = codeField.text.toString().trim()
                if (!IP.matches(ip)) { status.setTextColor(WARN); status.text = "Adresse IP invalide : 4 nombres séparés par des points."; return@setOnClickListener }
                if (p == null || p !in 1..65535) { status.setTextColor(WARN); status.text = "Port invalide."; return@setOnClickListener }
                if (code.isNotEmpty() && !CODE.matches(code)) { status.setTextColor(WARN); status.text = "Le code a 6 chiffres (4 avant Bae 1.6.0)."; return@setOnClickListener }
                ok.isEnabled = false
                status.setTextColor(TEXT2); status.text = "Connexion à $ip:$p…"
                Thread {
                    val result = connect(ip, p, code)
                    main.post {
                        ok.isEnabled = true
                        if (result.error != null) { status.setTextColor(WARN); status.text = result.error; return@post }
                        prefs.edit().putString("host", ip).putInt("port", p).apply()
                        pendingToken = result.token
                        dialog.dismiss()
                        showWeb(reload = true)
                    }
                }.start()
            }
        }
        dialog.show()
    }

    private class Result(val token: String? = null, val error: String? = null)

    /** Vérifie que c'est bien Bae, puis appaire si un code est donné. Fil de fond. */
    private fun connect(ip: String, port: Int, code: String): Result {
        if (!isBae(ip, port, 3000)) return Result(error = "Pas de robot Bae à l'adresse $ip, port $port. Vérifiez l'adresse, le port et que le robot est allumé sur le même Wi-Fi.")
        if (code.isEmpty()) return Result()
        return try {
            val c = URL("http://$ip:$port/api/pair").openConnection() as HttpURLConnection
            c.connectTimeout = 3000; c.readTimeout = 5000
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(JSONObject().put("code", code).put("device", deviceLabel(Build.VERSION.RELEASE, phoneName())).toString().toByteArray()) }
            val status = c.responseCode
            val body = (if (status in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            val json = try { JSONObject(body) } catch (_: Exception) { JSONObject() }
            if (status == 200 && json.optString("token").isNotEmpty()) Result(token = json.getString("token"))
            else Result(error = json.optString("error").ifEmpty { "Appairage refusé (erreur $status)." })
        } catch (e: Exception) {
            Result(error = "Le robot ne répond pas : ${e.message}")
        }
    }

    /** Nom donné au téléphone dans ses réglages, sinon son modèle. */
    private fun phoneName(): String =
        (if (Build.VERSION.SDK_INT >= 25) Settings.Global.getString(contentResolver, Settings.Global.DEVICE_NAME) else null)
            ?.takeIf { it.isNotBlank() } ?: Build.MODEL

    private fun isBae(ip: String, port: Int, timeoutMs: Int): Boolean = try {
        val c = URL("http://$ip:$port/manifest.webmanifest").openConnection() as HttpURLConnection
        c.connectTimeout = timeoutMs; c.readTimeout = timeoutMs
        c.responseCode == 200 && c.inputStream.bufferedReader().use { it.readText() }.contains("Bae", ignoreCase = false)
    } catch (_: Exception) {
        false
    }

    /** Essaie les 254 adresses du réseau Wi-Fi en parallèle ; renvoie la première qui est un robot Bae. */
    private fun scan(prefix: String, port: Int): String? {
        val found = AtomicReference<String?>(null)
        val pool = Executors.newFixedThreadPool(48)
        for (i in 1..254) pool.execute {
            if (found.get() == null && isBae("$prefix.$i", port, 700)) found.compareAndSet(null, "$prefix.$i")
        }
        pool.shutdown()
        pool.awaitTermination(30, TimeUnit.SECONDS)
        return found.get()
    }

    @Suppress("DEPRECATION")
    private fun subnet(): String? {
        val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return null
        val ip = wifi.connectionInfo?.ipAddress ?: 0
        if (ip == 0) return null
        return "${ip and 0xff}.${ip shr 8 and 0xff}.${ip shr 16 and 0xff}"
    }

    private fun wifiPrefix(): String = subnet()?.let { "$it." } ?: ""

    // ------------------------------------------------------------------ navigateur intégré

    @SuppressLint("SetJavaScriptEnabled")
    private fun showWeb(reload: Boolean = false) {
        tutoPage = -1
        val w = web ?: WebView(this).also { w ->
            w.setBackgroundColor(BG)
            w.settings.javaScriptEnabled = true
            w.settings.domStorageEnabled = true
            w.settings.mediaPlaybackRequiresUserGesture = false
            w.addJavascriptInterface(voix, "BaeVoix")
            w.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val url = request.url
                    if (isRobot(url.toString())) return false
                    // lien vers un autre site : navigateur du téléphone
                    try { startActivity(Intent(Intent.ACTION_VIEW, url)) } catch (_: Exception) {}
                    return true
                }

                override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                    voix.stop()
                    main.removeCallbacks(reloadPage)
                    incomplete = false
                }

                // le module vocal est placé en tête du script de Bae : il est là avant tout le reste. En cas d'échec, Bae se
                // charge normalement et le module est ajouté ensuite (ci-dessous)
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    if (request.method != "GET" || request.url.path != "/app.js" || !isRobot(request.url.toString())) return null
                    return try {
                        val c = URL(request.url.toString()).openConnection() as HttpURLConnection
                        c.connectTimeout = 5000; c.readTimeout = 15000
                        if (c.responseCode != 200) return null
                        // le jeton d'un nouvel appairage est posé ici, avant que Bae ne lise le sien
                        val head = (pendingToken?.let { storeToken(it) } ?: "") + voixJs + "\n"
                        WebResourceResponse("text/javascript", "utf-8", SequenceInputStream(head.byteInputStream(), c.inputStream))
                    } catch (_: Exception) {
                        null
                    }
                }

                // dès que la page s'affiche, avant que Bae ne dessine ses boutons
                override fun onPageCommitVisible(view: WebView, url: String) { if (isRobot(url)) view.evaluateJavascript(voixJs, null) }

                override fun onPageFinished(view: WebView, url: String) {
                    if (!isRobot(url)) return
                    view.evaluateJavascript(voixJs, null)
                    if (!incomplete) reloads = 0
                    val t = pendingToken ?: return
                    // normalement déjà posé avec app.js ; sinon (module non ajouté) on le pose et on recharge
                    view.evaluateJavascript("(function(){try{return localStorage.getItem('toque.token')==='$t'}catch(e){return true}})()") { done ->
                        if (pendingToken != t) return@evaluateJavascript
                        pendingToken = null
                        if (done != "true") view.evaluateJavascript(storeToken(t) + "location.reload();", null)
                    }
                }

                override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                    if (isPagePart(request)) partMissing()
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (request.isForMainFrame) showOffline() else if (isPagePart(request)) partMissing()
                }

                @Deprecated("Android 6")
                @Suppress("DEPRECATION")
                override fun onReceivedError(view: WebView, errorCode: Int, description: String?, failingUrl: String?) {
                    if (failingUrl == view.url || isRobot(failingUrl)) showOffline()
                }
            }
            web = w
        }
        if (w.parent == null) { root.removeAllViews(); root.addView(w) }
        if (reload || !isRobot(w.url)) w.loadUrl("$base/")
    }

    private fun storeToken(token: String) = "try{localStorage.setItem('toque.token','$token')}catch(e){};"

    // Un navigateur ne redemande pas un script raté (robot saturé, Wi-Fi faible) : l'accueil s'affiche, puis Bae échoue
    // sur « Guide is not defined ». On recharge la page, en laissant au robot le temps de fermer les connexions.
    @Volatile private var incomplete = false
    private var reloads = 0
    private val reloadPage = Runnable { web?.reload() }

    private fun isPagePart(request: WebResourceRequest): Boolean =
        isRobot(request.url.toString()) && isPagePart(request.url.path ?: "")

    private fun partMissing() {
        if (incomplete) return
        incomplete = true
        if (reloads >= MAX_RELOADS) {
            reloads = 0
            Toast.makeText(this, "Bae mal chargé : quittez l'appli, puis rouvrez-la.", Toast.LENGTH_LONG).show()
            return
        }
        reloads++
        main.postDelayed(reloadPage, 1500L * reloads)
    }

    // ------------------------------------------------------------------ bouton Veille

    /** Menu du bouton Retour sur l'accueil de Bae : veille, nouveau code, autre robot, tutoriel. */
    private fun robotMenu(withQuit: Boolean = false) {
        val items = mutableListOf(
            "Mettre le robot en veille" to { sleepRobot() },
            "Appairer ce téléphone (code)" to { showConnect("Sur le robot, touchez Réglages › Téléphone › « Appairer un téléphone », puis saisissez le code affiché.") },
            "Changer de robot (adresse, port)" to { showConnect() },
            "Diagnostic des commandes vocales" to { showVoiceReport() },
            "Revoir le tutoriel" to { showTuto(0) },
        )
        // un toast ne se touche pas : c'est ici qu'on ouvre le téléchargement
        val newer = updates.available
        if (newer != null) items.add(0, "Télécharger la version $newer" to { openDownload() })
        else items += "Rechercher une mise à jour" to { searchUpdate() }
        if (withQuit) items += "Quitter" to { finish() }
        AlertDialog.Builder(this)
            .setTitle("Bae Compagnon $version")
            .setItems(items.map { it.first }.toTypedArray()) { _, which -> items[which].second() }
            .setNegativeButton("Fermer", null)
            .show()
    }

    private fun openDownload() {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Version.PAGE))) }
        catch (_: Exception) { Toast.makeText(this, "Aucun navigateur pour ouvrir ${Version.PAGE}", Toast.LENGTH_LONG).show() }
    }

    private fun searchUpdate() {
        val wait = Toast.makeText(this, "Recherche d'une mise à jour…", Toast.LENGTH_SHORT).apply { show() }
        updates.search { latest -> main.post {
            wait.cancel()   // sinon la réponse attend la fin de ce message
            if (isFinishing || isDestroyed) return@post
            when {
                latest == null -> Toast.makeText(this, "GitHub ne répond pas. Vérifiez la connexion Internet du téléphone.", Toast.LENGTH_LONG).show()
                !Version.isNewer(latest, version) -> Toast.makeText(this, "Vous avez la dernière version ($version).", Toast.LENGTH_LONG).show()
                else -> AlertDialog.Builder(this).setTitle("Version $latest disponible").setMessage("Vous avez la version $version.")
                    .setPositiveButton("Télécharger") { _, _ -> openDownload() }.setNegativeButton("Plus tard", null).show()
            }
        } }
    }

    private fun checkUpdates() = updates.check { v ->
        main.post { if (!isFinishing) Toast.makeText(this, "Bae Compagnon $v est disponible. Menu du bouton Retour pour la télécharger.", Toast.LENGTH_LONG).show() }
    }

    private val version: String get() = packageManager.getPackageInfo(packageName, 0).versionName ?: ""

    /** Tout ce qu'il faut pour comprendre une panne de la voix, à copier d'un appui. */
    private fun showVoiceReport() {
        val w = web ?: return
        w.evaluateJavascript("(function(){try{return 'module '+(window.__baeVoix?'chargé':'ABSENT')+', pont '+(typeof window.BaeVoix)+', sécurisé '+window.isSecureContext+', reconnaissance '+(typeof window.webkitSpeechRecognition)+', bouton '+document.querySelectorAll('.vrow .vbtn').length}catch(e){return String(e)}})()") { page ->
            val report = "Bae Compagnon $version · Android ${Build.VERSION.RELEASE} · ${Build.MANUFACTURER} ${Build.MODEL}\n" +
                "Navigateur intégré : ${Regex("Chrome/([\\d.]+)").find(w.settings.userAgentString)?.groupValues?.get(1)}\n" +
                "Page : ${page?.trim('"')}\nAdresse : ${w.url}\n${voix.report()}"
            AlertDialog.Builder(this).setTitle("Commandes vocales").setMessage(report)
                .setPositiveButton("Copier") { _, _ ->
                    (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Bae Compagnon", report))
                    Toast.makeText(this, "Copié", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Fermer", null).show()
        }
    }

    /** Le jeton d'appairage est celui que l'interface de Bae garde dans la page. */
    private fun sleepRobot() {
        val w = web ?: return
        w.evaluateJavascript("(function(){try{return localStorage.getItem('toque.token')}catch(e){return null}})()") { raw ->
            val token = raw?.trim()?.takeIf { it.length > 2 && it.startsWith("\"") }?.trim('"')
            Thread {
                val (status, error) = try {
                    val c = URL("$base/api/sleep").openConnection() as HttpURLConnection
                    c.connectTimeout = 3000; c.readTimeout = 12000
                    c.requestMethod = "POST"; c.doOutput = true
                    c.setRequestProperty("Content-Type", "application/json")
                    if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
                    c.outputStream.use { it.write("{}".toByteArray()) }
                    val code = c.responseCode
                    val body = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
                    code to (try { JSONObject(body).optString("error") } catch (_: Exception) { "" })
                } catch (e: Exception) {
                    0 to "Le robot ne répond pas."
                }
                main.post {
                    val msg = when {
                        status == 200 -> "Robot en veille"
                        status == 401 -> "Ce téléphone n'est pas (ou plus) appairé. Appuyez sur Retour › Appairer ce téléphone."
                        error.isNotEmpty() -> error
                        else -> "Mise en veille impossible (erreur $status)."
                    }
                    Toast.makeText(this, msg, if (status == 200) Toast.LENGTH_SHORT else Toast.LENGTH_LONG).show()
                }
            }.start()
        }
    }

    private fun showOffline() {
        destroyWeb()
        root.removeAllViews()
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(28), dp(28), dp(28))
            addView(ImageView(this@MainActivity).apply { setImageResource(R.drawable.bae_icon) }, LinearLayout.LayoutParams(dp(72), dp(72)))
            addView(text("Robot injoignable", 22f, TEXT, bold = true).apply { gravity = Gravity.CENTER }, lp(top = 16))
            addView(text("Pas de réponse de $host:$port. Vérifiez que le robot est allumé et que le téléphone est sur le même Wi-Fi.", 15f, TEXT2).apply { gravity = Gravity.CENTER }, lp(top = 8))
            addView(button("Réessayer", primary = true) { showWeb(reload = true) }, lp(top = 22))
            addView(button("Changer de robot", primary = false) { showConnect() }, lp(top = 10))
        })
    }

    private fun destroyWeb() {
        main.removeCallbacks(reloadPage)
        voix.stop()
        web?.let { (it.parent as? ViewGroup)?.removeView(it); it.destroy() }
        web = null
    }

    @Deprecated("Bouton Retour")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        val w = web
        when {
            tutoPage > 0 -> showTuto(tutoPage - 1)
            w != null && w.parent != null && w.canGoBack() -> w.goBack()
            w != null && w.parent != null -> robotMenu(withQuit = true)
            else -> super.onBackPressed()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == Voix.REQUEST_MIC) voix.onPermission(grantResults.firstOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED)
    }

    override fun onPause() { super.onPause(); voix.onPause() }
    override fun onResume() { super.onResume(); voix.onResume(); checkUpdates() }

    override fun onDestroy() {
        destroyWeb()
        voix.destroy()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ petits outils d'interface

    private fun dp(v: Int): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun round(color: Int, radiusDp: Float, stroke: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radiusDp.toInt()).toFloat()
        if (stroke != 0) setStroke(dp(1), stroke)
    }

    private fun lp(top: Int = 0, left: Int = 0) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        .apply { topMargin = dp(top); leftMargin = dp(left) }

    private fun wide(top: Int = 0) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        .apply { topMargin = dp(top) }

    private fun text(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s; setTextColor(color); setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setLineSpacing(0f, 1.15f)
    }

    private fun label(s: String) = text(s, 13f, TEXT2, bold = true)

    private fun field(value: String, hint: String, type: Int) = EditText(this).apply {
        setText(value); this.hint = hint; inputType = type; setSingleLine()
        setTextColor(TEXT); setHintTextColor(0xFF6B7280.toInt())
        background = round(FIELD, 10f, STROKE)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        setSelection(text.length)
    }

    private fun button(s: String, primary: Boolean, onClick: () -> Unit) = Button(this).apply {
        text = s; isAllCaps = false; setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(if (primary) ON_ACCENT else TEXT)
        background = round(if (primary) ACCENT else FIELD, 24f, if (primary) 0 else STROKE)
        setPadding(dp(22), dp(10), dp(22), dp(10))
        minHeight = dp(46); minimumHeight = dp(46); stateListAnimator = null
        setOnClickListener { onClick() }
    }

    companion object {
        const val DEFAULT_PORT = 8080
        private val IP = Regex("""^((25[0-5]|2[0-4]\d|1?\d?\d)\.){3}(25[0-5]|2[0-4]\d|1?\d?\d)$""")
        private const val MAX_RELOADS = 3
        /** Fichier sans lequel la page de Bae ne marche pas (les images et les données, elles, se redemandent). */
        fun isPagePart(path: String): Boolean = Regex("^/[^/]+\\.(js|css)$").matches(path)

        /** 6 chiffres depuis Bae 1.6.0, 4 avant. */
        val CODE = Regex("""\d{4}|\d{6}""")

        /**
         * Nom affiché sur le robot parmi les téléphones appairés. Depuis la 1.7.0, Bae ne garde que ce qui suit
         * « Android <version>; », comme dans l'en-tête d'un navigateur : « Android · Compagnon Pixel 8 ».
         */
        fun deviceLabel(android: String, name: String): String {
            val clean = name.replace(Regex("[();\\s]+"), " ").trim().take(20).trim()
            return "Bae Compagnon (Android $android; ${"Compagnon $clean".trim()})"
        }

        // couleurs de l'interface web de Bae (app.css)
        val BG = 0xFF0E0F10.toInt()
        val FIELD = 0xFF1A1C1F.toInt()
        val STROKE = 0xFF2C3035.toInt()
        val TEXT = 0xFFF3F4F6.toInt()
        val TEXT2 = 0xFFA1A7B0.toInt()
        val ACCENT = 0xFFFF8A3D.toInt()
        val ON_ACCENT = 0xFF1A0E05.toInt()
        val OK = 0xFF3DDC97.toInt()
        val WARN = 0xFFFFC14D.toInt()
    }
}
