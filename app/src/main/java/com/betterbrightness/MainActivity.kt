package com.betterbrightness

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import kotlin.math.roundToInt

/** One screen: an on/off switch and a slider for each kind of light. */
class MainActivity : Activity(), SensorEventListener {

    private lateinit var store: CurveStore
    private lateinit var toggle: Switch
    private lateinit var allow: Button
    private lateinit var lightNow: TextView
    private lateinit var rows: List<Pair<TextView, SeekBar>>
    private val storeListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = CurveStore(this)
        actionBar?.hide()
        setContentView(buildLayout())
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
    }

    override fun onResume() {
        super.onResume()
        store.addListener(storeListener)
        val sensors = getSystemService(SensorManager::class.java)
        sensors.getDefaultSensor(Sensor.TYPE_LIGHT)?.let {
            sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
        if (store.enabled && Settings.System.canWrite(this)) BrightnessService.start(this)
        refresh()
    }

    override fun onPause() {
        getSystemService(SensorManager::class.java).unregisterListener(this)
        store.removeListener(storeListener)
        super.onPause()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onSensorChanged(event: SensorEvent) {
        lightNow.text = "Light now: ${event.values[0].roundToInt()} lux"
    }

    private fun refresh() {
        val allowed = Settings.System.canWrite(this)
        allow.visibility = if (allowed) View.GONE else View.VISIBLE
        toggle.isEnabled = allowed
        toggle.isChecked = store.enabled && allowed
        store.curve.levels.zip(rows).forEachIndexed { i, (level, row) ->
            val (label, bar) = row
            label.text = "${LABELS[i]}: ${level.roundToInt()}%"
            if (bar.progress != level.roundToInt()) bar.progress = level.roundToInt()
        }
    }

    private fun turnService(on: Boolean) {
        if (on == store.enabled) return
        store.enabled = on
        if (on) BrightnessService.start(this) else BrightnessService.stop(this)
    }

    private fun buildLayout(): View {
        val pad = dp(24)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        column.addView(text(getString(R.string.app_name), 28f))
        lightNow = text("Light now: waiting", 16f).also(column::addView)
        allow = Button(this).apply {
            text = "Allow changing brightness"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
            }
        }.also(column::addView)
        toggle = Switch(this).apply {
            text = "On"
            textSize = 22f
            setPadding(0, dp(16), 0, dp(16))
            setOnCheckedChangeListener { button, on -> if (button.isEnabled) turnService(on) }
        }.also(column::addView)
        rows = LABELS.indices.map { i ->
            val label = text(LABELS[i], 18f).also(column::addView)
            label to levelBar(i).also(column::addView)
        }
        column.addView(text("Tip: move the normal brightness slider any time. The app learns from it.", 16f))
        return ScrollView(this).apply {
            addView(column)
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
    }

    private fun levelBar(index: Int) = SeekBar(this).apply {
        min = BrightnessCurve.MIN_LEVEL.toInt()
        max = BrightnessCurve.MAX_LEVEL.toInt()
        contentDescription = LABELS[index]
        setPadding(dp(16), dp(12), dp(16), dp(12))
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) store.curve = store.curve.withLevel(index, progress.toFloat())
            }

            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
    }

    private fun text(value: String, size: Float) = TextView(this).apply {
        text = value
        textSize = size
        setPadding(0, dp(12), 0, 0)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private companion object {
        val LABELS = listOf("Dark room", "Dim room", "Indoors", "Bright light")
    }
}
