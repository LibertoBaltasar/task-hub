/**
 * Sección de completado de la tarea: estado (completada hoy / pendiente),
 * botón "Hecho" con animación de celebración, información de quién la
 * completó y diálogo para reasignar el completado.
 */
package org.taskhub.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.taskhub.network.models.MemberResponse
import org.taskhub.network.models.TaskAssignmentResponse
import org.taskhub.network.models.TaskResponse
import org.taskhub.ui.models.TaskActionState
import org.taskhub.ui.theme.*

/**
 * Fila de estado de completado: texto "Completada hoy" / "Pendiente" y,
 * si no está completada y no hay asignaciones, botón "Hecho" con
 * animación de celebración (AnimatedCheckmark + ConfettiOverlay).
 * Maneja internamente el estado [isCompletingTask] y los retrasos de
 * animación (260ms / 0ms si reduce-motion).
 */
@Composable
fun CompletionStatusRow(
    isCompletedToday: Boolean,
    assignments: List<TaskAssignmentResponse>,
    actionState: TaskActionState,
    onCompleteTask: () -> Unit,
    reduceMotion: Boolean,
    effectsOn: Boolean,
    s: (String) -> String
) {
    var isCompletingTask by remember { mutableStateOf(false) }
    LaunchedEffect(actionState) {
        if (actionState is TaskActionState.Error) isCompletingTask = false
    }
    LaunchedEffect(isCompletingTask) {
        if (isCompletingTask) {
            if (!reduceMotion) delay(260)
            onCompleteTask()
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (isCompletedToday) s("task_detail_completed_today") else s("task_detail_status_pending"),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (isCompletedToday) MaterialTheme.colorScheme.primary else MaterialTheme.semanticColors.warning
        )
        if (!isCompletedToday && assignments.isEmpty()) {
            Box {
                if (isCompletingTask) {
                    AnimatedCheckmark(reduceMotion = reduceMotion || !effectsOn)
                } else {
                    Button(
                        onClick = { isCompletingTask = true },
                        enabled = actionState !is TaskActionState.Loading,
                    ) {
                        if (actionState is TaskActionState.Loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text(s("task_detail_mark_done"))
                        }
                    }
                }
                if (isCompletingTask && !reduceMotion && effectsOn) {
                    ConfettiOverlay(modifier = Modifier.matchParentSize())
                }
            }
        }
    }
}

/**
 * Información de quién completó la tarea: nombre, hora, y botón para
 * reasignar (solo admin/owner). Muestra error de reasignación si existe.
 */
@Composable
fun CompletedByInfoRow(
    task: TaskResponse,
    memberMap: Map<String, MemberResponse>,
    reassignState: TaskActionState,
    isAdmin: Boolean,
    onShowChangeDialog: () -> Unit,
    s: (String) -> String
) {
    val completer = task.completedBy?.let { memberMap[it] }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = s("task_detail_done_by").replace("%s", completer?.displayName ?: s("task_detail_someone_in_space")),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = s("task_detail_completed_at").replace("%s", formatDateTime(task.lastCompletedDate!!)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (reassignState is TaskActionState.Error) {
                Text(
                    text = "⚠️ ${reassignState.message}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
        if (isAdmin) {
            TextButton(onClick = onShowChangeDialog) {
                Icon(
                    Icons.Filled.Edit,
                    contentDescription = s("task_detail_change_completer_desc"),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(s("task_detail_change_btn"))
            }
        }
    }
}

/**
 * Diálogo para reasignar quién completó la tarea. Muestra la lista de
 * miembros con RadioButton para seleccionar quién lo hizo realmente.
 * Solo visible cuando [show] es true.
 */
@Composable
fun ChangeCompleterDialog(
    show: Boolean,
    members: List<MemberResponse>,
    currentCompleterId: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    s: (String) -> String
) {
    if (!show) return
    var selectedId by remember { mutableStateOf(currentCompleterId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s("task_detail_who_did_title")) },
        text = {
            Column {
                Text(
                    text = s("task_detail_who_did_hint"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Column(modifier = Modifier.selectableGroup()) {
                    members.forEach { member ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.RadioButton) { selectedId = member.id }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selectedId == member.id,
                                onClick = null
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = member.displayName,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    selectedId?.let { onConfirm(it) }
                    onDismiss()
                },
                enabled = selectedId != null && selectedId != currentCompleterId
            ) {
                Text(s("edit_task_submit"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(s("common_cancel"))
            }
        }
    )
}