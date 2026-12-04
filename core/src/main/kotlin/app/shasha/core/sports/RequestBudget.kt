package app.shasha.core.sports

import java.time.Instant
import java.time.ZoneOffset

/** Where the day's request count survives a restart (SharedPreferences in the app, memory in tests). */
interface BudgetStore {
    fun load(): Pair<String, Int>?
    fun save(day: String, used: Int)
}

class MemoryBudgetStore : BudgetStore {
    private var v: Pair<String, Int>? = null
    override fun load() = v
    override fun save(day: String, used: Int) { v = day to used }
}

/**
 * The provider's daily allowance (resets at 00:00 UTC), shared by every install that uses the built-in key.
 * Lists stop [reserve] requests before the end so the game being watched keeps its score.
 */
class RequestBudget(
    private val store: BudgetStore,
    val limit: Int = 100,
    private val reserve: Int = 15,
    private val now: () -> Long = System::currentTimeMillis,
) {
    enum class Kind { LIST, DETAIL }

    private fun today() = Instant.ofEpochMilli(now()).atOffset(ZoneOffset.UTC).toLocalDate().toString()

    @get:Synchronized
    val used: Int get() = store.load()?.takeIf { it.first == today() }?.second ?: 0
    val remaining: Int get() = (limit - used).coerceAtLeast(0)

    /** True and counted if a request of this kind may go out now. */
    @Synchronized
    fun take(kind: Kind): Boolean {
        val u = used
        val cap = if (kind == Kind.LIST) limit - reserve else limit
        if (u >= cap) return false
        store.save(today(), u + 1)
        return true
    }

    /** The provider said how many are left (header): trust it over our count. */
    @Synchronized
    fun sync(remainingOnServer: Int) = store.save(today(), (limit - remainingOnServer).coerceIn(0, limit))

    @Synchronized
    fun exhaust() = store.save(today(), limit)

    /** Refresh more slowly once requests run low. */
    fun stretch(ms: Long): Long = if (remaining < 30) ms * 2 else ms
}
