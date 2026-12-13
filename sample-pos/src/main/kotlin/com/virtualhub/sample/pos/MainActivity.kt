package com.virtualhub.sample.pos

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.virtualhub.sample.pos.ui.pos.PosScreen
import com.virtualhub.sample.pos.ui.theme.ObsidianBackground
import com.virtualhub.sample.pos.ui.theme.PosTheme
import com.virtualhub.sample.pos.viewmodel.PosViewModel

/**
 * Main Android POS Activity hosting the Coffee Shop POS showcase.
 */
class MainActivity : ComponentActivity() {

    private val viewModel: PosViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            PosTheme {
                Surface(
                    color = ObsidianBackground,
                    modifier = Modifier.fillMaxSize()
                ) {
                    PosScreen(viewModel = viewModel)
                }
            }
        }
    }
}
