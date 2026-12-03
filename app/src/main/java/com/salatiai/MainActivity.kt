package com.salatiai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.viewmodel.compose.viewModel
import com.salatiai.presentation.SalatiAiApp
import com.salatiai.presentation.SalatiAiViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val vm: SalatiAiViewModel = viewModel()
            SalatiAiApp(viewModel = vm)
        }
    }
}