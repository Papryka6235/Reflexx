package pl.antoni.reflexx

import android.app.Activity
import android.os.Handler
import android.os.Looper
import com.startapp.sdk.adsbase.Ad
import com.startapp.sdk.adsbase.StartAppAd
import com.startapp.sdk.adsbase.StartAppSDK
import com.startapp.sdk.adsbase.adlisteners.AdDisplayListener
import com.startapp.sdk.adsbase.adlisteners.AdEventListener
import com.startapp.sdk.adsbase.adlisteners.VideoListener

/**
 * Dostawca reklamy z nagrodą Start.io (SDK 5.5.2) — tylko rewarded video,
 * tylko po tapnięciu użytkownika. Nagroda wyłącznie w onVideoCompleted
 * (obejrzane do końca), dokładnie raz. Brak reklamy / błąd = onUnavailable
 * bez crasha i bez odblokowania premium za darmo. Zamknięcie reklamy
 * przed końcem = onClosedWithoutReward.
 *
 * Zgoda prywatności zbierana w aplikacji przed pierwszą reklamą i
 * przekazywana flagą "pas" (setUserConsent); odmowa personalizacji =
 * reklamy niespersonalizowane. Splash/return/autostitiale wyłączone
 * (meta-data w manifeście + disableSplash + setReturnAdsEnabled(false)).
 * Auto-init provider usunięty z manifestu — SDK startuje dopiero tutaj.
 */
object StartIoRewardedProvider {

    private var initialized = false
    private const val LOAD_TIMEOUT_MS = 15_000L

    private fun initIfNeeded(activity: Activity, personalized: Boolean, onReady: () -> Unit) {
        if (initialized) {
            try {
                StartAppSDK.setUserConsent(
                    activity, "pas", System.currentTimeMillis(), personalized)
            } catch (e: Exception) { /* zgoda wysłana przy inicjalizacji */ }
            onReady()
            return
        }
        initialized = true
        try {
            StartAppAd.disableSplash()
            StartAppAd.disableAutoInterstitial()
            if (AdsConfig.STARTIO_TEST_ADS) StartAppSDK.setTestAdsEnabled(true)
            StartAppSDK.initParams(activity.applicationContext, AdsConfig.STARTIO_APP_ID)
                .setReturnAdsEnabled(false)
                .setCallback {
                    try {
                        StartAppSDK.setUserConsent(
                            activity, "pas", System.currentTimeMillis(), personalized)
                    } catch (e: Exception) { /* SDK i tak działa niespersonalizowanie */ }
                    activity.runOnUiThread { onReady() }
                }
                .init()
        } catch (e: Exception) {
            initialized = false
            activity.runOnUiThread { onReady() }
        }
    }

    fun show(
        activity: Activity,
        personalized: Boolean,
        onReward: () -> Unit,
        onUnavailable: () -> Unit,
        onClosedWithoutReward: () -> Unit
    ) {
        if (!AdsConfig.adsActive) {
            onUnavailable()
            return
        }
        initIfNeeded(activity, personalized) {
            var rewarded = false
            var settled = false
            fun unavailableOnce() {
                if (!settled && !rewarded) {
                    settled = true
                    activity.runOnUiThread { onUnavailable() }
                }
            }
            val handler = Handler(Looper.getMainLooper())
            val timeout = Runnable { unavailableOnce() }
            try {
                val ad = StartAppAd(activity)
                ad.setVideoListener(object : VideoListener {
                    override fun onVideoCompleted() {
                        if (!rewarded) {
                            rewarded = true
                            settled = true
                            activity.runOnUiThread { onReward() }
                        }
                    }
                })
                handler.postDelayed(timeout, LOAD_TIMEOUT_MS)
                ad.loadAd(StartAppAd.AdMode.REWARDED_VIDEO, object : AdEventListener {
                    override fun onReceiveAd(loaded: Ad) {
                        handler.removeCallbacks(timeout)
                        if (settled) return
                        val shown = try {
                            ad.showAd(object : AdDisplayListener {
                                override fun adDisplayed(a: Ad) {}
                                override fun adClicked(a: Ad) {}
                                override fun adHidden(a: Ad) {
                                    if (!rewarded && !settled) {
                                        settled = true
                                        activity.runOnUiThread { onClosedWithoutReward() }
                                    }
                                }
                                override fun adNotDisplayed(a: Ad) = unavailableOnce()
                            })
                        } catch (e: Exception) { false }
                        if (!shown) unavailableOnce()
                    }

                    override fun onFailedToReceiveAd(failed: Ad?) {
                        handler.removeCallbacks(timeout)
                        unavailableOnce()
                    }
                })
            } catch (e: Exception) {
                handler.removeCallbacks(timeout)
                unavailableOnce()
            }
        }
    }
}
