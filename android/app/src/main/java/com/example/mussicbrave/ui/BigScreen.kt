package com.example.mussicbrave.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration

/** Tablets y plegables abiertos: hay sitio para las pestañas a un lado y más columnas. Un móvil tumbado no cuenta. */
@Composable
fun bigScreen(): Boolean = LocalConfiguration.current.run { isBig(screenWidthDp, screenHeightDp) }

internal fun isBig(wide: Int, high: Int) = wide >= 600 && high >= 480

/** Columnas de una cuadrícula: las del móvil ([phone]) o, con pantalla grande, las que quepan de [each] dp. */
@Composable
fun columns(phone: Int, each: Int): Int = LocalConfiguration.current.run { columnsFor(screenWidthDp, screenHeightDp, phone, each) }

internal fun columnsFor(wide: Int, high: Int, phone: Int, each: Int): Int =
    if (!isBig(wide, high)) phone else ((wide - RAIL - 40) / each).coerceAtLeast(phone)

/** Lo que ocupan las pestañas de lado. */
internal const val RAIL = 88
