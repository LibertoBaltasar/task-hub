/**
 * Sección de asignaciones de la tarea: cabecera de pendientes, tarjeta de
 * estado vacío y lista de asignaciones pendientes con sus AssignmentCards.
 */
package org.taskhub.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.taskhub.ui.theme.*

/**
 * Cabecera de la sección de asignaciones pendientes con el conteo.
 */
@Composable
fun PendingAssignmentsHeader(
    count: Int,
    s: (String) -> String
) {
    Text(
        text = s("task_detail_pending_header").replace("%d", count.toString()),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary
    )
}

/**
 * Tarjeta de estado vacío de asignaciones: muestra "Todo completado" si
 * hay asignaciones completadas, o "Sin asignaciones" si no las hay.
 */
@Composable
fun NoAssignmentsCard(
    hasCompletedAssignments: Boolean,
    s: (String) -> String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Text(
            text = if (hasCompletedAssignments) s("task_detail_all_completed") else s("task_detail_no_assignments"),
            modifier = Modifier.padding(16.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}