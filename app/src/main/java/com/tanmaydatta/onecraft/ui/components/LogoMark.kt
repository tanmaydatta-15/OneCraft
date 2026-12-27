package com.tanmaydatta.onecraft.ui.components

import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.PathParser

/**
 * The OneCraft 5-bar audio waveform mark as closed capsule path data in the launcher icon's
 * 108 by 108 space, matching res/drawable/ic_onecraft_logo.xml and
 * res/drawable/ic_launcher_foreground.xml as a single source of truth.
 */
internal const val MARK_VIEWPORT = 108f

internal val MARK_PATH_DATA: String =
    "M26.5,48 A3.5,3.5 0 0,1 33.5,48 L33.5,60 A3.5,3.5 0 0,1 26.5,60 Z " +
        "M38.5,39 A3.5,3.5 0 0,1 45.5,39 L45.5,69 A3.5,3.5 0 0,1 38.5,69 Z " +
        "M50.5,28 A3.5,3.5 0 0,1 57.5,28 L57.5,80 A3.5,3.5 0 0,1 50.5,80 Z " +
        "M62.5,39 A3.5,3.5 0 0,1 69.5,39 L69.5,69 A3.5,3.5 0 0,1 62.5,69 Z " +
        "M74.5,48 A3.5,3.5 0 0,1 81.5,48 L81.5,60 A3.5,3.5 0 0,1 74.5,60 Z"

/** The mark as a [Path] in [MARK_VIEWPORT] units. */
internal fun markPath(): Path = PathParser().parsePathString(MARK_PATH_DATA).toPath()
