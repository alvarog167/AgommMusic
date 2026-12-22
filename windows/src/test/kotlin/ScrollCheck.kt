import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.dp
import com.agomm.music.ui.ArtistLink
import com.agomm.music.ui.smoothWheel

/** ¿Se puede hacer scroll con la rueda encima de los nombres de artista? */
@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    for (links in listOf(false, true)) {
        val state = LazyListState()
        val scene = ImageComposeScene(400, 600) {
            LazyColumn(Modifier.smoothWheel(state), state = state) {
                items(100) { i ->
                    if (links) ArtistLink("Artista $i, Otro $i") else Text("Artista $i, Otro $i", Modifier.fillMaxWidth().height(40.dp))
                }
            }
        }
        var t = 0L
        repeat(3) { scene.render(t); t += 16_000_000 }
        scene.sendPointerEvent(PointerEventType.Move, Offset(20f, 100f))
        repeat(5) {
            scene.sendPointerEvent(PointerEventType.Scroll, Offset(20f, 100f), scrollDelta = Offset(0f, 3f))
            repeat(20) { scene.render(t); t += 16_000_000 }
        }
        println((if (links) "con enlaces" else "texto normal") + ": primera fila visible = " + state.firstVisibleItemIndex + ", desplazamiento = " + state.firstVisibleItemScrollOffset)
        scene.close()
    }
}
