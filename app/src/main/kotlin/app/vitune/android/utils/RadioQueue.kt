package app.vitune.android.utils

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One radio session. Failed requests may retry; exhausted pages must never restart the seed. */
internal class RadioQueue<T>(
    private val id: (T) -> String,
    private val load: suspend (String?) -> Page<T>?
) {
    data class Page<T>(val items: List<T>, val continuation: String?)

    private val mutex = Mutex()
    private val seenItems = mutableSetOf<String>()
    private val seenContinuations = mutableSetOf<String>()
    private var continuation: String? = null
    private var exhausted = false

    suspend fun process(): List<T> = mutex.withLock {
        if (exhausted) return@withLock emptyList()
        val page = load(continuation) ?: return@withLock emptyList()
        continuation = page.continuation?.takeIf { seenContinuations.add(it) }
        exhausted = continuation == null
        page.items.filter { seenItems.add(id(it)) }
    }
}
