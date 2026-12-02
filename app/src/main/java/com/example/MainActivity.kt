package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.HearthLinkRoot
import com.example.ui.IntercomViewModel
import com.example.ui.theme.HearthLinkTheme

class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        (application as? HearthLinkApp)?.coordinator?.startLanStack()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            HearthLinkTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val viewModel: IntercomViewModel = viewModel()
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val isExpanded = maxWidth >= 600.dp
                        HearthLinkRoot(
                            viewModel = viewModel,
                            isExpandedWidth = isExpanded
                        )
                    }
                }
            }
        }
    }
}
