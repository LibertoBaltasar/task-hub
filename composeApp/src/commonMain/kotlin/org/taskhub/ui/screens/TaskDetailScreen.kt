/**
 * Pantalla de detalle de una tarea: info, checklist de subtareas,
 * asignaciones pendientes/completadas, estado de sincronización con Google
 * Calendar y comentarios. Usa [org.taskhub.ui.models.TaskScreenModel] para
 * completar/reasignar/borrar y [org.taskhub.ui.models.TaskCommentsScreenModel]
 * para los comentarios. Se navega aquí desde las listas de tareas
 * ([TaskListScreen], [CalendarScreen], [HomeScreen]); desde aquí se navega a
 * [EditTaskScreen].
 */
package org.taskhub.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.koin.koinScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.koin.compose.koinInject
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.taskhub.network.TaskListRules
import org.taskhub.network.models.TaskAssignmentResponse
import org.taskhub.network.models.MemberResponse
import org.taskhub.ui.models.*
import org.taskhub.ui.components.AchievementToast
import org.taskhub.ui.components.AnimatedCounter
import org.taskhub.ui.components.AssignmentCard
import org.taskhub.ui.components.CalendarSyncStatus
import org.taskhub.ui.components.CalendarSyncStatusCard
import org.taskhub.ui.components.BadgeTone
import org.taskhub.ui.components.ChangeCompleterDialog
import org.taskhub.ui.components.CommentCard
import org.taskhub.ui.components.CommentErrorBanner
import org.taskhub.ui.components.CommentInputRow
import org.taskhub.ui.components.CommentsErrorMessage
import org.taskhub.ui.components.CommentsLoadingIndicator
import org.taskhub.ui.components.CompletedByInfoRow
import org.taskhub.ui.components.CompletionStatusRow
import org.taskhub.ui.components.DestructiveConfirmDialog
import org.taskhub.ui.components.EffectCategory
import org.taskhub.ui.components.ExpandableSectionHeader
import org.taskhub.ui.components.LocalAppSettings
import org.taskhub.ui.components.NoAssignmentsCard
import org.taskhub.ui.components.NoCommentsCard
import org.taskhub.ui.components.PendingAssignmentsHeader
import org.taskhub.ui.components.StatChip
import org.taskhub.ui.components.StatusDot
import org.taskhub.ui.components.SubtaskRow
import org.taskhub.ui.components.TaskHubTopBar
import org.taskhub.ui.components.TaskInfoCard
import org.taskhub.ui.components.effectsEnabled
import org.taskhub.ui.components.rememberHouseholdName
import org.taskhub.ui.components.shouldReduceMotion
import org.taskhub.ui.components.taskHubTextFieldColors
import org.taskhub.ui.i18n.AppStrings
import org.taskhub.ui.theme.*

// ────────────────────────────────────────────────────────────
//  TaskDetailScreen
// ────────────────────────────────────────────────────────────

/**
 * Pantalla de detalle de la tarea [taskId] dentro del hogar [householdId].
 * Determina localmente si el usuario actual es admin/owner (necesario para
 * habilitar reasignar quién completó la tarea, ya que eso mueve puntos entre
 * miembros — restricción reflejada también en `firestore.rules`) y navega
 * hacia atrás automáticamente al completar/borrar la tarea con éxito.
 */
