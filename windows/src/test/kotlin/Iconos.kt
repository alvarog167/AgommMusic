import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.graphics.vector.ImageVector
import com.agomm.music.ui.Ico
import java.io.File

/** Dibuja todos los iconos en una imagen, sin ventana. IconosKt salida.png */
@OptIn(ExperimentalLayoutApi::class)
fun main(args: Array<String>) {
    val all = Ico::class.java.methods.filter { it.returnType == ImageVector::class.java }.sortedBy { it.name }.map { it.name.removePrefix("get") to it.invoke(Ico) as ImageVector }
    val scene = ImageComposeScene(1500, 1150, Density(1.5f)) {
        FlowRow(Modifier.fillMaxSize().background(Color(0xFF14161C)).padding(10.dp), maxItemsInEachRow = 13) {
            all.forEach { (n, v) -> Column(Modifier.width(75.dp).padding(vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) { Icon(v, null, tint = Color.White, modifier = Modifier.size(38.dp)); Text(n.take(13), color = Color.Gray, fontSize = 8.sp) } }
        }
    }
    File(args[0]).writeBytes(scene.render().encodeToData()!!.bytes); println("${all.size} iconos"); Runtime.getRuntime().halt(0)
}
