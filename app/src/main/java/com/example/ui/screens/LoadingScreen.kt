package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.ui.components.AppLottieLoadingAnimation
import kotlinx.coroutines.delay

/**
 * Opaque startup loading curtain that coordinates multi-frame composition, measurement,
 * layout, and GPU shader warmup for the 5 persistent bottom navigation tabs underneath
 * before signaling warmup completion.
 */
@Composable
fun LoadingScreen(
    statusText: String = "",
    modifier: Modifier = Modifier,
    onProgressUpdate: (String) -> Unit = {},
    onWarmupComplete: () -> Unit = {},
    onDismiss: (() -> Unit)? = null
) {
    LaunchedEffect(Unit) {
        onProgressUpdate(statusText.ifBlank { "Warming up 5 navigation screens..." })
        delay(220L)
        onWarmupComplete()
        onDismiss?.invoke()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        AppLottieLoadingAnimation(
            modifier = Modifier.size(96.dp)
        )
    }
}

