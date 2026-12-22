import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.agomm.music.ui.WithScrollbar
import com.agomm.music.ui.smoothVerticalScroll

fun main(args: Array<String>) {
    val scene = ImageComposeScene(500, 400) {
        val st = rememberScrollState()
        WithScrollbar(st, Modifier.fillMaxSize().background(Color(0xFF121212))) {
            Column(Modifier.fillMaxSize().smoothVerticalScroll(st).padding(24.dp)) {
                repeat(30) { Text("Ajuste $it", color = Color.White, modifier = Modifier.fillMaxWidth().height(40.dp)) }
            }
        }
    }
    var t = 0L; repeat(5) { scene.render(t); t += 16_000_000 }
    val img = scene.render(t)
    java.io.File(args[0]).writeBytes(org.jetbrains.skia.Image.makeFromBitmap(org.jetbrains.skia.Bitmap.makeFromImage(img)).encodeToData()!!.bytes)
    scene.close()
}
