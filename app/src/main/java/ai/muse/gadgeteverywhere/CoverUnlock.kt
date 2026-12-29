package ai.muse.gadgeteverywhere

import android.app.ActivityOptions
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display

/**
 * Unlocking a folded phone brings up the big button on its cover screen, if the user has turned that on. It only opens the
 * screen: no call starts, and the microphone stays off, until somebody presses the button. An open phone is left alone.
 *
 * Lives as long as [GadgetService], because Android tells of an unlock only to an app that runs. Opening a screen from there
 * takes "Display over other apps". Main thread only.
 */
class CoverUnlock(private val context: Context) : BroadcastReceiver() {
    private val handler = Handler(Looper.getMainLooper())
    private val open = Runnable { open() }
    private var openedAt = 0L

    fun start() {
        // Both are sent by the system alone, which needs no exported receiver.
        context.registerReceiver(this, IntentFilter(Intent.ACTION_USER_PRESENT).apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF) })
    }

    fun stop() {
        handler.removeCallbacks(open)
        try { context.unregisterReceiver(this) } catch (_: IllegalArgumentException) { }
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_SCREEN_OFF -> { handler.removeCallbacks(open); return }
            // Without a lock there is no unlock to hear of.
            Intent.ACTION_SCREEN_ON -> if ((context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked) return
            Intent.ACTION_USER_PRESENT -> { }
            else -> return
        }
        if (!enabled(context)) return
        handler.removeCallbacks(open)
        handler.postDelayed(open, SETTLE_MS)   // the cover's own home screen comes up first, and would cover this one
    }

    private fun open() {
        if (!enabled(context) || !Settings.canDrawOverlays(context)) return
        if (SystemClock.elapsedRealtime() - openedAt < AGAIN_MS) return
        if (CallSession.isActive() || GadgetApplication.visibleActivity.get() is AlarmActivity || GadgetApplication.visibleActivity.get() is IncomingCallActivity) return
        val cover = cover(context) ?: return
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName(context.packageName, "ai.muse.gadgeteverywhere.CharmLauncher"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val options = if (cover.displayId != Display.DEFAULT_DISPLAY && android.os.Build.VERSION.SDK_INT >= 26)
            ActivityOptions.makeBasic().setLaunchDisplayId(cover.displayId).toBundle() else null
        try {
            context.startActivity(intent, options)
            openedAt = SystemClock.elapsedRealtime()
            Log.i(TAG, "opened on display ${cover.displayId}")
        } catch (e: RuntimeException) { Log.w(TAG, "not opened: ${e.javaClass.simpleName}") }
    }

    companion object {
        private const val TAG = "CoverUnlock"
        private const val PREFS = "charm"
        private const val KEY = "on_unlock"
        private const val SETTLE_MS = 350L
        private const val AGAIN_MS = 1500L

        fun enabled(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)
        fun setEnabled(context: Context, on: Boolean) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()

        /** A cover screen is nearly square, and the screen inside is not. */
        internal fun isCover(width: Int, height: Int): Boolean = width > 0 && height > 0 && maxOf(width, height) * 4 <= minOf(width, height) * 5

        /** The cover screen when it is the one that is on; null while the phone is open, and on a phone without one. */
        @Suppress("DEPRECATION")   // the replacement needs a window
        private fun cover(context: Context): Display? =
            (context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager).displays.firstOrNull { display ->
                val size = DisplayMetrics().also { display.getRealMetrics(it) }
                display.state == Display.STATE_ON && isCover(size.widthPixels, size.heightPixels)
            }
    }
}
