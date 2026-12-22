package com.example.mussicbrave.ui.components

import androidx.compose.ui.graphics.vector.ImageVector

/** Los iconos de [Ico] con el nombre de lo que significan en la app. */
object AppIcons {
    val Shuffle: ImageVector get() = Ico.Shuffle
    val Repeat: ImageVector get() = Ico.Repeat
    val RepeatOne: ImageVector get() = Ico.RepeatOne
    val Download: ImageVector get() = Ico.Download
    /** Descargada: círculo con flecha; píntalo del color de la app. */
    val Downloaded: ImageVector get() = Ico.DownloadForOffline
    val AddCircle: ImageVector get() = Ico.LibraryAdd
    val Added: ImageVector get() = Ico.LibraryAddCheck
    val Library: ImageVector get() = Ico.QueueMusic
    val LibraryFilled: ImageVector get() = Ico.QueueMusicFilled
    val Home: ImageVector get() = Ico.Home
    val HomeFilled: ImageVector get() = Ico.HomeFilled
    val Search: ImageVector get() = Ico.Search
    val SearchFilled: ImageVector get() = Ico.SearchFilled
}
