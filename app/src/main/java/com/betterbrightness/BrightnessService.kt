package com.betterbrightness

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.provider.Settings.System.SCREEN_BRIGHTNESS
import android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE
import android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
import android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
import android.util.Log
import kotlin.math.abs

/** Watches the light sensor while the screen is on and sets the brightness. Runs on the main thread. */
class BrightnessService : Service(), SensorEventListener {

    private enum class Mode(val text: String) {
        ACTIVE("Adjusting your screen"),
        SUNLIGHT("Bright light: Android is in charge"),
        PAUSED("Paused: Android's Adaptive brightness is on"),
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var store: CurveStore
    private lateinit var sensors: SensorManager
    private var filter = LightFilter()
    private var mode = Mode.ACTIVE
    private var listening = false
    private var lastWritten = -1
    private var lastWriteMs = 0L

    private val recheck = Runnable { updateFilter(filter.evaluate(SystemClock.elapsedRealtime())) }
    private val reapply = Runnable { applyBrightness(force = true) }
    private val learn = Runnable { learnFromSlider() }
    private val curveListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> applyBrightness() }

    private val settingsObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            onModeMaybeChanged()
            if (uri?.lastPathSegment == SCREEN_BRIGHTNESS) {
                handler.removeCallbacks(learn)
                handler.postDelayed(learn, LEARN_DELAY_MS)
            }
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_ON) startListening() else stopListening()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        store = CurveStore(this)
        sensors = getSystemService(SensorManager::class.java)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Running", NotificationManager.IMPORTANCE_LOW)
        )
        startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        if (!Settings.System.canWrite(this)) {
            Log.w(TAG, "Missing permission to change settings, stopping")
            stopSelf()
            return
        }
        setAndroidAuto(false)
        val resolver = contentResolver
        resolver.registerContentObserver(Settings.System.getUriFor(SCREEN_BRIGHTNESS), false, settingsObserver)
        resolver.registerContentObserver(Settings.System.getUriFor(SCREEN_BRIGHTNESS_MODE), false, settingsObserver)
        registerReceiver(screenReceiver, IntentFilter(Intent.ACTION_SCREEN_ON).apply {
            addAction(Intent.ACTION_SCREEN_OFF)
        })
        store.addListener(curveListener)
        if (getSystemService(PowerManager::class.java).isInteractive) startListening()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != ACTION_STOP) return START_STICKY
        store.enabled = false
        stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopListening()
        handler.removeCallbacksAndMessages(null)
        contentResolver.unregisterContentObserver(settingsObserver)
        store.removeListener(curveListener)
        // Not registered if we stopped early because of the missing permission.
        runCatching { unregisterReceiver(screenReceiver) }
        if (Settings.System.canWrite(this)) setAndroidAuto(true)
        super.onDestroy()
    }

    private fun startListening() {
        if (listening) return
        val light = sensors.getDefaultSensor(Sensor.TYPE_LIGHT)
        if (light == null) {
            Log.e(TAG, "No light sensor on this device")
            return
        }
        filter = LightFilter()
        listening = sensors.registerListener(this, light, SensorManager.SENSOR_DELAY_NORMAL)
    }

    private fun stopListening() {
        sensors.unregisterListener(this)
        handler.removeCallbacks(recheck)
        listening = false
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onSensorChanged(event: SensorEvent) {
        updateFilter(filter.add(LightSample(SystemClock.elapsedRealtime(), event.values[0])))
    }

    private fun updateFilter(next: LightFilter) {
        val changed = next.stableLux != filter.stableLux
        filter = next
        handler.removeCallbacks(recheck)
        if (listening && !next.isSettled) handler.postDelayed(recheck, RECHECK_MS)
        if (!changed) return
        val lux = next.stableLux ?: return
        when {
            mode == Mode.ACTIVE && lux > SUNLIGHT_ON_LUX -> switchTo(Mode.SUNLIGHT)
            mode == Mode.SUNLIGHT && lux < SUNLIGHT_OFF_LUX -> switchTo(Mode.ACTIVE)
        }
        applyBrightness()
    }

    private fun applyBrightness(force: Boolean = false) {
        val lux = filter.stableLux ?: return
        if (mode != Mode.ACTIVE) return
        val setting = BrightnessScale.toSetting(store.curve.levelFor(lux))
        if (setting == lastWritten && !force) return
        lastWritten = setting
        lastWriteMs = SystemClock.elapsedRealtime()
        Settings.System.putInt(contentResolver, SCREEN_BRIGHTNESS, setting)
        Log.i(TAG, "light=$lux setting=$setting")
    }

    /** The user moved Android's own slider, so remember that choice for this light level. */
    private fun learnFromSlider() {
        val lux = filter.stableLux ?: return
        val setting = Settings.System.getInt(contentResolver, SCREEN_BRIGHTNESS, lastWritten)
        val ours = abs(setting - lastWritten) <= 1 ||
            SystemClock.elapsedRealtime() - lastWriteMs < OWN_WRITE_MS
        if (mode != Mode.ACTIVE || !listening || ours) return
        lastWritten = setting
        lastWriteMs = SystemClock.elapsedRealtime()
        store.curve = store.curve.learn(lux, BrightnessScale.toLevel(setting))
        Log.i(TAG, "learned light=$lux setting=$setting")
    }

    private fun onModeMaybeChanged() {
        val auto = Settings.System.getInt(
            contentResolver, SCREEN_BRIGHTNESS_MODE, SCREEN_BRIGHTNESS_MODE_MANUAL
        ) == SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        if (auto && mode == Mode.ACTIVE) showMode(Mode.PAUSED)
        if (!auto && mode != Mode.ACTIVE) {
            showMode(Mode.ACTIVE)
            applyBrightness(force = true)
        }
    }

    private fun switchTo(next: Mode) {
        showMode(next)
        setAndroidAuto(next == Mode.SUNLIGHT)
        // Android may write its own value while leaving auto mode, so set ours again shortly after.
        if (next == Mode.ACTIVE) {
            lastWritten = -1
            lastWriteMs = SystemClock.elapsedRealtime()
            handler.postDelayed(reapply, REAPPLY_MS)
        }
    }

    private fun showMode(next: Mode) {
        mode = next
        Log.i(TAG, "mode=$next")
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification())
    }

    private fun setAndroidAuto(on: Boolean) {
        val value = if (on) SCREEN_BRIGHTNESS_MODE_AUTOMATIC else SCREEN_BRIGHTNESS_MODE_MANUAL
        Settings.System.putInt(contentResolver, SCREEN_BRIGHTNESS_MODE, value)
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, BrightnessService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(mode.text)
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Turn off", stop).build())
            .build()
    }

    companion object {
        private const val TAG = "BetterBrightness"
        private const val CHANNEL = "running"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_STOP = "com.betterbrightness.STOP"
        private const val RECHECK_MS = 500L
        private const val LEARN_DELAY_MS = 500L
        private const val OWN_WRITE_MS = 400L
        private const val REAPPLY_MS = 1_000L
        private const val SUNLIGHT_ON_LUX = 3_000f
        private const val SUNLIGHT_OFF_LUX = 1_500f

        fun start(context: Context) {
            context.startForegroundService(Intent(context, BrightnessService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, BrightnessService::class.java))
        }
    }
}
