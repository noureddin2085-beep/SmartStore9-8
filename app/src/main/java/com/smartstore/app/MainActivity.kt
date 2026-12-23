package com.smartstore.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.smartstore.app.ui.ActivationGate
import com.smartstore.app.ui.MainViewModel
import com.smartstore.app.ui.SmartStoreApp

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val vm: MainViewModel = viewModel()
            // قفل الواجهة بعد انتهاء التجربة دون حذف أي بيانات
            ActivationGate {
                SmartStoreApp(vm = vm)
            }
        }
    }
}
