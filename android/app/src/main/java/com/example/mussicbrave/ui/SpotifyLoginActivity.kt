package com.example.mussicbrave.ui

import com.example.mussicbrave.tr
import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Bundle
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import com.example.mussicbrave.SpotifyAccount

/**
 * Inicio de sesión en Spotify en una pantalla propia: dentro de un diálogo de Compose la WebView
 * se queda en blanco. En cuanto hay sesión (cookie `sp_dc`) se guarda y se cierra.
 */
class SpotifyLoginActivity : ComponentActivity() {
    companion object { const val YOUTUBE = "youtube" }

    /** La de Google, para importar de YouTube Music: la sesión la guarda cifrada `YtMusicAccount`. */
    private val youtube by lazy { intent.getBooleanExtra(YOUTUBE, false) }

    private lateinit var web: WebView
    private var done = false
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val poll = object : Runnable {
        override fun run() {
            check()
            if (!done) handler.postDelayed(this, 1_000)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (youtube) com.example.mussicbrave.YtMusicAccount.open(com.example.mussicbrave.YtMusicStore(this))
        title = if (youtube) tr("Entrar en YouTube Music") else tr("Iniciar sesión en Spotify")
        val cookies = CookieManager.getInstance()
        cookies.setAcceptCookie(true)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            // El navegador real del móvil, sin las marcas de WebView ("; wv" y "Version/4.0"):
            // con un disfraz de PC el reCAPTCHA de Spotify falla ("Ha habido un error").
            // Los saltos a la app de Spotify ya se bloquean abajo.
            if (!youtube) settings.userAgentString = settings.userAgentString.replace("; wv", "").replace(Regex("""Version/\d+\.\d+ """), "")
            settings.javaScriptCanOpenWindowsAutomatically = true
            cookies.setAcceptThirdPartyCookies(this, true)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val scheme = request?.url?.scheme.orEmpty()
                    // Enlaces para abrir la app de Spotify (spotify://, intent://): se ignoran
                    return scheme != "http" && scheme != "https"
                }
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) { if (!youtube) Log.d("SpotifyLogin", "cargando $url") }
                override fun onPageFinished(view: WebView?, url: String?) { if (!youtube) Log.d("SpotifyLogin", "cargada $url"); check() }
                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                    if (request?.isForMainFrame == true) Log.w("SpotifyLogin", "error ${error?.errorCode} ${error?.description} en ${request.url}")
                }
            }
        }
        // Sin esto la página queda debajo de la hora y del teclado
        setContentView(android.widget.FrameLayout(this).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            addView(web)
            androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(this) { v, i ->
                val b = i.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars() or androidx.core.view.WindowInsetsCompat.Type.ime())
                v.setPadding(b.left, b.top, b.right, b.bottom)
                androidx.core.view.WindowInsetsCompat.CONSUMED
            }
        })
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (web.canGoBack()) web.goBack() else finish() }
        })
        web.loadUrl(if (youtube) com.example.mussicbrave.YtMusicAccount.LOGIN_URL else "https://accounts.spotify.com/login?continue=https%3A%2F%2Fopen.spotify.com%2F")
        handler.postDelayed(poll, 1_000)
    }

    private fun check() {
        if (done) return
        if (youtube) {
            // Solo cuando ya se ha vuelto a YouTube Music, con todas las cookies puestas
            if (web.url?.startsWith("https://music.youtube.com") != true) return
            if (!com.example.mussicbrave.YtMusicAccount.start(CookieManager.getInstance().getCookie("https://music.youtube.com"))) return
            done = true
            setResult(RESULT_OK)
            finish()
            return
        }
        val spDc = SpotifyAccount.spDcFromWebView() ?: return
        done = true
        SpotifyAccount.saveSignIn(this, spDc)
        setResult(RESULT_OK)
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacks(poll)
        // La WebView no se queda con la cuenta de Google: lo único guardado es la sesión cifrada
        if (youtube) { CookieManager.getInstance().run { removeAllCookies(null); flush() }; web.clearCache(true); web.clearHistory(); android.webkit.WebStorage.getInstance().deleteAllData() }
        web.destroy()
        super.onDestroy()
    }
}
