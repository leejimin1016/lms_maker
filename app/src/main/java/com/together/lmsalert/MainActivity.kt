package com.together.lmsalert

import android.Manifest
import android.content.Intent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.together.lmsalert.lms.auth.LmsLoginScreen
import com.together.lmsalert.ui.AppScreen

class MainActivity : ComponentActivity() {
    companion object {
        const val NOTICE_TOKEN = "notice_token"
    }

    private var pendingNotice by mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pendingNotice = intent.getStringExtra(NOTICE_TOKEN)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(NOTICE_TOKEN, pendingNotice)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingNotice = if (savedInstanceState == null) intent.getStringExtra(NOTICE_TOKEN)
            else savedInstanceState.getString(NOTICE_TOKEN)
        val container = (application as LmsAlertApp).container
        val model = ViewModelProvider(this, viewModelFactory {
            initializer { MainViewModel(container.repository, container) }
        })[MainViewModel::class.java]

        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
            LaunchedEffect(Unit) {
                if (savedInstanceState == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED
                ) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            LaunchedEffect(state.message) {
                state.message?.let {
                    Toast.makeText(this@MainActivity, it, Toast.LENGTH_LONG).show()
                    model.messageShown()
                }
            }
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    if (state.showLogin) {
                        BackHandler(onBack = model::dismissLogin)
                        LmsLoginScreen(
                            preferences = container.preferences,
                            sessionManager = container.sessionManager,
                            onLoginSuccess = model::loginSucceeded,
                        )
                    } else key(state.loggedIn) {
                        AppScreen(
                            loggedIn = state.loggedIn,
                            syncState = state.sync,
                            pendingNotice = pendingNotice,
                            onNoticeHandled = { pendingNotice = null },
                            syncInterval = state.syncInterval,
                            onSyncIntervalChange = model::setInterval,
                            reminderTimes = state.reminderTimes,
                            onReminderTimesChange = model::setReminders,
                            personalEvents = state.personalEvents,
                            onDeleteEvent = model::removeEvent,
                            onAddPersonalEvent = model::addEvent,
                            onToggleCompletion = model::toggleCompletion,
                            onRefresh = model::refresh,
                            onOpenLogin = model::openLogin,
                            onLogout = model::logout,
                        )
                    }
                }
            }
        }
    }
}
