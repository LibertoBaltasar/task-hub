/**
 * Tarjeta de una asignación de tarea a un miembro concreto: avatar/rol,
 * fecha límite (resaltada en rojo si está vencida y aún pendiente), insignia
 * de obligatoria y, si ya está completada, puntos otorgados (con distinto
 * color si fue a tiempo o con retraso/penalización).
 */
package org.taskhub.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.taskhub.network.models.MemberResponse
import org.taskhub.network.models.TaskAssignmentResponse
import org.taskhub.ui.i18n.AppStrings
import org.taskhub.ui.theme.*

/**
 * Tarjeta de una asignación de tarea a un miembro concreto: avatar/rol,
 * fecha límite (resaltada en rojo si está vencida y aún pendiente), insignia
 * de obligatoria y, si ya está completada, puntos otorgados (con distinto
 * color si fue a tiempo o con retraso/penalización).
 */
@Composable
fun AssignmentCard(
    assignment: TaskAssignmentResponse,
    member: MemberResponse?,
    now: Long,
    showComplete: Boolean,
    isLoading: Boolean = false,
    isError: Boolean = false,
    onComplete: (() -> Unit)? = null
) {
    val appSettings = LocalAppSettings.current
    val s = { key: String -> AppStrings.get(key, appSettings.currentLanguage) }

    // Celebración del botón "Hecho" de la asignación (delight fase 2, §2.5):
    // mismo patrón que el botón de nivel-tarea. AssignmentCard no navega
    // atrás, así que aquí sí se ve completo el ciclo check+confeti sin
    // retraso adicional de navegación.
    val reduceMotion = shouldReduceMotion()
    val effectsOn = effectsEnabled(EffectCategory.EFFECTS)
    var isCompleting by remember(assignment.id) { mutableStateOf(false) }
    LaunchedEffect(isError) {
        if (isError) isCompleting = false
    }
    LaunchedEffect(isCompleting) {
        if (isCompleting) {
            if (!reduceMotion) delay(260)
            onComplete?.invoke()
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Member avatar/info
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    UserAvatar(
                        avatarUrl = member?.avatarUrl,
                        fallbackEmoji = defaultRoleEmoji(member?.role ?: ""),
                        displayName = member?.displayName ?: "",
                        contentDescription = member?.displayName ?: "",
                        size = 32.dp,
                        backgroundColor = if (member?.role == "admin") MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (member?.role == "admin") s("ranking_role_admin") else s("member_role_child_full"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = member?.displayName ?: assignment.memberId.take(8),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(Modifier.height(4.dp))

                // Due date
                if (assignment.dueDate > 0) {
                    val isOverdue = now > assignment.dueDate
                    Text(
                        text = s("task_detail_due_at").replace("%s", formatDateTime(assignment.dueDate)),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isOverdue && showComplete)
                            MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Mandatory badge
                if (assignment.mandatory) {
                    Text(
                        text = s("task_detail_mandatory_badge"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.semanticColors.warning
                    )
                }

                // Completion info
                if (assignment.status == "completed") {
                    val pts = assignment.pointsAwarded ?: 0
                    val onTime = assignment.onTime ?: true
                    Text(
                        text = if (onTime) s("task_detail_on_time_pts").replace("%d", pts.toString())
                        else s("task_detail_late_pts").replace("%d", pts.toString()),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (onTime) MaterialTheme.colorScheme.primary else MaterialTheme.semanticColors.warning
                    )
                    if (assignment.completedAt != null) {
                        Text(
                            text = s("task_detail_completed_at").replace("%s", formatDateTime(assignment.completedAt!!)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Complete button
            if (showComplete && onComplete != null) {
                Box {
                    if (isCompleting) {
                        AnimatedCheckmark(reduceMotion = reduceMotion || !effectsOn)
                    } else {
                        Button(
                            onClick = { isCompleting = true },
                            enabled = !isLoading
                        ) {
                            if (isLoading) {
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
                    if (isCompleting && !reduceMotion && effectsOn) {
                        ConfettiOverlay(modifier = Modifier.matchParentSize())
                    }
                }
            } else if (assignment.status == "completed") {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "✅",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }
    }
}