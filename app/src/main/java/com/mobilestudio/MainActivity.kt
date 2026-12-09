package com.mobilestudio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import com.mobilestudio.editor.EditorController
import com.mobilestudio.ui.MainScreen

class MainActivity : ComponentActivity() {
    private val viewModel: StudioViewModel by viewModels()
    private lateinit var controller: EditorController

    private val pickWheel = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.installWheel(uri)
    }

    private val pickExtension = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.installExtension(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        controller = EditorController(this, viewModel)
        viewModel.attachEditor(controller)
        setContent {
            MainScreen(
                vm = viewModel,
                controller = controller,
                systemDark = isSystemInDarkTheme(),
                onPickWheel = { pickWheel.launch(arrayOf("*/*")) },
                onPickExtension = { pickExtension.launch(arrayOf("application/zip", "application/octet-stream")) }
            )
        }
    }

    override fun onPause() {
        super.onPause()
        viewModel.saveAll()
    }

    override fun onDestroy() {
        viewModel.detachEditor(controller)
        controller.destroy()
        super.onDestroy()
    }
}
