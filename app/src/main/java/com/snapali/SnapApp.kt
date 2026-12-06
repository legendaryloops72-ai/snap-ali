package com.snapali

import android.app.Activity
import android.app.Application
import android.os.Bundle
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.google.android.gms.ads.MobileAds
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL

class SnapApp : Application(), Application.ActivityLifecycleCallbacks, DefaultLifecycleObserver {
    private lateinit var appOpenAdManager: AppOpenAdManager
    private lateinit var interstitialAdManager: SnapAliInterstitialAdManager
    private var currentActivity: Activity? = null
    private var skippedInitialForeground = false
    private var adsInitialized = false

    override fun onCreate() {
        super<Application>.onCreate()
        AppNotifications.createChannel(this)
        try {
            YoutubeDL.getInstance().init(this)
            FFmpeg.getInstance().init(this)
        } catch (e: Exception) {
            e.printStackTrace()
        }

        appOpenAdManager = AppOpenAdManager(this)
        interstitialAdManager = SnapAliInterstitialAdManager(this)
        registerActivityLifecycleCallbacks(this)
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)

    }

    fun initializeAdsAfterConsent() {
        if (adsInitialized) return
        adsInitialized = true
        MobileAds.initialize(this) {
            appOpenAdManager.loadAd()
            interstitialAdManager.loadAd()
        }
    }

    fun showInterstitialIfAvailable(activity: Activity) {
        if (adsInitialized) interstitialAdManager.showIfAvailable(activity)
    }

    override fun onStart(owner: LifecycleOwner) {
        if (!skippedInitialForeground) {
            // Avoid displaying an app-open ad after the first cold launch, when there is no loading screen.
            skippedInitialForeground = true
            return
        }
        currentActivity?.let(appOpenAdManager::showIfAvailable)
    }

    override fun onActivityStarted(activity: Activity) {
        currentActivity = activity
    }

    override fun onActivityResumed(activity: Activity) {
        currentActivity = activity
    }

    override fun onActivityStopped(activity: Activity) {
        if (!activity.isChangingConfigurations && currentActivity === activity) {
            currentActivity = null
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
