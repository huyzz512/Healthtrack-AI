package com.healthtrackai.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MedicalInformation
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.healthtrackai.app.feature.healthprofile.HealthProfileDto

data class MedicalIdSummary(
    val bloodType: String?,
    val allergies: String?,
    val currentMedications: String?,
    val medicalHistory: String?,
) {
    val hasAnyCriticalInfo: Boolean
        get() = !bloodType.isNullOrBlank() ||
            !allergies.isNullOrBlank() ||
            !currentMedications.isNullOrBlank() ||
            !medicalHistory.isNullOrBlank()
}

fun HealthProfileDto?.toMedicalIdSummary(): MedicalIdSummary {
    if (this == null) return MedicalIdSummary(null, null, null, null)
    val allergyText = allergies.mapNotNull { entry ->
        val name = entry.name.trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val note = entry.notes?.trim()?.takeIf { it.isNotEmpty() }
        if (note != null) "$name ($note)" else name
    }.joinToString(", ").takeIf { it.isNotEmpty() }
    val medText = currentMedications.mapNotNull { med ->
        val name = med.name.trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val note = med.notes?.trim()?.takeIf { it.isNotEmpty() }
        if (note != null) "$name ($note)" else name
    }.joinToString(", ").takeIf { it.isNotEmpty() }
    val historyText = medicalHistory.mapNotNull { entry ->
        val name = entry.name.trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val note = entry.notes?.trim()?.takeIf { it.isNotEmpty() }
        if (note != null) "$name ($note)" else name
    }.joinToString(", ").takeIf { it.isNotEmpty() }
    return MedicalIdSummary(
        bloodType = bloodType?.trim()?.takeIf { it.isNotEmpty() },
        allergies = allergyText,
        currentMedications = medText,
        medicalHistory = historyText,
    )
}

/**
 * Emergency / Doctor-Visit Medical ID Card surfaced directly from the user's verified HealthProfile.
 */
@Composable
fun MedicalIdCard(
    healthProfile: HealthProfileDto?,
    isSignedIn: Boolean,
    onEditProfile: () -> Unit,
    onExportReport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val summary = healthProfile.toMedicalIdSummary()
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MedicalInformation,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(8.dp).size(20.dp),
                        )
                    }
                    Column {
                        Text(
                            text = "Thẻ Y tế Khẩn cấp",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            text = "Thông tin tóm tắt khi đi khám hoặc khẩn cấp",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                summary.bloodType?.let { blood ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                    ) {
                        Text(
                            text = blood,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            if (!isSignedIn) {
                Text(
                    text = "Đăng nhập để lưu và hiển thị nhóm máu, dị ứng, thuốc đang dùng và tiền sử bệnh.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (!summary.hasAnyCriticalInfo) {
                Text(
                    text = "Chưa khai báo thông tin y tế quan trọng. Cập nhật nhóm máu, dị ứng và thuốc đang dùng để luôn sẵn sàng khi gặp bác sĩ.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                MedicalIdRow(
                    label = "Dị ứng",
                    value = summary.allergies ?: "Chưa khai báo",
                    highlightWarning = summary.allergies != null,
                )
                MedicalIdRow(
                    label = "Thuốc đang dùng",
                    value = summary.currentMedications ?: "Chưa khai báo",
                )
                MedicalIdRow(
                    label = "Tiền sử bệnh",
                    value = summary.medicalHistory ?: "Chưa khai báo",
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isSignedIn) {
                    TextButton(onClick = onExportReport) {
                        Text("Xuất PDF đi khám")
                    }
                }
                TextButton(onClick = onEditProfile) {
                    Text(if (summary.hasAnyCriticalInfo) "Cập nhật" else "Khai báo ngay")
                }
            }
        }
    }
}

@Composable
private fun MedicalIdRow(
    label: String,
    value: String,
    highlightWarning: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = "$label:",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (highlightWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (highlightWarning) FontWeight.SemiBold else FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}
