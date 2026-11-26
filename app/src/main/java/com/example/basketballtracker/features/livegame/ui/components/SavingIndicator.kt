package com.example.basketballtracker.features.livegame.ui.components

import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import kotlinx.coroutines.delay

@Composable
internal fun SavingIndicator(saving: Boolean) {
    var visible by remember(saving) { mutableStateOf(false) }
    LaunchedEffect(saving) {
        if (saving) {
            delay(150)
            visible = true
        }
    }
    if (saving && visible) CircularProgressIndicator()
}