data class TaskDetailScreen(
    val householdId: String,
    val taskId: String
) : Screen {

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val model = koinScreenModel<TaskScreenModel>()
        val commentsModel = koinScreenModel<TaskCommentsScreenModel>()
        // Solo para la sección "Puntuación" (recompensas disponibles) — carga
        // perezosa bajo demanda, ver LaunchedEffect(pointsExpanded) en
        // TaskDetailContent (diseño v2, fase 2, decisión 7).
        val memberModel = koinScreenModel<MemberScreenModel>()
        val authManager = koinInject<GoogleAuthManager>()
        val coroutineScope = rememberCoroutineScope()
        val appSettings = LocalAppSettings.current
        val s = { key: String -> AppStrings.get(key, appSettings.currentLanguage) }
        val detailState by model.detailState.collectAsState()
        val actionState by model.actionState.collectAsState()
        val reassignState by model.reassignState.collectAsState()
        val currentMemberId by model.currentMemberId.collectAsState()
        val calendarActionState by model.calendarActionState.collectAsState()
        val myAssignment by model.myAssignment.collectAsState()
        val commentsState by commentsModel.commentsState.collectAsState()
        val newCommentText by commentsModel.newCommentText.collectAsState()
        val sendCommentError by commentsModel.sendCommentError.collectAsState()
        val rewardState by memberModel.rewardState.collectAsState()
        val newlyUnlockedAchievement by model.newlyUnlockedAchievement.collectAsState()

        val householdModel = koinScreenModel<HouseholdScreenModel>()
        val householdName = rememberHouseholdName(householdId, householdModel)

        var isLinkingCalendar by remember { mutableStateOf(false) }
        var showDeleteDialog by remember { mutableStateOf(false) }

        // El owner del hogar (quien lo creó) es siempre "de confianza" para
        // reasignar completados, igual que isTrusted(hid) en firestore.rules,
        // independientemente de qué rol se auto-asignara al crear su propio
        // perfil — ver el mismo fix en HouseholdScreen.kt.
        var isOwner by remember { mutableStateOf(false) }
        LaunchedEffect(householdId) {
            // best-effort: si falla, isOwner se queda en false (solo se pierde
            // el atajo de "owner", el rol "admin" normal sigue igual) — ver
            // FirestoreRepository.isHouseholdOwner.
            isOwner = model.isHouseholdOwner(householdId)
        }

        LaunchedEffect(taskId) {
            model.resetActionState()
            model.loadTaskDetail(householdId, taskId)
            commentsModel.loadComments(householdId, taskId)
        }

        // Delete confirmation dialog
        if (showDeleteDialog) {
            DestructiveConfirmDialog(
                title = s("task_detail_delete_title"),
                text = s("task_detail_delete_confirm"),
                s = s,
                onDismiss = { showDeleteDialog = false },
                onConfirm = {
                    showDeleteDialog = false
                    model.deleteTask(householdId, taskId)
                }
            )
        }

        // Watch for complete/delete success and navigate back. El pop() se
        // retrasa 260ms (0ms si reduce-motion) para dar tiempo a ver el check
        // + confeti del botón "Hecho" antes de salir de la pantalla — sin
        // este retraso la animación nunca llegaría a verse (delight fase 2,
        // §2.5).
        val reduceMotionNav = shouldReduceMotion()
        LaunchedEffect(actionState) {
            if (actionState is TaskActionState.Success && !showDeleteDialog) {
                // Refresh list state before going back so the
                // completed instance disappears from the pending list
                model.loadTasks(householdId)
                if (!reduceMotionNav) delay(260)
                navigator.pop()
            }
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top bar
                TaskHubTopBar(
                    title = s("task_detail_title"),
                    subtitle = householdName,
                    onBack = { navigator.pop() },
                    actions = {
                        // Panel v16 (2026-09-24, hallazgo I12): sin `enabled`,
                        // ambos iconos seguían pulsables mientras se borraba
                        // la tarea de forma asíncrona — tocar "Editar" abría
                        // una tarea a punto de desaparecer, y un segundo toque
                        // en "Borrar" reintentaba sobre un documento ya
                        // borrado, en ambos casos con un error de red confuso
                        // en vez de bloquear la interacción de origen.
                        IconButton(
                            enabled = actionState !is TaskActionState.Loading,
                            onClick = {
                                val state = detailState
                                if (state is TaskDetailUiState.Success) {
                                    navigator.push(EditTaskScreen(householdId, state.task))
                                }
                            }
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = s("task_detail_edit_content_desc"))
                        }
                        IconButton(
                            enabled = actionState !is TaskActionState.Loading,
                            onClick = { showDeleteDialog = true }
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = s("common_delete"))
                        }
                    }
                )

                when (val state = detailState) {
                    is TaskDetailUiState.Loading -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    }

                    is TaskDetailUiState.Success -> {
                        val memberMap = state.members.associateBy { it.id }
                        val isGoogleLinked = model.hasGoogleLinked()
                        val isCalendarSyncEnabled = model.isCalendarSyncEnabled()
                        // Reasignar quién hizo una tarea mueve puntos entre miembros:
                        // gateado a admin/owner tanto aquí como en firestore.rules
                        // (ver el `update` de households/{hid}/tasks/{tid}).
                        val isAdmin = memberMap[currentMemberId]?.role == "admin" || isOwner
                        TaskDetailContent(
                            task = state.task,
                            assignments = state.assignments,
                            memberMap = memberMap,
                            currentMemberId = currentMemberId,
                            actionState = actionState,
                            reassignState = reassignState,
                            isAdmin = isAdmin,
                            commentsState = commentsState,
                            newCommentText = newCommentText,
                            sendCommentError = sendCommentError,
                            onDismissSendCommentError = { commentsModel.clearSendCommentError() },
                            s = s,
                            myAssignment = myAssignment,
                            rewardState = rewardState,
                            onExpandPoints = { memberModel.loadRewards(householdId) },
                            onViewAllRewards = {
                                navigator.push(ExploreScreen(householdId, currentMemberId ?: "", initialTab = 2))
                            },
                            isGoogleLinked = isGoogleLinked,
                            isCalendarSyncEnabled = isCalendarSyncEnabled,
                            isLinkingCalendar = isLinkingCalendar,
                            calendarActionState = calendarActionState,
                            onCommentTextChange = { commentsModel.setNewCommentText(it) },
                            onAddComment = {
                                commentsModel.addComment(householdId, taskId, currentMemberId)
                            },
                            onCompleteTask = {
                                model.completeTask(
                                    householdId = householdId,
                                    taskId = taskId
                                )
                            },
                            onComplete = { assignmentId, assignment ->
                                model.completeAssignment(
                                    householdId = householdId,
                                    taskId = taskId,
                                    task = state.task,
                                    assignmentId = assignmentId,
                                    assignment = assignment
                                )
                            },
                            onChangeCompletedBy = { memberId ->
                                model.reassignTaskCompletion(
                                    householdId = householdId,
                                    taskId = taskId,
                                    taskPoints = state.task.points,
                                    newMemberId = memberId
                                )
                            },
                            onToggleSubtask = { subtaskId ->
                                model.toggleSubtask(householdId, taskId, subtaskId)
                            },
                            onSyncCalendarNow = {
                                model.syncTaskToCalendarNow(householdId, state.task)
                            },
                            onLinkCalendar = {
                                isLinkingCalendar = true
                                coroutineScope.launch {
                                    val linked = authManager.linkCalendar()
                                    isLinkingCalendar = false
                                    if (linked) {
                                        model.setCalendarSyncEnabled(true)
                                    } else {
                                        // Antes fallaba en silencio: solo se apagaba el
                                        // spinner y volvía a "No vinculado" sin ninguna
                                        // pista de si el usuario canceló o hubo un fallo
                                        // real — reutiliza la misma tarjeta de error que
                                        // ya usa "Sincronizar ahora".
                                        model.setCalendarLinkError(s("calendar_link_error"))
                                    }
                                    model.loadTaskDetail(householdId, taskId)
                                }
                            },
                            onEnableCalendarSync = {
                                model.setCalendarSyncEnabled(true)
                                model.loadTaskDetail(householdId, taskId)
                            }
                        )
                    }

                    is TaskDetailUiState.Error -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = s("error_icon_content_desc"),
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = state.message,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                                Spacer(modifier = Modifier.height(16.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    // Panel v17 (hallazgo MENOR de UX): si el
                                    // error persiste (p.ej. tarea borrada por
                                    // otro miembro, o deep link a un ID
                                    // inexistente), "Reintentar" vuelve a
                                    // fallar indefinidamente — se añade una
                                    // salida explícita en el propio cuerpo del
                                    // error, no solo la flecha del topbar.
                                    OutlinedButton(onClick = { navigator.pop() }) {
                                        Text(s("tasks_back"))
                                    }
                                    Button(onClick = { model.loadTaskDetail(householdId, taskId) }) {
                                        Text(s("tasks_retry"))
                                    }
                                }
                            }
                        }
                    }

                    is TaskDetailUiState.Idle -> {}
                }
            }

            AchievementToast(
                achievement = newlyUnlockedAchievement,
                onDismissed = { model.clearNewlyUnlockedAchievement() },
                modifier = Modifier.align(Alignment.TopCenter)
            )
            }
        }
    }
}

