package com.mknlabs.expensetracker.notifications

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/**
 * In-app surface for notifications that also post to the system tray.
 *
 * When the app is in the foreground, the [show*] methods in [NotificationHelper]
 * emit an [Event] here and skip the system notification, so the user sees the
 * alert once inside the app instead of twice (once in-app, once in the tray).
 * When the app is in the background, the system notification is posted as usual
 * because the in-app surface cannot show.
 */
object InAppNotificationBus {

    data class Event(
        val title: String,
        val message: String,
        val type: String,
    )

    /**
     * Beat between the system notification and the in-app card, so the card
     * lands after the push instead of on top of it.
     */
    const val IN_APP_DELAY_MS = 1_500L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _events = MutableSharedFlow<Event>(extraBufferCapacity = 16)

    val events: SharedFlow<Event> = _events.asSharedFlow()

    /** Shows the event in-app after [IN_APP_DELAY_MS], and only if the app is still visible. */
    fun emit(event: Event) {
        scope.launch {
            delay(IN_APP_DELAY_MS)
            if (isAppInForeground()) _events.tryEmit(event)
        }
    }

    /** True when the app process is at least STARTED (i.e. visible to the user). */
    fun isAppInForeground(): Boolean =
        ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
}