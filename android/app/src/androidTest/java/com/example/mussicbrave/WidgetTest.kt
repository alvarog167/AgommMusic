package com.example.mussicbrave

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Dibuja en una imagen los widgets y los iconos de la notificación. */
@RunWith(AndroidJUnit4::class)
class WidgetTest {
    @Test
    fun widgets() {
        val i = InstrumentationRegistry.getInstrumentation(); val c = i.targetContext; val d = c.resources.displayMetrics.density
        val out = Bitmap.createBitmap((400 * d).toInt(), (560 * d).toInt(), Bitmap.Config.ARGB_8888); val canvas = Canvas(out); canvas.drawColor(0xFF30343C.toInt())
        i.runOnMainSync {
            var y = 10 * d
            for ((id, h) in listOf(R.layout.widget_player to 150, R.layout.widget_alarm to 110, R.layout.widget_quick to 130)) {
                val v = android.view.LayoutInflater.from(c).inflate(id, FrameLayout(c), false)
                val w = (380 * d).toInt(); val hh = (h * d).toInt()
                v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(hh, View.MeasureSpec.EXACTLY)); v.layout(0, 0, w, hh)
                canvas.save(); canvas.translate(10 * d, y); v.draw(canvas); canvas.restore(); y += hh + 10 * d
            }
            var x = 10 * d
            for (id in listOf(R.drawable.ic_notif_heart, R.drawable.ic_notif_heart_filled, R.drawable.ic_notif_shuffle, R.drawable.ic_notif_shuffle_on, R.drawable.ic_notif_radio, R.drawable.ic_widget_pause)) {
                val g = c.getDrawable(id)!!; val s = (44 * d).toInt(); g.setBounds(0, 0, s, s); canvas.save(); canvas.translate(x, y + 20 * d); g.draw(canvas); canvas.restore(); x += 62 * d
            }
        }
        File(c.externalCacheDir, "widgets.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
