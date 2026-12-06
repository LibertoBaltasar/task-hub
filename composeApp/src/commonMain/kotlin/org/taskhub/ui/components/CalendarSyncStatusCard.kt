/**
 * Indicador del estado de sincronización con Google Calendar de la
 * asignación del usuario actual para esta tarea. Sustituye al antiguo botón
 * manual "Enviar a Google Calendar" — ahora la sincronización es automática
 * y este componente solo informa y ofrece un backfill puntual ("Sincronizar
 * ahora") cuando aplica.
 */
package org.taskhub.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.taskhub.ui.models.TaskScreenModel
import org.taskhub.ui.theme.*

/** Estados de sincronización con Google Calendar para una asignación. */
enum class CalendarSyncStatus { NoDueDate, Synced, Pending, NotLinked, SyncDisabled }

/**
 * Indicador del estado de sincronización con Google Calendar de la
 * asignación del usuario actual para esta tarea. Informa y ofrece un
 * backfill puntual ("Sincronizar ahora") cuando aplica.
 */
@Composable
fun CalendarSyncStatusCard(
    status: CalendarSyncStatus,
    calendarActionState: TaskScreenModel.CalendarActionState,
    isLinkingCalendar: Boolean,
    s: (String) -> String,
    onSyncNow: () -> Unit,
    onLinkAccount: () -> Unit,
    onEnableSync: () -> Unit
) {
    if (status == CalendarSyncStatus.NoDueDate) {
        Text(
            text = s("calendar_status_no_due_date"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = when (status) {
                        CalendarSyncStatus.Synced -> s("calendar_status_synced")
                        CalendarSyncStatus.Pending -> s("calendar_status_pending")
                        CalendarSyncStatus.NotLinked -> s("calendar_status_not_linked")
                        CalendarSyncStatus.SyncDisabled -> s("calendar_status_sync_disabled")
                        CalendarSyncStatus.NoDueDate -> ""
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (status == CalendarSyncStatus.Synced) MaterialTheme.semanticColors.onSuccessContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant
                )

                when (status) {
                    CalendarSyncStatus.Pending -> {
                        TextButton(
                            onClick = onSyncNow,
                            enabled = calendarActionState !is TaskScreenModel.CalendarActionState.Sending
                        ) {
                            if (calendarActionState is TaskScreenModel.CalendarActionState.Sending) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(s("calendar_status_syncing"))
                            } else {
                                Text(s("calendar_status_sync_now"))
                            }
                        }
                    }
                    CalendarSyncStatus.NotLinked -> {
                        TextButton(onClick = onLinkAccount, enabled = !isLinkingCalendar) {
                            if (isLinkingCalendar) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Text(s("calendar_status_link_cta"))
                            }
                        }
                    }
                    CalendarSyncStatus.SyncDisabled -> {
                        TextButton(onClick = onEnableSync) {
                            Text(s("calendar_status_enable_cta"))
                        }
                    }
                    else -> {}
                }
            }

            if (calendarActionState is TaskScreenModel.CalendarActionState.Error) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "⚠️ ${calendarActionState.message}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}