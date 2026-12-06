/**
 * Sección de información de la tarea: tarjeta con título, descripción,
 * puntos, frecuencia, recurrencia y tags, más la lista de subtareas.
 */
package org.taskhub.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import org.taskhub.network.models.TaskResponse
import org.taskhub.ui.theme.*

/**
 * Tarjeta principal de información de la tarea: título, descripción,
 * puntos, frecuencia, recurrencia (días/día del mes) y tags.
 */
@Composable
fun TaskInfoCard(
    task: TaskResponse,
    s: (String) -> String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            // Title
            Text(
                text = task.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )

            // Description
            if (task.description.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = task.description,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Info rows
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                StatChip(label = s("public_profile_stat_points"), value = "${task.points} ⭐", tone = BadgeTone.Teal)
                StatChip(
                    label = s("task_detail_frequency_label"),
                    value = when (task.frequency) {
                        "daily" -> s("recurrence_daily")
                        "weekly" -> s("recurrence_weekly")
                        "monthly" -> s("recurrence_monthly")
                        else -> s("recurrence_once")
                    },
                    tone = BadgeTone.Teal
                )
            }

            // Recurrencia
            if (task.recurrenceDays.isNotEmpty() || (task.frequency == "monthly" && task.recurrenceDay != null)) {
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.3f))
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = s("task_detail_recurrence_section"),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.SemiBold
                )

                if (task.recurrenceDays.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    val daysStr = task.recurrenceDays.joinToString(", ") { day ->
                        when (day) {
                            1 -> s("recurrence_day_monday")
                            2 -> s("recurrence_day_tuesday")
                            3 -> s("recurrence_day_wednesday")
                            4 -> s("recurrence_day_thursday")
                            5 -> s("recurrence_day_friday")
                            6 -> s("recurrence_day_saturday")
                            7 -> s("recurrence_day_sunday")
                            else -> "?"
                        }
                    }
                    Text(
                        text = daysStr,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }

                if (task.frequency == "monthly" && task.recurrenceDay != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = s("task_detail_monthly_recurrence").replace("%d", task.recurrenceDay.toString()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            // Tags
            if (task.tags.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    task.tags.forEach { tag ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            Text(
                                text = tag,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Fila de una subtarea individual con checkbox para marcarla como completada.
 */
@Composable
fun SubtaskRow(
    text: String,
    completed: Boolean,
    onToggle: () -> Unit,
    s: (String) -> String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = completed,
            onCheckedChange = { onToggle() },
            colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary)
        )
        Text(
            text = text,
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp),
            style = MaterialTheme.typography.bodyLarge,
            textDecoration = if (completed) TextDecoration.LineThrough else TextDecoration.None,
            color = if (completed) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface
        )
    }
}