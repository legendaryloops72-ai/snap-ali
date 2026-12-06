package com.snapali

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.util.Log
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.appopen.AppOpenAd
import java.util.Date

/** Loads app-open ads ahead of foreground transitions and avoids interrupting the first launch. */
internal class AppOpenAdManager(private val application: Application) {
    private var appOpenAd: AppOpenAd? = null
    private var isLoading = false
    private var isShowing = false
    private var loadedAtMs = 0L

    fun loadAd() {
        if (isLoading || isAdAvailable()) return
        isLoading = true
        AppOpenAd.load(
            application,
            BuildConfig.APP_OPEN_AD_UNIT_ID,
            AdRequest.Builder().build(),
            object : AppOpenAd.AppOpenAdLoadCallback() {
                override fun onAdLoaded(ad: AppOpenAd) {
                    appOpenAd = ad
                    loadedAtMs = Date().time
                    isLoading = false
                    Log.d(TAG, "App-open ad loaded")
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    isLoading = false
                    Log.w(TAG, "App-open ad failed to load: ${error.message}")
                }
            }
        )
    }

    fun showIfAvailable(activity: Activity) {
        if (isShowing) return
        val ad = appOpenAd
        if (ad == null || !isAdAvailable()) {
            appOpenAd = null
            loadAd()
            return
        }

        isShowing = true
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                appOpenAd = null
                isShowing = false
                loadAd()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                Log.w(TAG, "App-open ad failed to show: ${error.message}")
                appOpenAd = null
                isShowing = false
                loadAd()
            }
        }
        ad.show(activity)
    }

    private fun isAdAvailable(): Boolean =
        appOpenAd != null && Date().time - loadedAtMs < MAX_AD_AGE_MS

    private companion object {
        const val TAG = "SnapAliAppOpenAd"
        const val MAX_AD_AGE_MS = 4 * 60 * 60 * 1000L
    }
}

internal class SnapAliActivityLifecycleCallbacks(
    private val onActivityChanged: (Activity?) -> Unit
) : Application.ActivityLifecycleCallbacks {
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = onActivityChanged(activity)
    override fun onActivityResumed(activity: Activity) = onActivityChanged(activity)
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) {
        if (!activity.isChangingConfigurations) onActivityChanged(null)
    }
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
