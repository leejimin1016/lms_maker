package com.together.lmsalert

import android.app.Application

/**
 * `LMSAlert` Application 엔트리 포인트.
 */
class LmsAlertApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
