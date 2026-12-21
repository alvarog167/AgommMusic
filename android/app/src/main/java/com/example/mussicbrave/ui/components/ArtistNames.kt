package com.example.mussicbrave.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import com.example.mussicbrave.splitArtists

/**
 * Nombres de los artistas de una canción; cada uno es un enlace a su perfil.
 * "Duki, Myke Towers": tocar «Myke Towers» abre Myke Towers.
 */
@Composable
fun ArtistNames(
    artist: String,
    color: Color,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    onArtist: (String) -> Unit
) {
    val names = remember(artist) { splitArtists(artist) }
    val text = buildAnnotatedString {
        names.forEachIndexed { i, name ->
            if (i > 0) append(", ")
            pushLink(
                LinkAnnotation.Clickable(
                    tag = name,
                    styles = TextLinkStyles(pressedStyle = SpanStyle(color = Color.White)),
                    linkInteractionListener = { onArtist(name) }
                )
            )
            append(name)
            pop()
        }
    }
    Text(text, color = color, fontSize = fontSize, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
}
