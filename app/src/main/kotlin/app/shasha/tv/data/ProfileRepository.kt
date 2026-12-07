package app.shasha.tv.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.withTransaction
import app.shasha.core.security.PinGuard
import app.shasha.core.security.PinOutcome
import app.shasha.core.security.PinPolicy
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.data.db.ShashaDatabase
import app.shasha.tv.platform.SecretKeys
import app.shasha.tv.platform.SecretStore
import app.shasha.tv.platform.SettingsRepo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Channel group saved for the onboarding chip "Kids channels". */
const val KIDS_GROUP = "Kids"

/** Profiles and everything stored per profile. Deleting a profile deletes its data and PIN. */
@Singleton
class ProfileRepository @Inject constructor(
    private val db: ShashaDatabase,
    private val pins: PinRepository,
) {
    val profiles: Flow<List<ProfileEntity>> = db.profiles().observeAll()

    suspend fun all(): List<ProfileEntity> = db.profiles().all()
    suspend fun get(id: Long): ProfileEntity? = db.profiles().get(id)
    fun observe(id: Long): Flow<ProfileEntity?> = db.profiles().observe(id)

    /** Inserts when [ProfileEntity.id] is 0, otherwise updates. Returns the id. */
    suspend fun save(profile: ProfileEntity): Long =
        if (profile.id == 0L) {
            val position = (all().maxOfOrNull { it.position } ?: -1) + 1
            db.profiles().insert(profile.copy(position = position, createdAtMs = System.currentTimeMillis()))
        } else {
            db.profiles().update(profile)
            profile.id
        }

    /** The owner and the last profile can't be deleted. */
    suspend fun canDelete(profile: ProfileEntity): Boolean = !profile.owner && all().size > 1

    suspend fun delete(profile: ProfileEntity): Boolean {
        if (!canDelete(profile)) return false
        db.withTransaction {
            db.teams().clear(profile.id)
            db.live().clearProfile(profile.id)
            db.replay().clearReminders(profile.id)
            db.replay().clearProgress(profile.id)
            db.replay().clearSaved(profile.id)
            db.search().clear(profile.id)
            db.myList().clearProfile(profile.id)
            db.myList().clearWatchlist(profile.id)
            db.myList().clearWatchHistory(profile.id)
            db.profiles().delete(profile.id)
        }
        pins.clear(profile.id)
        return true
    }

    suspend fun touch(id: Long) = db.profiles().touch(id, System.currentTimeMillis())
}

/**
 * One PIN per profile (decided for M4). Only the PBKDF2 hash is kept, encrypted in [SecretStore].
 * Wrong-try counters live in their own DataStore file so a restart doesn't skip a cooldown.
 */
@Singleton
class PinRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val secrets: SecretStore,
) {
    private val guards: DataStore<Preferences> = PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("pin_guard") }

    suspend fun hasPin(profileId: Long): Boolean = secrets.get(SecretKeys.pin(profileId)) != null

    suspend fun set(profileId: Long, pin: String) {
        val hash = withContext(Dispatchers.Default) { PinPolicy.hash(pin) }
        secrets.put(SecretKeys.pin(profileId), hash)
        writeGuard(profileId, PinGuard())
    }

    suspend fun clear(profileId: Long) {
        secrets.remove(SecretKeys.pin(profileId))
        writeGuard(profileId, PinGuard())
    }

    suspend fun guard(profileId: Long): PinGuard {
        val p = guards.data.first()
        return PinGuard(p[failKey(profileId)] ?: 0, p[untilKey(profileId)] ?: 0)
    }

    /**
     * Checks [pin] against the PIN of [profileId] (and of [alsoAccept], e.g. the owner when editing).
     * Wrong tries count against [profileId]. A profile without a stored PIN never matches.
     */
    suspend fun verify(profileId: Long, pin: String, alsoAccept: List<Long> = emptyList(), nowMs: Long = System.currentTimeMillis()): PinOutcome {
        val guard = guard(profileId)
        // During a cooldown nothing is checked at all.
        if (guard.coolingUntil(nowMs) != null) return PinPolicy.attempt(guard, correct = false, nowMs = nowMs).first
        val correct = (listOf(profileId) + alsoAccept).distinct().any { id ->
            val stored = secrets.get(SecretKeys.pin(id))
            stored != null && withContext(Dispatchers.Default) { PinPolicy.matches(pin, stored) }
        }
        val (outcome, next) = PinPolicy.attempt(guard, correct, nowMs)
        writeGuard(profileId, next)
        return outcome
    }

    private suspend fun writeGuard(profileId: Long, g: PinGuard) {
        guards.edit { it[failKey(profileId)] = g.failures; it[untilKey(profileId)] = g.cooldownUntilMs }
    }

    private fun failKey(id: Long) = intPreferencesKey("fail:$id")
    private fun untilKey(id: Long) = longPreferencesKey("until:$id")
}

/**
 * Who is watching now, and which profiles are unlocked. Unlocks live in memory only: they end after
 * 4 hours, when the TV sleeps (screen off) or when the app process ends.
 */
@Singleton
class ProfileSession @Inject constructor(
    @ApplicationContext context: Context,
    private val settings: SettingsRepo,
    private val profiles: ProfileRepository,
) {
    private val _activeId = MutableStateFlow<Long?>(null)
    /** The profile picked on Who's watching in this run of the app. */
    val activeId: StateFlow<Long?> = _activeId.asStateFlow()

    private val unlockedUntil = MutableStateFlow<Map<Long, Long>>(emptyMap())

    init {
        ContextCompat.registerReceiver(
            context,
            object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) = lockAll()
            },
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    fun isUnlocked(profileId: Long, nowMs: Long = System.currentTimeMillis()): Boolean =
        (unlockedUntil.value[profileId] ?: 0) > nowMs

    fun unlock(profileId: Long, untilMs: Long) = unlockedUntil.update { it + (profileId to untilMs) }
    fun lock(profileId: Long) = unlockedUntil.update { it - profileId }
    fun lockAll() { unlockedUntil.value = emptyMap() }

    /** Makes [profile] the active one and remembers it for "don't ask who's watching". */
    suspend fun select(profile: ProfileEntity) {
        _activeId.value = profile.id
        profiles.touch(profile.id)
        settings.update { it.copy(lastProfileId = profile.id) }
    }

    /** Before anyone is picked (start-up, Back from Who's watching): show the last used profile in the rail. */
    suspend fun restore() {
        if (_activeId.value == null) _activeId.value = fallbackId()
    }

    /** A deleted profile can't stay active: fall back to the last used one or the owner. */
    suspend fun removed(profileId: Long) {
        lock(profileId)
        if (_activeId.value == profileId) {
            _activeId.value = null
            restore()
        }
    }

    /** The active profile, else the last used, else the owner. */
    suspend fun fallbackId(): Long? =
        _activeId.value ?: settings.current().lastProfileId?.takeIf { profiles.get(it) != null }
            ?: profiles.all().firstOrNull { it.owner }?.id ?: profiles.all().firstOrNull()?.id
}
