package org.taskhub.ui.models

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.taskhub.network.models.UserProfile
import org.taskhub.storage.SettingsStore
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Tests para [ProfileScreenModel]: carga de perfil propio y ajeno,
 * guardado de perfil y estados de error.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ProfileScreenModelTest {

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /**
     * Creates a [ProfileScreenModel] with a shared [SettingsStore] across
     * the repo and the model, so that [repo.getLocalId] (which reads the
     * FirestoreClient's settings) returns a non-null google UID.
     *
     * When passing a custom [repo], it must be created with the same
     * [settingsStore] to keep getLocalId working.
     */
    private fun newModel(
        settingsStore: SettingsStore = SettingsStore(InMemorySettings()),
        repo: FakeFirestoreRepository = FakeFirestoreRepository(settingsStore = settingsStore)
    ): ProfileScreenModel {
        settingsStore.setGoogleAuth("user1", null)
        return ProfileScreenModel(
            repo = repo,
            settingsStore = settingsStore
        )
    }

    /** Creates a model without auth (getLocalId returns null). */
    private fun newModelNoAuth(
        settingsStore: SettingsStore = SettingsStore(InMemorySettings())
    ): ProfileScreenModel {
        val repo = FakeFirestoreRepository(settingsStore = settingsStore)
        return ProfileScreenModel(
            repo = repo,
            settingsStore = settingsStore
        )
    }

    /** Helper to create an error repo with a shared settingsStore. */
    private fun <T> withErrorRepo(
        settingsStore: SettingsStore = SettingsStore(InMemorySettings()),
        block: (repo: FakeFirestoreRepository) -> T
    ): T {
        val errorRepo = object : FakeFirestoreRepository(settingsStore = settingsStore) {
            override suspend fun getUserProfile(userId: String): UserProfile? =
                throw Exception("Network error")
        }
        return block(errorRepo)
    }

    /** Helper to create an error repo for upsertUserProfile errors. */
    private fun <T> withUpsertErrorRepo(
        settingsStore: SettingsStore = SettingsStore(InMemorySettings()),
        block: (repo: FakeFirestoreRepository) -> T
    ): T {
        val errorRepo = object : FakeFirestoreRepository(settingsStore = settingsStore) {
            override suspend fun upsertUserProfile(
                userId: String, displayName: String, avatarUrl: String?,
                avatarEmoji: String, bio: String, status: String
            ) {
                throw Exception("Network error")
            }
        }
        return block(errorRepo)
    }

    // ── Initial state ─────────────────────────────────

    @Test
    fun `initial states are Idle`() = runTest {
        val model = newModel()
        assertIs<ProfileUiState.Idle>(model.myProfileState.value)
        assertIs<ProfileUiState.Idle>(model.otherProfileState.value)
        assertIs<ProfileSaveState.Idle>(model.saveState.value)
    }

    // ── loadMyProfile ─────────────────────────────────

    @Test
    fun `loadMyProfile without auth returns error`() = runTest {
        val model = newModelNoAuth()

        model.loadMyProfile()

        val state = model.myProfileState.value
        assertIs<ProfileUiState.Error>(state)
        assertTrue(state.message.isNotBlank())
    }

    @Test
    fun `loadMyProfile with existing profile publishes Success`() = runTest {
        val ss = SettingsStore(InMemorySettings())
        val repo = FakeFirestoreRepository(settingsStore = ss).apply {
            userProfile = UserProfile(id = "user1", displayName = "Alice", bio = "Hola!", status = "Feliz")
        }
        val model = newModel(settingsStore = ss, repo = repo)

        model.loadMyProfile()

        val state = model.myProfileState.value
        assertIs<ProfileUiState.Success>(state)
        assertEquals("Alice", state.profile.displayName)
        assertEquals("Hola!", state.profile.bio)
    }

    @Test
    fun `loadMyProfile without existing profile creates empty profile`() = runTest {
        val ss = SettingsStore(InMemorySettings())
        val repo = FakeFirestoreRepository(settingsStore = ss).apply {
            userProfile = null
        }
        val model = newModel(settingsStore = ss, repo = repo)

        model.loadMyProfile()

        val state = model.myProfileState.value
        assertIs<ProfileUiState.Success>(state)
        assertEquals("user1", state.profile.id, "ID debe ser el del usuario")
        assertTrue(state.profile.displayName.isEmpty(), "Perfil vacío por defecto")
    }

    @Test
    fun `loadMyProfile error publishes Error`() = runTest {
        val ss = SettingsStore(InMemorySettings())
        withErrorRepo(ss) { errorRepo ->
            val model = newModel(settingsStore = ss, repo = errorRepo)

            model.loadMyProfile()

            val state = model.myProfileState.value
            assertIs<ProfileUiState.Error>(state)
            assertTrue(state.message.isNotBlank())
        }
    }

    // ── loadUserProfile ───────────────────────────────

    @Test
    fun `loadUserProfile with existing profile publishes Success`() = runTest {
        val ss = SettingsStore(InMemorySettings())
        val repo = FakeFirestoreRepository(settingsStore = ss).apply {
            userProfile = UserProfile(id = "user2", displayName = "Bob", bio = "Yo!")
        }
        val model = newModel(settingsStore = ss, repo = repo)

        model.loadUserProfile("user2")

        val state = model.otherProfileState.value
        assertIs<ProfileUiState.Success>(state)
        assertEquals("Bob", state.profile.displayName)
    }

    @Test
    fun `loadUserProfile with blank userId does nothing`() = runTest {
        val model = newModel()

        model.loadUserProfile("")

        assertIs<ProfileUiState.Idle>(model.otherProfileState.value)
    }

    @Test
    fun `loadUserProfile without existing profile creates default`() = runTest {
        val ss = SettingsStore(InMemorySettings())
        val repo = FakeFirestoreRepository(settingsStore = ss).apply {
            userProfile = null
        }
        val model = newModel(settingsStore = ss, repo = repo)

        model.loadUserProfile("user2")

        val state = model.otherProfileState.value
        assertIs<ProfileUiState.Success>(state)
        assertEquals("user2", state.profile.id)
    }

    @Test
    fun `loadUserProfile error publishes Error`() = runTest {
        val ss = SettingsStore(InMemorySettings())
        withErrorRepo(ss) { errorRepo ->
            val model = newModel(settingsStore = ss, repo = errorRepo)

            model.loadUserProfile("user2")

            val state = model.otherProfileState.value
            assertIs<ProfileUiState.Error>(state)
            assertTrue(state.message.isNotBlank())
        }
    }

    // ── saveProfile ───────────────────────────────────

    @Test
    fun `saveProfile without auth returns error`() = runTest {
        val model = newModelNoAuth()

        model.saveProfile("Alice", "Bio", "Status", "😀")

        val state = model.saveState.value
        assertIs<ProfileSaveState.Error>(state)
        assertTrue(state.message.isNotBlank())
    }

    @Test
    fun `saveProfile success publishes Saved and updates profile`() = runTest {
        val ss = SettingsStore(InMemorySettings())
        val repo = FakeFirestoreRepository(settingsStore = ss).apply {
            userProfile = UserProfile(id = "user1", displayName = "OldName")
        }
        val model = newModel(settingsStore = ss, repo = repo)

        model.saveProfile("Alice", "Mi bio", "Feliz", "😀")

        val saveState = model.saveState.value
        assertIs<ProfileSaveState.Saved>(saveState)

        // Profile should be updated in the fake
        assertEquals("Alice", repo.userProfile?.displayName)
        assertEquals("Mi bio", repo.userProfile?.bio)
        assertEquals("Feliz", repo.userProfile?.status)
        assertEquals("😀", repo.userProfile?.avatarEmoji)

        // loadMyProfile should reflect the saved data
        model.loadMyProfile()
        val profileState = model.myProfileState.value
        assertIs<ProfileUiState.Success>(profileState)
        assertEquals("Alice", profileState.profile.displayName)
    }

    @Test
    fun `saveProfile preserves existing avatarUrl`() = runTest {
        val ss = SettingsStore(InMemorySettings())
        val repo = FakeFirestoreRepository(settingsStore = ss).apply {
            userProfile = UserProfile(id = "user1", displayName = "Old", avatarUrl = "https://example.com/avatar.jpg")
        }
        val model = newModel(settingsStore = ss, repo = repo)

        // First load so that _myProfileState has the avatarUrl
        model.loadMyProfile()

        model.saveProfile("NewName", "Bio", "Status", "😀")

        assertEquals("https://example.com/avatar.jpg", repo.userProfile?.avatarUrl,
            "avatarUrl debe preservarse al guardar")
    }

    @Test
    fun `saveProfile error publishes Error`() = runTest {
        val ss = SettingsStore(InMemorySettings())
        withUpsertErrorRepo(ss) { errorRepo ->
            val model = newModel(settingsStore = ss, repo = errorRepo)

            model.saveProfile("Alice", "Bio", "Status", "😀")

            val state = model.saveState.value
            assertIs<ProfileSaveState.Error>(state)
            assertTrue(state.message.isNotBlank())
        }
    }

    // ── reset / clearSaveState ────────────────────────

    @Test
    fun `reset returns all states to Idle`() = runTest {
        val ss = SettingsStore(InMemorySettings())
        val repo = FakeFirestoreRepository(settingsStore = ss).apply {
            userProfile = UserProfile(id = "user1", displayName = "Alice")
        }
        val model = newModel(settingsStore = ss, repo = repo)

        model.loadMyProfile()
        model.loadUserProfile("user2")
        assertIs<ProfileUiState.Success>(model.myProfileState.value)
        assertIs<ProfileUiState.Success>(model.otherProfileState.value)

        model.reset()

        assertIs<ProfileUiState.Idle>(model.myProfileState.value)
        assertIs<ProfileUiState.Idle>(model.otherProfileState.value)
        assertIs<ProfileSaveState.Idle>(model.saveState.value)
    }

    @Test
    fun `clearSaveState returns saveState to Idle`() = runTest {
        val model = newModel()
        model.clearSaveState()
        assertIs<ProfileSaveState.Idle>(model.saveState.value)
    }
}