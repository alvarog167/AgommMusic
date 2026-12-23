import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.agomm.music.ui.QrView
import java.io.File

/** El QR tal y como se ve, en un PNG: QrLookKt <carpeta> <texto>... */
fun main(args: Array<String>) {
    args.drop(1).forEachIndexed { i, t ->
        val scene = ImageComposeScene(600, 600, Density(2f)) {
            Box(Modifier.fillMaxSize().background(Color(0xFF121212)), contentAlignment = Alignment.Center) { QrView(t, painterResource("icon.png"), 260.dp) }
        }
        val img = scene.render(1_000_000_000)
        File(args[0], "qr$i.png").writeBytes(img.encodeToData()!!.bytes)
        scene.close()
    }
    System.exit(0)
}
