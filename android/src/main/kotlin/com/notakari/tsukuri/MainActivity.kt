package com.notakari.tsukuri

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.notakari.tsukuri.core.AndroidSystem
import com.notakari.tsukuri.ui.FileDialogs
import com.notakari.tsukuri.ui.PhoneApp

class MainActivity : ComponentActivity() {
    private val dialogs = FileDialogs(this)
    private var answer: ((Boolean) -> Unit)? = null
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestPermission()) { yes ->
        answer?.invoke(yes)
        answer = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        setContent { PhoneApp() }
    }

    override fun onStart() {
        super.onStart()
        dialogs.use()
        AndroidSystem.ask = { permission, after ->
            runOnUiThread {
                // Only one question fits on the screen, so an older one that never got an answer counts as no.
                answer?.invoke(false)
                answer = after
                permissions.launch(permission)
            }
        }
    }

    override fun onDestroy() {
        dialogs.drop()
        if (isFinishing) AndroidSystem.ask = null
        super.onDestroy()
    }
}
