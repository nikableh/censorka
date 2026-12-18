package moe.nikableh.censorka.domain.render

import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

/**
 * Renders the newest value of this flow, one render at a time. A value that waited while a newer one came is skipped.
 * A new value that [finishes] lets the running render end and land before its own starts, so a slider that moves
 * faster than one render still shows each render it gets through. Any other value cancels the running render, so a
 * result that is already out of date never lands over a newer edit.
 */
fun <T, R> Flow<T>.latestRenders(
    finishes: (T) -> Boolean,
    render: suspend (T) -> R,
): Flow<R> =
    channelFlow {
        var running: Job? = null
        onEach { if (!finishes(it)) running?.cancel() }
            .conflate()
            .collect { value -> coroutineScope { running = launch { send(render(value)) } } }
    }
