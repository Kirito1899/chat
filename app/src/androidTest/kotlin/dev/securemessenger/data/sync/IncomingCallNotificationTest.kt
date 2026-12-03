package dev.securemessenger.data.sync

import android.app.Notification
import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class IncomingCallNotificationTest {
    @Test
    fun incoming_call_is_high_priority_full_screen_actionable_and_private() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val notification = MessageNotifier.incomingCallNotification(context)

        assertNotNull(notification.fullScreenIntent)
        assertEquals(Notification.CATEGORY_CALL, notification.category)
        assertEquals(Notification.VISIBILITY_PUBLIC, notification.visibility)
        assertTrue(notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals(listOf("Отклонить", "Принять"), notification.actions.map { it.title.toString() })
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            assertEquals("protected_incoming_calls", notification.channelId)
        }
        val title = notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        val text = notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        assertTrue("sender" !in title && "sender" !in text)
    }
}
