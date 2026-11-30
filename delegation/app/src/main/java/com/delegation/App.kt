package com.delegation

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        sContext = applicationContext
    }

    companion object {
        @SuppressLint("StaticFieldLeak")
        @Volatile
        private var sContext: Context? = null

        /**
         * Application context
         *
         * @return Application context
         */
        @JvmStatic
        @get:Synchronized
        val context: Context
            get() = sContext!!
    }
}