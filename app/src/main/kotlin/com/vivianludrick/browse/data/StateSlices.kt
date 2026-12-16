package com.vivianludrick.browse.data

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vivianludrick.browse.data.model.BrowserState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/**
 * Narrow reads of the single BrowserState (docs/ARCHITECTURE.md §3.1). Screens must not collect
 * the whole state: every mutation (page visit, thumbnail, snippet…) would recompose them. Select
 * the slice you render instead; it only emits when that slice actually changes.
 *
 * @param identity compare slices by reference (`===`) instead of `equals`. Use it for slices that
 *   are untouched sub-lists of the state (e.g. `{ it.history }`): unchanged slices keep their
 *   reference, so the check is O(1) instead of a deep list comparison.
 * @param heavy compute the selector on Dispatchers.Default (filtering/sorting big lists).
 */
fun <T> BrowserRepository.select(identity: Boolean = false, heavy: Boolean = false, selector: (BrowserState) -> T): Flow<T> {
  val mapped = state.map(selector)
  val distinct = if (identity) mapped.distinctUntilChanged { a, b -> a === b } else mapped.distinctUntilChanged()
  return if (heavy) distinct.flowOn(Dispatchers.Default) else distinct
}

/**
 * Compose version of [select]. The selector is captured once per [keys]: pass every value the
 * selector closes over (e.g. the current folder id) as a key.
 */
@Composable
fun <T> BrowserRepository.collectSlice(
  vararg keys: Any?,
  identity: Boolean = false,
  heavy: Boolean = false,
  selector: (BrowserState) -> T,
): State<T> {
  val flow = remember(this, identity, heavy, *keys) { select(identity, heavy, selector) }
  val initial = remember(this, *keys) { selector(state.value) }
  return flow.collectAsStateWithLifecycle(initialValue = initial)
}
