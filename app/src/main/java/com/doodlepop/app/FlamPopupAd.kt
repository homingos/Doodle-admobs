package com.doodlepop.app

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.Window
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.admanager.AdManagerAdRequest
import com.google.android.gms.ads.admanager.AdManagerAdView

/**
 * Shows the Flam Ad Manager 300x250 unit in a popup dialog (with a ✕) about
 * [DELAY_MS] after the main screen opens. It is a banner in a dialog, not a real
 * interstitial: the unit is a 300x250 banner unit.
 *
 * Every step is logged under tag [TAG] so a missing ad can be diagnosed with
 * `adb logcat -s FlamPopupAd`.
 */
class FlamPopupAd(private val activity: Activity) {

    private val handler = Handler(Looper.getMainLooper())
    private var ad: AdManagerAdView? = null
    private var dialog: Dialog? = null
    private var cancelled = false
    private var openedAt = 0L

    fun showAfterDelay() {
        openedAt = SystemClock.elapsedRealtime()
        Log.d(TAG, "requesting unit=$UNIT_PATH size=300x250 (popup due at +${DELAY_MS}ms)")

        val view = AdManagerAdView(activity).apply {
            setAdSizes(AdSize.MEDIUM_RECTANGLE)
            adUnitId = UNIT_PATH
            adListener = object : AdListener() {
                override fun onAdLoaded() {
                    val ms = SystemClock.elapsedRealtime() - openedAt
                    Log.d(TAG, "onAdLoaded +${ms}ms responseInfo=${responseInfo}")
                    val wait = (DELAY_MS - ms).coerceAtLeast(0)
                    // Qualified on purpose: inside apply{} a bare `handler` is
                    // View.getHandler(), which is null until the ad view is
                    // attached (it only gets attached in present()).
                    this@FlamPopupAd.handler.postDelayed({ present() }, wait)
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    val ms = SystemClock.elapsedRealtime() - openedAt
                    Log.e(TAG, "onAdFailedToLoad +${ms}ms code=${error.code} " +
                        "message=${error.message} domain=${error.domain}")
                    Log.e(TAG, "hint: ${hint(error.code)}")
                    Log.e(TAG, "full error: $error")
                }

                override fun onAdImpression() { Log.d(TAG, "onAdImpression") }
                override fun onAdClicked() { Log.d(TAG, "onAdClicked") }
                override fun onAdOpened() { Log.d(TAG, "onAdOpened") }
                override fun onAdClosed() { Log.d(TAG, "onAdClosed") }
            }
        }
        ad = view
        view.loadAd(AdManagerAdRequest.Builder().build())
    }

    /** Call from the host Activity's onDestroy. */
    fun cancel() {
        cancelled = true
        handler.removeCallbacksAndMessages(null)
        dialog?.dismiss()
        dialog = null
        ad?.destroy()
        ad = null
    }

    private fun present() {
        val view = ad
        if (cancelled || view == null || activity.isFinishing || activity.isDestroyed) {
            Log.w(TAG, "not shown: activity gone or popup cancelled")
            return
        }
        val dp = activity.resources.displayMetrics.density
        val d = Dialog(activity)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val close = TextView(activity).apply {
            text = "✕"
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            contentDescription = "Close ad"
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xCC000000.toInt())
            }
            layoutParams = LinearLayout.LayoutParams((40 * dp).toInt(), (40 * dp).toInt()).apply {
                gravity = Gravity.END
                bottomMargin = (8 * dp).toInt()
            }
            setOnClickListener { d.dismiss() }
        }

        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * dp).toInt()
            setPadding(pad, pad, pad, pad)
            addView(close)
            // Explicit 300x250dp: with no params a vertical LinearLayout gives the
            // ad MATCH_PARENT width, i.e. the 40dp of the ✕, squashing the creative.
            addView(view, LinearLayout.LayoutParams((300 * dp).toInt(), (250 * dp).toInt()))
        }
        d.setContentView(box)
        d.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        d.setOnDismissListener {
            Log.d(TAG, "popup dismissed")
            box.removeAllViews()
            view.destroy()
            if (ad === view) ad = null
        }
        dialog = d
        d.show()
        Log.d(TAG, "popup shown +${SystemClock.elapsedRealtime() - openedAt}ms")
    }

    private fun hint(code: Int) = when (code) {
        0 -> "INTERNAL_ERROR: something happened inside the Ads SDK or backend"
        1 -> "INVALID_REQUEST: bad unit path/size, or malformed request"
        2 -> "NETWORK_ERROR: no connectivity, or request blocked"
        3 -> "NO_FILL: Ad Manager got the request but had nothing eligible to serve. " +
            "Check in Ad Manager: line item targets this unit, is approved/delivering, " +
            "creative is 300x250, dates/targeting/frequency caps allow this device"
        8 -> "APP_ID_MISSING / invalid app ID in the manifest"
        else -> "see https://developers.google.com/android/reference/com/google/android/gms/ads/AdRequest#constant-summary"
    }

    private companion object {
        const val TAG = "FlamPopupAd"
        const val DELAY_MS = 3_000L
        // /<network code>/<ad unit code>  (unit id 23410352587)
        const val UNIT_PATH = "/23345130496/flam_test_300x250"
    }
}
