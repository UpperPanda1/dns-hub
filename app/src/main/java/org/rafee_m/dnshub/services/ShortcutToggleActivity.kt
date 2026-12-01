package org.rafee_m.dnshub.services

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import org.rafee_m.dnshub.MainActivity

/**
 * The target of the launcher shortcut "Enable/Disable blocker" (built in `DnsRepository.updateShortcuts`).
 *
 * **Why a separate activity.** ADNS let the launcher activity `MainActivity` toggle Private DNS when it received the
 * action `…TOGGLE_ACTION`. `MainActivity` must be *exported* (the launcher starts it), and an exported activity can be
 * started by **any** app with any action, so any app could switch the user's Private DNS. It also toggled a second
 * time when Android recreated the activity (rotation), because a recreated activity gets the same `Intent` again.
 * This activity is **not exported** (`android:exported="false"`): only our own app, and shortcuts we publish, can start
 * it. That works because the system starts a shortcut's intent *as the app that published it*: "a shortcut can launch an
 * unexported activity within the publisher app" [live 2026-12-01,
 * https://developer.android.com/reference/android/content/pm/ShortcutInfo.Builder#setIntent(android.content.Intent)].
 *
 * **What it does.** No UI (theme `Theme.NoDisplay`, which requires calling [finish] before `onResume` ends): it hands
 * the toggle to [ToggleReceiver], the same non-exported receiver the notification's button uses, opens the app as
 * ADNS's shortcut did (so the user sees the new state), and finishes at once. The receiver runs the toggle with
 * `goAsync()`, which keeps the process alive until the write is done; this activity can't do the work itself because
 * finishing it would cancel its coroutines. No service, no polling, no wakelock: the only cost is one short broadcast.
 */
class ShortcutToggleActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (shouldToggleFromShortcut(intent?.action, restoredFromState = savedInstanceState != null)) {
            // Explicit intent (class named): delivered only to our own receiver, never to another app.
            sendBroadcast(
                Intent(this, ToggleReceiver::class.java).setAction(ToggleReceiver.ACTION_TOGGLE_DNS),
            )
            // A plain launch: MainActivity reads Private DNS through a content observer, so it shows the new state as
            // soon as the receiver has written it. It no longer reacts to any toggle action itself.
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            )
        }
        finish()
    }

    companion object {
        /** The shortcut's action. Only this non-exported activity reacts to it. */
        const val ACTION_TOGGLE = "org.rafee_m.dnshub.action.SHORTCUT_TOGGLE_DNS"
    }
}

/**
 * True only for the shortcut's own action on a **fresh** start. `restoredFromState` is true when Android recreates the
 * activity with its saved state; the same `Intent` arrives again then, and toggling twice would undo the user's tap.
 */
internal fun shouldToggleFromShortcut(action: String?, restoredFromState: Boolean): Boolean =
    action == ShortcutToggleActivity.ACTION_TOGGLE && !restoredFromState
