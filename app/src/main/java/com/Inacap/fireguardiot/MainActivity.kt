package com.Inacap.fireguardiot

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.Inacap.fireguardiot.navigation.NavigatorHostController
import com.Inacap.fireguardiot.ui.theme.FireGuardIoTTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FireGuardIoTTheme {
                NavigatorHostController()
            }
        }
    }
}