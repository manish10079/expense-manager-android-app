package com.mknlabs.expensetracker.notifications

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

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

    private val _events = MutableSharedFlow<Event>(extraBufferCapacity = 16)

    val events: SharedFlow<Event> = _events.asSharedFlow()

    fun emit(event: Event) {
        _events.tryEmit(event)
    }

    /** True when the app process is at least STARTED (i.e. visible to the user). */
    fun isAppInForeground(): Boolean =
        ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
}