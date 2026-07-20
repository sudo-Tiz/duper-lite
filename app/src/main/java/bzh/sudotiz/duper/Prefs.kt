package bzh.sudotiz.duper

import android.content.Context
import android.net.Uri

/** Plaintext settings storage (KISS: SharedPreferences). */
object Prefs {
    private const val FILE = "duper"
    private const val KEY_KEYWORD = "keyword"
    private const val KEY_FLASH = "flash"
    private const val KEY_RING = "ring"
    private const val KEY_VIBRATE = "vibrate"
    private const val KEY_RINGTONE = "ringtone"

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun keyword(ctx: Context): String =
        prefs(ctx).getString(KEY_KEYWORD, "duper") ?: "duper"

    fun setKeyword(ctx: Context, value: String) =
        prefs(ctx).edit().putString(KEY_KEYWORD, value).apply()

    fun flash(ctx: Context) = prefs(ctx).getBoolean(KEY_FLASH, true)
    fun ring(ctx: Context) = prefs(ctx).getBoolean(KEY_RING, true)
    fun vibrate(ctx: Context) = prefs(ctx).getBoolean(KEY_VIBRATE, true)

    fun setFlash(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean(KEY_FLASH, v).apply()
    fun setRing(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean(KEY_RING, v).apply()
    fun setVibrate(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean(KEY_VIBRATE, v).apply()

    /** Chosen ringtone, or null to fall back to the default alarm sound. */
    fun ringtone(ctx: Context): Uri? =
        prefs(ctx).getString(KEY_RINGTONE, null)?.let { Uri.parse(it) }

    fun setRingtone(ctx: Context, uri: Uri?) =
        prefs(ctx).edit().putString(KEY_RINGTONE, uri?.toString()).apply()

    /** At least one alert effect is enabled. */
    fun armed(ctx: Context) = flash(ctx) || ring(ctx) || vibrate(ctx)
}
