package com.example.mussicbrave.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.widget.FrameLayout
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import coil.Coil
import coil.ImageLoader
import com.example.mussicbrave.Lang
import com.example.mussicbrave.LyricsRepository
import com.example.mussicbrave.R
import com.example.mussicbrave.playback.SongSound
import com.example.mussicbrave.ui.theme.Accent

/**
 * La pantalla del coche, prestada a otra app con nuestra firma. Esa app solo pone la ventana: [borrow] busca la AgommMusic
 * instalada y es ella quien la pinta con [show], con su código y sus dibujos. Así cambia sola con cada versión y no hay
 * que volver a instalarla. Por eso no pueden cambiar nunca ni el nombre de esta clase ni el de [show] y lo que recibe.
 */
object CarStage {
    /** Pinta en [activity] la pantalla de la AgommMusic instalada; si no puede, false y se queda con la que trae. */
    fun borrow(activity: Activity): Boolean = runCatching {
        val apps = activity.packageManager
        // Solo de una app nuestra: la que lleva la misma firma
        val home = apps.queryIntentServices(Intent("androidx.media3.session.MediaLibraryService"), 0).map { it.serviceInfo.packageName }
            .first { it != activity.packageName && apps.checkSignatures(it, activity.packageName) == PackageManager.SIGNATURE_MATCH }
        val version = apps.getPackageInfo(home, 0).lastUpdateTime
        val notes = activity.getSharedPreferences("prestada", Context.MODE_PRIVATE)
        if (notes.getLong("falla", 0) == version) return false
        val code = activity.createPackageContext(home, Context.CONTEXT_INCLUDE_CODE or Context.CONTEXT_IGNORE_SECURITY)
        val show = code.classLoader.loadClass("com.example.mussicbrave.ui.CarStage").getMethod("show", Activity::class.java, Context::class.java)
        // Si esa versión se cierra sola, la próxima vez sale la de dentro hasta que se actualice
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e -> notes.edit().putLong("falla", version).commit(); before?.uncaughtException(t, e) }
        show.invoke(null, activity, code)
        true
    }.getOrDefault(false)

    /** La llama por su nombre la otra app, así que solo recibe cosas de Android. [code]: AgommMusic vista desde ella. */
    @JvmStatic
    fun show(activity: Activity, code: Context) {
        val app = Dressed(activity.applicationContext, code, null)
        val here = Dressed(activity, code, app)
        Lang.init(app.filesDir)
        Accent.init(app)
        LyricsRepository.init(app)
        SongSound.init(app)
        Coil.setImageLoader(ImageLoader.Builder(app).crossfade(220).respectCacheHeaders(false).build())
        val life = Life(activity)
        activity.setContentView(object : FrameLayout(here) {
            override fun dispatchConfigurationChanged(c: Configuration) { here.follow(c); super.dispatchConfigurationChanged(c) }
        }.apply {
            setViewTreeLifecycleOwner(life)
            setViewTreeSavedStateRegistryOwner(life)
            setViewTreeOnBackPressedDispatcherOwner(life)
            addView(ComposeView(here).apply { setContent { CarRoot(activity::finish) } })
        })
    }

    /** La ventana y los permisos son de la otra app ([base]); los dibujos, las letras y el código, de AgommMusic. */
    private class Dressed(base: Context, private val code: Context, private val app: Context?) : ContextWrapper(base) {
        private var look = dress(base.resources.configuration)
        private val inflater by lazy { LayoutInflater.from(base).cloneInContext(this) }

        private fun dress(c: Configuration) = ContextThemeWrapper(code.createConfigurationContext(c), R.style.Theme_MussicBrave)
        fun follow(c: Configuration) { look = dress(c) }
        override fun getResources() = look.resources
        override fun getAssets() = look.assets
        override fun getTheme() = look.theme
        override fun setTheme(id: Int) = look.setTheme(id)
        override fun getClassLoader(): ClassLoader = code.classLoader
        override fun getApplicationContext() = app ?: this
        override fun getSystemService(name: String): Any? = if (name == LAYOUT_INFLATER_SERVICE) inflater else super.getSystemService(name)
    }

    /** La vida de la ventana, contada a lo que hay dentro. */
    private class Life(private val activity: Activity) : SavedStateRegistryOwner, OnBackPressedDispatcherOwner, Application.ActivityLifecycleCallbacks {
        override val lifecycle = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this).apply { performRestore(null) }
        override val savedStateRegistry get() = saved.savedStateRegistry
        override val onBackPressedDispatcher = OnBackPressedDispatcher { activity.finish() }

        init {
            lifecycle.currentState = Lifecycle.State.CREATED
            if (Build.VERSION.SDK_INT >= 33) onBackPressedDispatcher.setOnBackInvokedDispatcher(activity.onBackInvokedDispatcher)
            activity.application.registerActivityLifecycleCallbacks(this)
        }

        private fun to(a: Activity, state: Lifecycle.State) { if (a === activity) lifecycle.currentState = state }
        override fun onActivityCreated(a: Activity, state: Bundle?) = Unit
        override fun onActivityStarted(a: Activity) = to(a, Lifecycle.State.STARTED)
        override fun onActivityResumed(a: Activity) = to(a, Lifecycle.State.RESUMED)
        override fun onActivityPaused(a: Activity) = to(a, Lifecycle.State.STARTED)
        override fun onActivityStopped(a: Activity) = to(a, Lifecycle.State.CREATED)
        override fun onActivitySaveInstanceState(a: Activity, state: Bundle) = Unit
        override fun onActivityDestroyed(a: Activity) {
            to(a, Lifecycle.State.DESTROYED)
            if (a === activity) a.application.unregisterActivityLifecycleCallbacks(this)
        }
    }
}
