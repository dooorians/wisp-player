package com.ikko.aura.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * Where a picture is missing, or still on its way: a veil of light over the page, so that the place has the page's colour. It was one fixed charcoal
 * for every page, the only grey left in the app.
 */
internal val NoPicture = Color.White.copy(alpha = 0.10f)

/** The same, opaque: for what stands over something else (covers one over the other, a window over the page). */
@Composable
@ReadOnlyComposable
internal fun liftedPageColour(): Color = lerp(LocalEctoPalette.current.mesh[2], Color.White, 0.10f)
