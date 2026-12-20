package com.healthtrackai.app.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.healthtrackai.app.R

@Composable
fun HealthEmptyState(icon: ImageVector, title: String, description: String, modifier: Modifier = Modifier,
    actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            if (actionLabel != null && onAction != null) OutlinedButton(onClick = onAction, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(actionLabel, textAlign = TextAlign.Center) }
        }
    }
}

@Composable
fun HealthSkeletonCard(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "health-skeleton")
    val alpha by transition.animateFloat(0.4f, 0.8f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "skeleton-pulse")
    val loading = stringResource(R.string.health_loading)
    val placeholder = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha * 0.22f)
    Surface(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = loading }, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.fillMaxWidth(0.45f).height(18.dp).clip(RoundedCornerShape(6.dp)).background(placeholder))
            Box(Modifier.fillMaxWidth(0.7f).height(30.dp).clip(RoundedCornerShape(6.dp)).background(placeholder))
            Box(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(6.dp)).background(placeholder))
        }
    }
}
