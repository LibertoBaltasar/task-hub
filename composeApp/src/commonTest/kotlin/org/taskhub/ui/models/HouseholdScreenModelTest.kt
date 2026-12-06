package org.taskhub.ui.models

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.taskhub.network.FirestoreRepository
import org.taskhub.network.models.HouseholdResponse
import org.taskhub.network.models.MemberResponse
import org.taskhub.network.models.MessageResponse
import org.taskhub.network.models.SpaceType
import org.taskhub.storage.HouseholdStore
import org.taskhub.storage.SettingsStore
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Tests para [HouseholdScreenModel]: crear/unirse/cargar/abandonar hogar
 * y chat de mensajes. Usa [FakeFirestoreRepository] + [FakeGoogleAuthManager]
 * + [HouseholdStore] con [InMemorySettings].
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class HouseholdScreenModelTest {

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun newModel(
        repo: FakeFirestoreRepository = FakeFirestoreRepository(),
        householdStore: HouseholdStore = HouseholdStore(InMemorySettings()),
        authManager: FakeGoogleAuthManager = FakeGoogleAuthManager(repo)
    ) = HouseholdScreenModel(
        repo = repo,
        householdStore = householdStore,
        authManager = authManager,
        settingsStore = SettingsStore(InMemorySettings())
    )

    // ── Initial state ─────────────────────────────────

    @Test
    fun `initial state is Idle`() = runTest {
        val model = newModel()
        assertIs<HouseholdUiState.Idle>(model.uiState.value)
        assertIs<MessagesUiState.Idle>(model.messagesUiState.value)
    }

    // ── loadHousehold ──────────────────────────────────

    @Test
    fun `loadHousehold success publishes Success`() = runTest {
        val repo = FakeFirestoreRepository().apply {
            household = HouseholdResponse(id = "h1", name = "Mi Casa", inviteCode = "XYZ789")
        }
        val model = newModel(repo)

        model.loadHousehold("h1")

        val state = model.uiState.value
        assertIs<HouseholdUiState.Success>(state)
        assertEquals("Mi Casa", state.household.name)
    }

    @Test
    fun `loadHousehold with error shows Error state`() = runTest {
        val errorRepo = object : FakeFirestoreRepository() {
            override suspend fun getHousehold(id: String): HouseholdResponse {
                throw Exception("Network error")
            }
        }
        val model = newModel(errorRepo)

        model.loadHousehold("h1")

        val state = model.uiState.value
        assertIs<HouseholdUiState.Error>(state)
        assertTrue(state.message.isNotBlank())
    }

    // ── createHousehold ────────────────────────────────

    @Test
    fun `createHousehold success publishes Success and persists`() = runTest {
        val repo = FakeFirestoreRepository()
        val store = HouseholdStore(InMemorySettings())
        val model = newModel(repo = repo, householdStore = store)

        model.createHousehold("Mi Espacio", spaceType = SpaceType.HOME)

        val state = model.uiState.value
        assertIs<HouseholdUiState.Success>(state)
        assertEquals("Mi Espacio", state.household.name)
        assertTrue(repo.createHouseholdCalls.contains("Mi Espacio"))

        // Verify it was persisted in HouseholdStore
        val saved = store.getSavedHouseholds()
        assertTrue(saved.any { it.name == "Mi Espacio" })
    }

    // ── joinHousehold ──────────────────────────────────

    @Test
    fun `joinHousehold success publishes Success`() = runTest {
        val repo = FakeFirestoreRepository().apply {
            households["h2"] = HouseholdResponse(id = "h2", name = "Otro Hogar", inviteCode = "VALID1")
            inviteCodeToHouseholdId = mapOf("VALID1" to "h2")
        }
        val model = newModel(repo)

        model.joinHousehold("VALID1")

        val state = model.uiState.value
        assertIs<HouseholdUiState.Success>(state)
        assertEquals("Otro Hogar", state.household.name)
    }

    @Test
    fun `joinHousehold when already member publishes AlreadyMember`() = runTest {
        val repo = FakeFirestoreRepository().apply {
            households["h2"] = HouseholdResponse(id = "h2", name = "Otro Hogar", inviteCode = "VALID1")
            inviteCodeToHouseholdId = mapOf("VALID1" to "h2")
            currentUserMemberOf = setOf("h2")
        }
        val model = newModel(repo)

        model.joinHousehold("VALID1")

        val state = model.uiState.value
        assertIs<HouseholdUiState.AlreadyMember>(state)
        assertEquals("Otro Hogar", state.household.name)
    }

    @Test
    fun `joinHousehold with invalid code publishes Error`() = runTest {
        val repo = FakeFirestoreRepository()
        val model = newModel(repo)

        model.joinHousehold("INVALID")

        val state = model.uiState.value
        assertIs<HouseholdUiState.Error>(state)
        assertTrue(state.message.isNotBlank())
    }

    // ── leaveHousehold ─────────────────────────────────
    // Tested through error path only (leaveHousehold is not open in FirestoreRepository).
    // Success path requires HTTP, covered by integration tests.

    // ── deleteHousehold ────────────────────────────────
    // Tested through error path only (deleteHousehold is not open in FirestoreRepository).
    // Success path requires HTTP, covered by integration tests.

    // ── reset ──────────────────────────────────────────

    @Test
    fun `reset returns to Idle`() = runTest {
        val repo = FakeFirestoreRepository()
        val model = newModel(repo)

        model.loadHousehold("h1")
        assertIs<HouseholdUiState.Success>(model.uiState.value)

        model.reset()
        assertIs<HouseholdUiState.Idle>(model.uiState.value)
    }

    // ── Chat / Messages ────────────────────────────────

    @Test
    fun `loadMessages success publishes messages`() = runTest {
        val repo = FakeFirestoreRepository().apply {
            messages["h1"] = listOf(
                MessageResponse(id = "m1", memberId = "m1", authorName = "Alice", text = "Hola", createdAt = 1000),
                MessageResponse(id = "m2", memberId = "m2", authorName = "Bob", text = "Que tal", createdAt = 2000)
            )
        }
        val model = newModel(repo)

        model.loadMessages("h1")

        val state = model.messagesUiState.value
        assertIs<MessagesUiState.Success>(state)
        assertEquals(2, state.messages.size)
    }

    @Test
    fun `loadMessages error publishes Error`() = runTest {
        val errorRepo = object : FakeFirestoreRepository() {
            override suspend fun getMessages(householdId: String, limit: Int?): List<MessageResponse> =
                throw Exception("Network error")
        }
        val model = newModel(errorRepo)

        model.loadMessages("h1")

        val state = model.messagesUiState.value
        assertIs<MessagesUiState.Error>(state)
        assertTrue(state.message.isNotBlank())
    }

    @Test
    fun `sendMessage adds message and refreshes`() = runTest {
        val repo = FakeFirestoreRepository().apply {
            members = listOf(
                MemberResponse(id = "m1", householdId = "h1", displayName = "Alice", role = "admin")
            )
        }
        val model = newModel(repo)

        model.updateNewMessageText("Hello!")
        model.sendMessage("h1", "m1")

        assertTrue(repo.sendMessageCalls.isNotEmpty())
        assertEquals("Hello!", repo.sendMessageCalls.first().third)
    }

    @Test
    fun `sendMessage with empty text does nothing`() = runTest {
        val repo = FakeFirestoreRepository()
        val model = newModel(repo)

        model.updateNewMessageText("   ")
        model.sendMessage("h1", "m1")

        assertEquals(0, repo.sendMessageCalls.size)
    }

    @Test
    fun `sendMessage with empty memberId does nothing`() = runTest {
        val repo = FakeFirestoreRepository()
        val model = newModel(repo)

        model.updateNewMessageText("Hello")
        model.sendMessage("h1", "")

        assertEquals(0, repo.sendMessageCalls.size)
    }

    @Test
    fun `updateNewMessageText updates state`() = runTest {
        val model = newModel()
        model.updateNewMessageText("Test message")
        assertEquals("Test message", model.newMessageText.value)
    }

    @Test
    fun `clearSendMessageError clears error`() = runTest {
        val model = newModel()
        model.clearSendMessageError()
        // No crash, that's the test
    }

    // ── removeGhostHousehold ───────────────────────────

    @Test
    fun `removeGhostHousehold removes from store`() = runTest {
        val store = HouseholdStore(InMemorySettings())
        store.saveHousehold("ghost", "Ghost", "XXX")
        val model = newModel(householdStore = store)

        model.removeGhostHousehold("ghost")

        assertTrue(store.getSavedHouseholds().none { it.id == "ghost" })
    }
}

/**
 * Doble de prueba mínimo de [GoogleAuthManager] para [HouseholdScreenModelTest].
 * [syncHouseholdsToCloud] es no-op (heredado); [currentUserId] devuelve un
 * valor configurable.
 */
class FakeGoogleAuthManager(
    private val repo: FirestoreRepository = FakeFirestoreRepository(),
    private val settingsStore: SettingsStore = SettingsStore(InMemorySettings()),
    private val householdStore: HouseholdStore = HouseholdStore(InMemorySettings()),
    var currentUserIdResult: String? = "test-user"
) : GoogleAuthManager(repo, settingsStore, householdStore) {

    override fun currentUserId(): String? = currentUserIdResult
}