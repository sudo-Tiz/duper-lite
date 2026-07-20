package bzh.sudotiz.duper

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var currentRingtone: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val keyword = findViewById<EditText>(R.id.keyword)
        val ring = findViewById<Switch>(R.id.toggle_ring)
        val flash = findViewById<Switch>(R.id.toggle_flash)
        val vibrate = findViewById<Switch>(R.id.toggle_vibrate)
        val chooseRingtone = findViewById<Button>(R.id.choose_ringtone)
        currentRingtone = findViewById(R.id.current_ringtone)

        keyword.setText(Prefs.keyword(this))
        ring.isChecked = Prefs.ring(this)
        flash.isChecked = Prefs.flash(this)
        vibrate.isChecked = Prefs.vibrate(this)
        updateRingtoneLabel()

        keyword.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                Prefs.setKeyword(this@MainActivity, s?.toString() ?: "")
            }
        })

        ring.setOnCheckedChangeListener { _, v -> Prefs.setRing(this, v) }
        flash.setOnCheckedChangeListener { _, v -> Prefs.setFlash(this, v) }
        vibrate.setOnCheckedChangeListener { _, v -> Prefs.setVibrate(this, v) }
        chooseRingtone.setOnClickListener { pickRingtone() }

        requestNeededPermissions()
    }

    private fun pickRingtone() {
        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            putExtra(
                RingtoneManager.EXTRA_RINGTONE_TITLE,
                getString(R.string.ringtone_picker_title)
            )
            putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Prefs.ringtone(this@MainActivity))
        }
        startActivityForResult(intent, REQ_RINGTONE)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_RINGTONE && resultCode == RESULT_OK) {
            val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                data?.getParcelableExtra(
                    RingtoneManager.EXTRA_RINGTONE_PICKED_URI,
                    Uri::class.java
                )
            } else {
                data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            Prefs.setRingtone(this, uri)
            updateRingtoneLabel()
        }
    }

    /** Shows the title of the currently selected ringtone, or the default one. */
    private fun updateRingtoneLabel() {
        val uri = Prefs.ringtone(this)
        val title = uri?.let { RingtoneManager.getRingtone(this, it)?.getTitle(this) }
            ?: getString(R.string.ringtone_default)
        currentRingtone.text = getString(R.string.ringtone_current, title)
    }

    private fun requestNeededPermissions() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val needed = mutableListOf<String>()
        if (checkSelfPermission(Manifest.permission.RECEIVE_SMS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.RECEIVE_SMS
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.POST_NOTIFICATIONS
        }
        if (needed.isNotEmpty()) {
            requestPermissions(needed.toTypedArray(), 1)
        }
    }

    companion object {
        private const val REQ_RINGTONE = 2
    }
}
