package com.example.mussicbrave.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.Hidden
import com.example.mussicbrave.Song
import com.example.mussicbrave.Tasted
import com.example.mussicbrave.Tasting
import com.example.mussicbrave.recommend.Taste
import com.example.mussicbrave.recommend.TasteEngine
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.components.rememberDominantColor
import com.example.mussicbrave.ui.theme.SpotifyGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** «Descubre deslizando», a pantalla completa. [covered]: hay algo encima (elegir playlist), así que se espera. */
@Composable
fun TastingScreen(library: LibraryState, covered: Boolean, onLike: (Song) -> Unit, onAdd: (Song) -> Unit, onWhole: (Song) -> Unit, onNotify: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    BackHandler(onBack = onClose)
    var paused by remember { mutableStateOf(false) }
    val held = remember { arrayOfNulls<StorySound>(1) }
    val story = rememberYearSound(emptyMap()) { p -> paused = p; held[0]?.sound?.pause(p) }
    held[0] = story
    Box(Modifier.fillMaxSize().background(Color(0xFF0B0B0B)).clickable(remember { MutableInteractionSource() }, null) {}) {
        if (story == null) {
            Text(tr("En un Jam o en otro altavoz esto no se puede: se oiría allí"), color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(40.dp).clickable(onClick = onClose))
            return@Box
        }
        val t = remember { Tasting(Tasted(File(context.filesDir, "tasted.txt")), { library.isLiked(it.id) }, Taste::trackKey) { liked, turn -> TasteEngine.fresh(context, library.db, liked, turn) } }
        var ready by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            // Para empezar ya: lo que la portada tenga preparado y aún no conozcas
            t.add(withContext(Dispatchers.IO) {
                val home = TasteEngine.loadCached(context)?.withoutHidden(); val taste = TasteEngine.taste(context, library.db)
                (home?.discoverWeekly.orEmpty() + home?.forYou.orEmpty()).filter { !taste.known(it) }.shuffled().take(12)
            })
            ready = true
        }
        if (!ready) return@Box
        var was by remember { mutableStateOf(false) }
        LaunchedEffect(covered) { if (covered || was) { was = covered; paused = covered; story.sound.pause(covered) } }
        TastingStage(
            t, { com.example.mussicbrave.playback.NoSignal.online(context) }, rememberPagerState { t.songs.size }, story.sound, paused, { p -> paused = p; story.sound.pause(p) }, SpotifyGreen,
            { s, m -> Artwork(com.example.mussicbrave.ui.components.hiResThumbnail(s.thumbnailUrl), m, RectangleShape, s.thumbnailUrl) }, { rememberDominantColor(it.thumbnailUrl) },
            TastingActs({ library.isLiked(it.id) }, onLike, onAdd, { story.keepQuiet(); onWhole(it) }, { Hidden.hide(it); onNotify(tr("Vale, no te recomendaremos «{0}»", it.title)) }, onClose),
            Modifier.fillMaxSize(), Modifier.statusBarsPadding().navigationBarsPadding()
        )
    }
}
