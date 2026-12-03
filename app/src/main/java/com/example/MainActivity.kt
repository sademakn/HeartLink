package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.HearthLinkRoot
import com.example.ui.IntercomViewModel
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.stringsFor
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
            val viewModel: IntercomViewModel = viewModel()
            val identity by viewModel.identity.collectAsStateWithLifecycle()
            val exitRequested by viewModel.coordinator.exitRequested
                .collectAsStateWithLifecycle()

            LaunchedEffect(exitRequested) {
                if (exitRequested) {
                    finishAndRemoveTask()
                }
            }

            val strings = remember(identity.language) { stringsFor(identity.language) }
            val layoutDirection = if (strings.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

            CompositionLocalProvider(
                LocalAppStrings provides strings,
                LocalLayoutDirection provides layoutDirection
            ) {
                HearthLinkTheme(themeMode = identity.themeMode) {
                    Surface(modifier = Modifier.fillMaxSize()) {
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
}