// ────────────────────────────────────────────────────────────
//  TaskDetailContent (simplified — no instances)
// ────────────────────────────────────────────────────────────

/**
 * Cuerpo de la pantalla de detalle (contenido puro, sin acceder a
 * ScreenModels): tarjeta de info de la tarea, estado de completado de hoy,
 * sincronización con Calendar, checklist de subtareas, listas de
 * asignaciones pendientes/completadas y sección de comentarios. Todas las
 * acciones se exponen como callbacks para que [TaskDetailScreen] las conecte
 * con los ScreenModels correspondientes.
 */
@Composable
private fun TaskDetailContent(
    task: org.taskhub.network.models.TaskResponse,
    assignments: List<TaskAssignmentResponse>,
    memberMap: Map<String, MemberResponse>,
    currentMemberId: String? = null,
    actionState: TaskActionState,
    reassignState: TaskActionState = TaskActionState.Idle,
    isAdmin: Boolean = false,
    commentsState: CommentsUiState,
    newCommentText: String,
    sendCommentError: String? = null,
    onDismissSendCommentError: () -> Unit = {},
    s: (String) -> String = { it },
    myAssignment: TaskAssignmentResponse? = null,
    rewardState: RewardUiState = RewardUiState.Idle,
    onExpandPoints: () -> Unit = {},
    onViewAllRewards: () -> Unit = {},
    isGoogleLinked: Boolean = false,
    isCalendarSyncEnabled: Boolean = false,
    isLinkingCalendar: Boolean = false,
    calendarActionState: TaskScreenModel.CalendarActionState = TaskScreenModel.CalendarActionState.Idle,
    onCommentTextChange: (String) -> Unit,
    onAddComment: () -> Unit,
    onCompleteTask: () -> Unit,
    onComplete: (String, TaskAssignmentResponse) -> Unit,
    onChangeCompletedBy: (String) -> Unit,
    onToggleSubtask: (String) -> Unit,
    onSyncCalendarNow: () -> Unit = {},
    onLinkCalendar: () -> Unit = {},
    onEnableCalendarSync: () -> Unit = {}
) {
    val now = Clock.System.now().toEpochMilliseconds()
    val pendingAssignments = assignments.filter { it.status == "assigned" }
    val completedAssignments = assignments.filter { it.status == "completed" }

    val tz = TimeZone.currentSystemDefault()
    val today = Clock.System.now().toLocalDateTime(tz).date
    val isCompletedToday = task.lastCompletedDate != null && run {
        val lcdDate = kotlinx.datetime.Instant.fromEpochMilliseconds(task.lastCompletedDate!!).toLocalDateTime(tz).date
        lcdDate == today
    }

    val reduceMotion = shouldReduceMotion()
    val effectsOn = effectsEnabled(EffectCategory.EFFECTS)

    // Estado para el diálogo "¿quién ha hecho la tarea?" (editar quién la completó).
    var showChangeWhoDialog by remember { mutableStateOf(false) }
    // "Otros" agrupa Calendar + Asignaciones completadas + Comentarios: contenido
    // secundario/infrecuente, plegado por defecto (diseño v2, fase 1).
    var otrosExpanded by remember { mutableStateOf(false) }

    // "Puntuación": plegada por defecto, con teaser en la cabecera. Al
    // expandirla por primera vez se dispara la carga de recompensas (coste de
    // red aceptado solo para quien realmente abre la sección — diseño v2,
    // fase 2, decisión 7).
    var pointsExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(pointsExpanded) {
        if (pointsExpanded) onExpandPoints()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Action state feedback
        if (actionState is TaskActionState.Error) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = s("error_icon_content_desc"),
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = actionState.message,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
        }

        // ── Task info card ──
        item {
            TaskInfoCard(task = task, s = s)
        }

        // ── Subtasks checklist ──
        if (task.subtasks.isNotEmpty()) {
            item {
                val completedCount = task.subtasks.count { it.completed }
                Text(
                    text = s("task_detail_checklist_header")
                        .replace("%1", completedCount.toString())
                        .replace("%2", task.subtasks.size.toString()),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = s("create_task_section_checklist_hint"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(task.subtasks, key = { it.id }) { st ->
                SubtaskRow(
                    text = st.text,
                    completed = st.completed,
                    onToggle = { onToggleSubtask(st.id) },
                    s = s
                )
            }
        }

        // ── Puntuación (NUEVA, diseño v2 fase 2) ──
        // Plegada con teaser en la cabecera (visible aunque esté plegada);
        // al expandir explica cómo se ganan los puntos, traslada aquí la
        // penalización (antes en la tarjeta de info) y muestra el saldo del
        // usuario actual (sin petición nueva) + hasta 3 recompensas
        // canjeables (carga perezosa, ver LaunchedEffect(pointsExpanded)).
        item {
            ExpandableSectionHeader(
                expanded = pointsExpanded,
                onToggle = { pointsExpanded = !pointsExpanded },
                chevronTint = MaterialTheme.colorScheme.primary
            ) {
                Text(
                    text = "${s("task_detail_points_section")} · ${task.points} ${s("transfer_points_suffix")}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (pointsExpanded) {
            item {
                Text(
                    text = s("task_detail_points_how_it_works"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = s("task_detail_points_earn_desc").replace("%d", task.points.toString()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                // Penalización por retraso — trasladada aquí desde la tarjeta
                // de info (mismas claves i18n, ninguna nueva).
                if (task.penaltyMode != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = s("create_task_penalty_section"),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold
                    )
                    val penaltyDesc = when (task.penaltyMode) {
                        "fixed" -> s("task_detail_penalty_fixed_desc")
                            .replace("%1", task.penaltyValue.toString())
                            .replace("%2", intervalLabel(task.penaltyInterval, s))
                        "percentage" -> s("task_detail_penalty_percent_desc")
                            .replace("%1", task.penaltyValue.toString())
                            .replace("%2", intervalLabel(task.penaltyInterval, s))
                        else -> ""
                    }
                    Text(
                        text = penaltyDesc,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (task.penaltyMax > 0) {
                        Text(
                            text = s("task_detail_penalty_max_desc").replace("%d", task.penaltyMax.toString()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // ── Tu saldo (memberMap ya cargado — sin petición nueva) ──
            item {
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = s("task_detail_points_your_balance"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                val memberPoints = memberMap[currentMemberId]?.totalPoints ?: 0
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "⭐ ",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    AnimatedCounter(
                        value = memberPoints,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = " ${s("transfer_points_suffix")}",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            // ── Recompensas disponibles (carga perezosa vía onExpandPoints) ──
            item {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = s("task_detail_points_rewards_header"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            when (val rState = rewardState) {
                is RewardUiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }

                is RewardUiState.Success -> {
                    val memberPoints = memberMap[currentMemberId]?.totalPoints ?: 0
                    if (rState.rewards.isEmpty()) {
                        item {
                            Text(
                                text = s("task_detail_points_rewards_empty"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        val topRewards = rState.rewards.sortedBy { it.cost }.take(3)
                        items(topRewards, key = { it.id }) { reward ->
                            val canAfford = memberPoints >= reward.cost
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .alpha(if (canAfford) 1f else 0.5f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(text = reward.icon, style = MaterialTheme.typography.titleLarge)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = reward.title,
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = "⭐ ${reward.cost}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                is RewardUiState.Error -> {
                    item {
                        Text(
                            text = "⚠️ ${rState.message}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                is RewardUiState.Idle -> {}
            }

            item {
                TextButton(onClick = onViewAllRewards) {
                    Text(s("task_detail_points_view_all_rewards"))
                }
            }
        }

        // ── Completion status ──
        item {
            CompletionStatusRow(
                isCompletedToday = isCompletedToday,
                assignments = assignments,
                actionState = actionState,
                onCompleteTask = onCompleteTask,
                reduceMotion = reduceMotion,
                effectsOn = effectsOn,
                s = s
            )
        }

        if (isCompletedToday) {
            item {
                CompletedByInfoRow(
                    task = task,
                    memberMap = memberMap,
                    reassignState = reassignState,
                    isAdmin = isAdmin,
                    onShowChangeDialog = { showChangeWhoDialog = true },
                    s = s
                )
            }
        }

        // ── Pending assignments ──
        if (pendingAssignments.isNotEmpty()) {
            item {
                PendingAssignmentsHeader(count = pendingAssignments.size, s = s)
            }
        }

        if (pendingAssignments.isEmpty()) {
            item {
                NoAssignmentsCard(
                    hasCompletedAssignments = completedAssignments.isNotEmpty(),
                    s = s
                )
            }
        } else {
            items(pendingAssignments, key = { it.id }) { assignment ->
                val member = memberMap[assignment.memberId]
                AssignmentCard(
                    assignment = assignment,
                    member = member,
                    now = now,
                    showComplete = TaskListRules.canComplete(
                        assignment = assignment,
                        currentMemberId = currentMemberId,
                        isAdmin = isAdmin
                    ),
                    isLoading = actionState is TaskActionState.Loading,
                    isError = actionState is TaskActionState.Error,
                    onComplete = { onComplete(assignment.id, assignment) }
                )
            }
        }

        // ── "Otros": sincronización Calendar + asignaciones completadas +
        // comentarios — contenido secundario/infrecuente, plegado por defecto
        // (diseño v2, fase 1, ítem 4).
        item {
            val otrosHasError = calendarActionState is TaskScreenModel.CalendarActionState.Error ||
                sendCommentError != null
            ExpandableSectionHeader(
                expanded = otrosExpanded,
                onToggle = { otrosExpanded = !otrosExpanded },
                chevronTint = MaterialTheme.colorScheme.primary
            ) {
                Text(
                    text = s("task_detail_other_section"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                if (!otrosExpanded && otrosHasError) {
                    StatusDot(color = MaterialTheme.colorScheme.error, size = 8.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                }
            }
        }

        if (otrosExpanded) {
            // ── Google Calendar sync status ──
            item {
                val calendarStatus = when {
                    myAssignment == null || myAssignment.dueDate <= 0 -> CalendarSyncStatus.NoDueDate
                    myAssignment.googleEventId != null -> CalendarSyncStatus.Synced
                    !isGoogleLinked -> CalendarSyncStatus.NotLinked
                    !isCalendarSyncEnabled -> CalendarSyncStatus.SyncDisabled
                    else -> CalendarSyncStatus.Pending
                }
                CalendarSyncStatusCard(
                    status = calendarStatus,
                    calendarActionState = calendarActionState,
                    isLinkingCalendar = isLinkingCalendar,
                    s = s,
                    onSyncNow = onSyncCalendarNow,
                    onLinkAccount = onLinkCalendar,
                    onEnableSync = onEnableCalendarSync
                )
            }

            // ── Completed assignments ──
            if (completedAssignments.isNotEmpty()) {
                item {
                    Text(
                        text = s("task_detail_completed_header").replace("%d", completedAssignments.size.toString()),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                items(completedAssignments, key = { it.id }) { assignment ->
                    val member = memberMap[assignment.memberId]
                    AssignmentCard(
                        assignment = assignment,
                        member = member,
                        now = now,
                        showComplete = false
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(32.dp)) }

            // ── Comments section ──
            item {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = s("task_detail_comments_title"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (sendCommentError != null) {
                item {
                    CommentErrorBanner(
                        errorMessage = sendCommentError,
                        onDismiss = onDismissSendCommentError,
                        s = s
                    )
                }
            }

            item {
                CommentInputRow(
                    text = newCommentText,
                    onTextChange = onCommentTextChange,
                    onSend = onAddComment,
                    s = s
                )
            }

            when (commentsState) {
                is CommentsUiState.Loading -> {
                    item { CommentsLoadingIndicator() }
                }

                is CommentsUiState.Success -> {
                    if (commentsState.comments.isEmpty()) {
                        item { NoCommentsCard(s = s) }
                    } else {
                        items(commentsState.comments, key = { it.id }) { comment ->
                            CommentCard(
                                authorName = comment.authorName,
                                text = comment.text,
                                createdAt = comment.createdAt,
                                s = s
                            )
                        }
                    }
                }

                is CommentsUiState.Error -> {
                    item {
                        CommentsErrorMessage(message = commentsState.message, s = s)
                    }
                }

                is CommentsUiState.Idle -> {}
            }

            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
    }

    // ── Diálogo: cambiar quién ha hecho la tarea ──
    ChangeCompleterDialog(
        show = showChangeWhoDialog,
        members = memberMap.values.toList(),
        currentCompleterId = task.completedBy,
        onDismiss = { showChangeWhoDialog = false },
        onConfirm = { memberId ->
            onChangeCompletedBy(memberId)
        },
        s = s
    )
}

// ── Helpers (solo intervalLabel se usa en la sección Puntuación) ──

private fun intervalLabel(interval: String, s: (String) -> String): String = when (interval) {
    "week" -> s("task_detail_interval_week")
    "month" -> s("task_detail_interval_month")
    else -> s("task_detail_interval_day")
}
