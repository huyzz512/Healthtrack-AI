package com.healthtrackai.app.feature.aiassistant

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle

enum class AiAssistantPresentation { BUBBLE, CHAT, FULL_SCREEN }

@Composable
fun AiAssistantBubble(presentation: AiAssistantPresentation, vm: AiAssistantViewModel = aiAssistantViewModel(), onPresentationChange: (AiAssistantPresentation) -> Unit) {
    if (presentation == AiAssistantPresentation.BUBBLE) {
        FloatingActionButton(
            onClick = { onPresentationChange(AiAssistantPresentation.CHAT) },
            shape = CircleShape,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ) { Icon(Icons.Rounded.AutoAwesome, contentDescription = "Mở chat AI") }
        return
    }
    // The Dashboard's ViewModelStore owns this instance even while the bubble is collapsed.
    val state by vm.state.collectAsStateWithLifecycle()
    val fullScreen = presentation == AiAssistantPresentation.FULL_SCREEN
    val collapse = { onPresentationChange(AiAssistantPresentation.BUBBLE) }
    val expand = { onPresentationChange(AiAssistantPresentation.FULL_SCREEN) }
    Dialog(
        onDismissRequest = { onPresentationChange(if (fullScreen) AiAssistantPresentation.CHAT else AiAssistantPresentation.BUBBLE) },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(if (fullScreen) 0.dp else 12.dp)) {
            val panelModifier = if (fullScreen) Modifier.fillMaxSize() else
                Modifier.align(Alignment.BottomEnd).widthIn(max = 380.dp).fillMaxWidth().height((maxHeight * .76f).coerceAtMost(520.dp))
            Surface(
                modifier = panelModifier,
                shape = if (fullScreen) RoundedCornerShape(0.dp) else RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                shadowElevation = 12.dp,
            ) {
                AiAssistantWorkspace(
                    state, vm,
                    onBack = if (fullScreen) ({ onPresentationChange(AiAssistantPresentation.CHAT) }) else null,
                    onExpand = if (fullScreen) null else expand,
                    onMinimize = collapse,
                )
            }
        }
    }
}

