package bzh.sudotiz.duper

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Foreground service that runs the alert: forced ring on the alarm stream
 * (bypasses Do Not Disturb), blinking camera flash and vibration. It stops
 * after [TIMEOUT_MS] or as soon as the user unlocks the device.
 */
class AlertService : Service() {

    companion object {
        const val EXTRA_SENDER = "sender"
        private const val TIMEOUT_MS = 60_000L
        private const val FLASH_INTERVAL_MS = 350L
        private const val CHANNEL_ID = "duper_alert"
        private const val NOTIF_ID = 1
    }

    private val handler = Handler(Looper.getMainLooper())
    private var wakeLock: PowerManager.WakeLock? = null

    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null

    private var cameraManager: CameraManager? = null
    private var flashCameraId: String? = null
    private var flashOn = false

    private var previousAlarmVolume = -1
    private var running = false

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_PRESENT) stopSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (running) return START_NOT_STICKY
        running = true

        val sender = intent?.getStringExtra(EXTRA_SENDER)
        startForegroundNotification(sender)

        acquireWakeLock()
        // ACTION_USER_PRESENT is a system broadcast, so the receiver must be exported.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(
                unlockReceiver,
                IntentFilter(Intent.ACTION_USER_PRESENT),
                Context.RECEIVER_EXPORTED
            )
        } else {
            registerReceiver(unlockReceiver, IntentFilter(Intent.ACTION_USER_PRESENT))
        }

        if (Prefs.ring(this)) startRinging()
        if (Prefs.vibrate(this)) startVibration()
        if (Prefs.flash(this)) startFlashing()

        handler.postDelayed({ stopSelf() }, TIMEOUT_MS)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        stopRinging()
        stopVibration()
        stopFlashing()
        runCatching { unregisterReceiver(unlockReceiver) }
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        super.onDestroy()
    }

    // --- Notification ---

    private fun startForegroundNotification(sender: String?) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.channel_name),
                NotificationManager.IMPORTANCE_HIGH
            )
            nm.createNotificationChannel(channel)
        }

        val text = if (sender.isNullOrBlank()) {
            getString(R.string.alert_text_unknown)
        } else {
            getString(R.string.alert_text_from, sender)
        }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notification = builder
            .setContentTitle(getString(R.string.alert_title))
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    // --- Ring ---

    private fun startRinging() {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        previousAlarmVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
        am.setStreamVolume(
            AudioManager.STREAM_ALARM,
            am.getStreamMaxVolume(AudioManager.STREAM_ALARM),
            0
        )

        val uri: Uri = Prefs.ringtone(this)
            ?: RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)

        player = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            setDataSource(this@AlertService, uri)
            isLooping = true
            prepare()
            start()
        }
    }

    private fun stopRinging() {
        player?.runCatching { stop() }
        player?.release()
        player = null
        if (previousAlarmVolume >= 0) {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.setStreamVolume(AudioManager.STREAM_ALARM, previousAlarmVolume, 0)
            previousAlarmVolume = -1
        }
    }

    // --- Vibration ---

    @Suppress("DEPRECATION")
    private fun vibratorService(): Vibrator {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator
        } else {
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
    }

    @Suppress("DEPRECATION")
    private fun startVibration() {
        val v = vibratorService()
        vibrator = v
        // USAGE_ALARM keeps the vibration alive in the background / with the screen
        // off and lets it bypass Do Not Disturb, just like the alarm sound.
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val pattern = longArrayOf(0, 600, 400)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            v.vibrate(VibrationEffect.createWaveform(pattern, 0), attrs)
        } else {
            v.vibrate(pattern, 0, attrs)
        }
    }

    private fun stopVibration() {
        vibrator?.cancel()
        vibrator = null
    }

    // --- Flash ---

    private fun startFlashing() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.firstOrNull { camId ->
            cm.getCameraCharacteristics(camId)
                .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return
        cameraManager = cm
        flashCameraId = id
        handler.post(flashRunnable)
    }

    private val flashRunnable = object : Runnable {
        override fun run() {
            val cm = cameraManager ?: return
            val id = flashCameraId ?: return
            flashOn = !flashOn
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                runCatching { cm.setTorchMode(id, flashOn) }
            }
            handler.postDelayed(this, FLASH_INTERVAL_MS)
        }
    }

    private fun stopFlashing() {
        handler.removeCallbacks(flashRunnable)
        val cm = cameraManager ?: return
        val id = flashCameraId ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching { cm.setTorchMode(id, false) }
        }
        cameraManager = null
        flashCameraId = null
    }

    // --- Wake lock ---

    private fun acquireWakeLock() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "duper:alert").apply {
            setReferenceCounted(false)
            acquire(TIMEOUT_MS)
        }
    }
}
