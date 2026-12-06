package org.taskhub.ui.models

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.taskhub.network.models.NotificationResponse
import org.taskhub.storage.SettingsStore
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Tests para [NotificationScreenModel]: carga de notificaciones,
 * marcado como leídas y contador de no leídas.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class NotificationScreenModelTest {

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun notification(
        id: String = "n1",
        memberId: String = "m1",
        read: Boolean = false,
        createdAt: Long = 1000L
    ) = NotificationResponse(
        id = id,
        memberId = memberId,
        taskId = "t1",
        title = "Notificación $id",
        message = "Mensaje $id",
        read = read,
        createdAt = createdAt
    )

    private fun newModel(
        repo: FakeFirestoreRepository = FakeFirestoreRepository()
    ) = NotificationScreenModel(
        repo = repo,
        settingsStore = SettingsStore(InMemorySettings())
    )

    // ── Initial state ─────────────────────────────────

    @Test
    fun `initial state is Idle and unreadCount is 0`() = runTest {
        val model = newModel()
        assertIs<NotificationUiState.Idle>(model.uiState.value)
        assertEquals(0, model.unreadCount.value)
    }

    // ── loadNotifications ─────────────────────────────

    @Test
    fun `loadNotifications success publishes notifications and unread count`() = runTest {
        val repo = FakeFirestoreRepository().apply {
            notifications["h1"] = listOf(
                notification(id = "n1", memberId = "m1", read = false, createdAt = 3000),
                notification(id = "n2", memberId = "m1", read = true, createdAt = 2000),
                notification(id = "n3", memberId = "m1", read = false, createdAt = 1000),
                notification(id = "n4", memberId = "m2", read = false, createdAt = 4000) // otro miembro
            )
        }
        val model = newModel(repo)

        model.loadNotifications("h1", "m1")

        val state = model.uiState.value
        assertIs<NotificationUiState.Success>(state)
        assertEquals(3, state.notifications.size, "Solo las de m1 (filtradas)")
        // Ordenadas de más reciente a más antigua
        assertEquals("n1", state.notifications[0].id)
        assertEquals("n3", state.notifications[2].id)
        assertEquals(2, state.unreadCount, "2 no leídas de m1")
        assertEquals(2, model.unreadCount.value, "unreadCount expuesto")
    }

    @Test
    fun `loadNotifications with no notifications for member returns empty`() = runTest {
        val repo = FakeFirestoreRepository().apply {
            notifications["h1"] = listOf(
                notification(id = "n1", memberId = "m2", read = false)
            )
        }
        val model = newModel(repo)

        model.loadNotifications("h1", "m1")

        val state = model.uiState.value
        assertIs<NotificationUiState.Success>(state)
        assertTrue(state.notifications.isEmpty())
        assertEquals(0, state.unreadCount)
    }

    @Test
    fun `loadNotifications error publishes Error`() = runTest {
        val errorRepo = object : FakeFirestoreRepository() {
            override suspend fun getNotifications(householdId: String, limit: Int?): List<NotificationResponse> =
                throw Exception("Network error")
        }
        val model = newModel(errorRepo)

        model.loadNotifications("h1", "m1")

        val state = model.uiState.value
        assertIs<NotificationUiState.Error>(state)
        assertTrue(state.message.isNotBlank())
    }

    // ── markAsRead ────────────────────────────────────

    @Test
    fun `markAsRead updates local state and decrements unreadCount`() = runTest {
        val repo = FakeFirestoreRepository().apply {
            notifications["h1"] = listOf(
                notification(id = "n1", memberId = "m1", read = false),
                notification(id = "n2", memberId = "m1", read = false)
            )
        }
        val model = newModel(repo)

        // First load
        model.loadNotifications("h1", "m1")
        var state = model.uiState.value as NotificationUiState.Success
        assertEquals(2, state.unreadCount)

        // Mark one as read
        model.markAsRead("h1", "n1")

        state = model.uiState.value as NotificationUiState.Success
        assertEquals(1, state.unreadCount, "unreadCount debe bajar a 1")
        assertTrue(state.notifications.find { it.id == "n1" }!!.read, "n1 debe estar marcada como leída")
        assertEquals(1, repo.markAsReadCalls.size)
        assertEquals("n1", repo.markAsReadCalls.first())
    }

    @Test
    fun `markAsRead does nothing when uiState is not Success`() = runTest {
        val repo = FakeFirestoreRepository()
        val model = newModel(repo)

        // State is Idle, markAsRead should be a no-op for local state
        model.markAsRead("h1", "n1")

        // Still Idle, no crash
        assertIs<NotificationUiState.Idle>(model.uiState.value)
    }

    // ── refreshUnreadCount ────────────────────────────

    @Test
    fun `refreshUnreadCount updates unreadCount without touching uiState`() = runTest {
        val repo = FakeFirestoreRepository().apply {
            notifications["h1"] = listOf(
                notification(id = "n1", memberId = "m1", read = false),
                notification(id = "n2", memberId = "m1", read = true)
            )
        }
        val model = newModel(repo)

        // Load first to set state
        model.loadNotifications("h1", "m1")
        assertIs<NotificationUiState.Success>(model.uiState.value)
        assertEquals(1, model.unreadCount.value)

        // Add a new unread notification
        repo.notifications["h1"] = listOf(
            notification(id = "n1", memberId = "m1", read = false),
            notification(id = "n2", memberId = "m1", read = true),
            notification(id = "n3", memberId = "m1", read = false)
        )

        // Refresh just the count
        model.refreshUnreadCount("h1", "m1")

        assertEquals(2, model.unreadCount.value, "unreadCount debe reflejar el nuevo total")
    }

    @Test
    fun `refreshUnreadCount ignores errors gracefully`() = runTest {
        val errorRepo = object : FakeFirestoreRepository() {
            override suspend fun getNotifications(householdId: String, limit: Int?): List<NotificationResponse> =
                throw Exception("Error de red")
        }
        val model = newModel(errorRepo)

        // Should not crash
        model.refreshUnreadCount("h1", "m1")

        // unreadCount stays at initial 0
        assertEquals(0, model.unreadCount.value)
    }
}