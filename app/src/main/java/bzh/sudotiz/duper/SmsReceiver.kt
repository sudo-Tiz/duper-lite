package bzh.sudotiz.duper

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Telephony

/**
 * Receives incoming SMS. When the device is locked, the app is armed and the
 * message body exactly matches the configured keyword, it starts the alert.
 */
class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (!Prefs.armed(context)) return

        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (!keyguard.isKeyguardLocked) return

        val keyword = Prefs.keyword(context).trim()
        if (keyword.isEmpty()) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        // Concatenate multipart messages, keep the first sender.
        val body = messages.joinToString("") { it.messageBody ?: "" }.trim()
        val sender = messages.firstOrNull()?.originatingAddress

        if (!body.equals(keyword, ignoreCase = true)) return

        val service = Intent(context, AlertService::class.java)
            .putExtra(AlertService.EXTRA_SENDER, sender)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(service)
        } else {
            context.startService(service)
        }
    }
}
