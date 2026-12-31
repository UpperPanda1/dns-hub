package org.rafee_m.dnshub.ui.motion

import android.app.Activity
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.appearance.AppearanceRepository

// Settings → Appearance → *Reduce animations* (owner, 2026-12-31). One place decides for the whole app whether something moves.

/**
 * The speed of every Compose animation in the app: 1 is normal, 0 means that each one is at its end within one frame.
 *
 * Compose looks for a [MotionDurationScale] in the **coroutine context** an animation runs in (the set of things a coroutine carries
 * along, its dispatcher for example). Normally it finds one that follows Android's own animation speed ("Remove animations" in
 * Android's accessibility settings is 0). This one does that too, and stops everything when the app's setting is on.
 *
 * The values are Compose states: an endless animation that stands still waits for the scale to change, and then goes on.
 */
internal class AppMotionScale : MotionDurationScale {
    /** The app's own setting. */
    var reduced by mutableStateOf(false)

    /** Android's `ANIMATOR_DURATION_SCALE`. */
    var system by mutableFloatStateOf(1f)

    override val scaleFactor: Float get() = if (reduced) 0f else system
}

/**
 * Whether anything may move here. Only for code that draws frame after frame by itself (`withFrameNanos`): that asks no scale, so it
 * has to look. Everything built on Compose's animations stops without it.
 */
internal val CoroutineContext.allowsMotion: Boolean get() = this[MotionDurationScale]?.scaleFactor != 0f

/** The app's *Reduce animations*, for the few things that aren't Compose animations. Provided by `AdnsTheme`. */
val LocalReduceAnimations = staticCompositionLocalOf { false }

/**
 * `setContent` for the app's activities, with the app's [AppMotionScale].
 *
 * Everything on screen is kept up to date by one **recomposer** per window, and all animations below run in its coroutine context;
 * dialogs, sheets and menus take theirs from the screen that opened them. So it is enough to make the window's recomposer ourselves,
 * the same way Compose would, but with our scale in it.
 * https://developer.android.com/reference/kotlin/androidx/compose/ui/MotionDurationScale
 */
fun ComponentActivity.setAppContent(content: @Composable () -> Unit) {
    val motion = AppMotionScale()
    val preferences = AppearanceRepository.getInstance(applicationContext).state
    // Before the first frame, so that nothing moves while the app opens.
    motion.reduced = preferences.value.reduceAnimations
    followAndroidsSpeed(motion)
    lifecycleScope.launch {
        preferences.collect {
            motion.reduced = it.reduceAnimations
            allowActivityTransitions(!it.reduceAnimations)
        }
    }
    setContent(parent = window.decorView.createLifecycleAwareWindowRecomposer(motion, lifecycle), content = content)
}

/** Compose's own scale watches Android's setting; ours takes its place, so it has to do that too. */
private fun ComponentActivity.followAndroidsSpeed(motion: AppMotionScale) {
    fun read() {
        motion.system = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }
    read()
    val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = read()
    }
    lifecycle.addObserver(object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) {
            read()
            contentResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        }

        override fun onStop(owner: LifecycleOwner) = contentResolver.unregisterContentObserver(observer)
    })
}

/**
 * Android's own movement when an activity (a sign-in) opens over another one and closes again. Before Android 14 an activity can't say
 * this beforehand, so there it stays.
 * https://developer.android.com/reference/android/app/Activity#overrideActivityTransition(int,%20int,%20int)
 */
private fun Activity.allowActivityTransitions(allowed: Boolean) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
    for (type in listOf(Activity.OVERRIDE_TRANSITION_OPEN, Activity.OVERRIDE_TRANSITION_CLOSE)) {
        if (allowed) clearOverrideActivityTransition(type) else overrideActivityTransition(type, 0, 0)
    }
}

/** Inside a dialog: with *Reduce animations* its window appears and goes without Android's fading and growing. */
@Composable
internal fun StillDialogWindow() {
    if (!LocalReduceAnimations.current) return
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    SideEffect { window?.setWindowAnimations(R.style.NoWindowAnimation) }
}
