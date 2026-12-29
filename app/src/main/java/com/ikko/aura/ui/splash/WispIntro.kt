// Animation d'ouverture de Wisp — pilote directement la SplashScreenView système (Android 12+)
//
// Pourquoi animer directement `SplashScreenViewProvider.view` / `iconView` ?
//   - Aucun relais vers une deuxième icône Compose : c'est exactement la même vue et les
//     mêmes pixels du premier instant jusqu'à la disparition (0,0 px de décalage sur tout appareil).
//   - Si le chargement dépasse 900 ms, l'icône respire à peine (1,5 %).
//   - Dès que StartupGate est prêt : l'icône s'avance (-> 1,10) en s'effaçant,
//     le fond bleu nuit disparaît et l'app glisse doucement vers l'utilisateur (0,95 -> 1).
//
// Ressorts à amortissement critique (dampingRatio = 1), l'équivalent des
// ressorts par défaut d'iOS : mouvement naturel, pas de dépassement.

package com.ikko.aura.ui.splash

import android.content.Context
import android.provider.Settings
import android.view.ViewGroup
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreenViewProvider
import com.ikko.aura.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val SplashNavy = Color(0xFF0A0A18) // même couleur que windowSplashScreenBackground

// Ressorts critiques. raideur = (2π / réponse)², pour une masse de 1
private const val EXIT_STIFFNESS = 224f  // réponse ≈ 0,42 s
private const val BREATH_AFTER_MS = 900L // la respiration ne démarre que si l'attente dure
private const val BREATH_HALF_MS = 1400  // une inspiration ou une expiration
private const val MIN_HOLD_MS = 250L

private fun lerp(a: Float, b: Float, p: Float) = a + (b - a) * p

/**
 * État de l'animation d'ouverture partagé entre la [SplashScreenViewProvider] système
 * et le conteneur Compose [WispLaunchScale].
 */
@Stable
class WispSplashController(expectSystemSplash: Boolean = true) {
    /**
     * Bouclier anti-flash sur la toute première frame Compose (ouverture à chaud après fermeture
     * dans le gestionnaire de tâches) : sur Android 12+, SurfaceFlinger peut afficher 1 frame de
     * DecorView entre StartingWindow et l'attachement de SplashScreenView — sans ce bouclier,
     * le fond Aurora gris neutre clignotait pendant 1 frame.
     */
    var preHandoffShield by mutableStateOf(expectSystemSplash)
        internal set
    var active by mutableStateOf(false)
        private set
    var exitProgress by mutableFloatStateOf(0f)
        private set

    fun start(
        context: Context,
        scope: CoroutineScope,
        provider: SplashScreenViewProvider,
        isReady: () -> Boolean,
        onReadyReleased: () -> Unit,
    ) {
        val root = provider.view
        val icon = runCatching { provider.iconView }.getOrNull()
        root.isClickable = true
        root.isFocusable = true
        (root as? ViewGroup)?.clipChildren = false
        val bg = root.background?.mutate()
        preHandoffShield = false
        active = true
        exitProgress = 0f

        scope.launch(androidx.compose.ui.platform.AndroidUiDispatcher.Main) {
            try {
                val startedAt = System.currentTimeMillis()
                val animScale = Settings.Global.getFloat(
                    context.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f,
                )
                if (animScale == 0f) {
                    while (!isReady()) delay(32L)
                    onReadyReleased()
                    return@launch
                }

                val breath = Animatable(0f)
                val exit = Animatable(0f)

                fun applyVisuals() {
                    val x = exit.value.coerceIn(0f, 1f)
                    exitProgress = x
                    if (bg != null) {
                        bg.alpha = ((1f - x) * 255f).roundToInt().coerceIn(0, 255)
                    } else {
                        root.alpha = 1f - x
                    }
                    if (icon != null) {
                        val s = lerp(1f, 1.10f, x) * (1f + 0.015f * breath.value)
                        icon.scaleX = s
                        icon.scaleY = s
                        icon.alpha = 1f - (x * 1.5f).coerceAtMost(1f)
                    }
                }

                val breathing = launch {
                    delay(BREATH_AFTER_MS)
                    while (true) {
                        breath.animateTo(1f, tween(BREATH_HALF_MS, easing = FastOutSlowInEasing)) { applyVisuals() }
                        breath.animateTo(0f, tween(BREATH_HALF_MS, easing = FastOutSlowInEasing)) { applyVisuals() }
                    }
                }

                while (!isReady()) delay(32L)
                onReadyReleased()

                val elapsed = System.currentTimeMillis() - startedAt
                if (elapsed < MIN_HOLD_MS) delay(MIN_HOLD_MS - elapsed)

                breathing.cancel()
                launch {
                    breath.animateTo(0f, spring(dampingRatio = 1f, stiffness = EXIT_STIFFNESS)) { applyVisuals() }
                }
                exit.animateTo(1f, spring(dampingRatio = 1f, stiffness = EXIT_STIFFNESS)) { applyVisuals() }
            } finally {
                onReadyReleased()
                preHandoffShield = false
                active = false
                exitProgress = 1f
                runCatching { provider.remove() }
            }
        }
    }
}

/**
 * Fait glisser légèrement l'interface vers l'utilisateur (`0,95 -> 1`) pendant la disparition
 * de la [SplashScreenViewProvider] système, sans laisser aucune couche `graphicsLayer` une fois terminée.
 */
@Composable
fun WispLaunchScale(
    controller: WispSplashController,
    content: @Composable () -> Unit,
) {
    // Si Android ne déclenche pas de splash (ex. lancement sans StartingWindow), libère le bouclier rapidement.
    LaunchedEffect(controller) {
        if (controller.preHandoffShield) {
            delay(200L)
            controller.preHandoffShield = false
        }
    }
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .then(
                    if (!controller.active) Modifier
                    else Modifier.graphicsLayer {
                        val s = lerp(0.95f, 1f, controller.exitProgress)
                        scaleX = s
                        scaleY = s
                    },
                ),
        ) {
            content()
        }
        if (controller.preHandoffShield) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(SplashNavy),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.wisp_icon_round),
                    contentDescription = null,
                    modifier = Modifier.size(154.dp),
                )
            }
        }
    }
}
