package com.vivianludrick.browse.ui.bookmarks

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import com.vivianludrick.browse.data.model.Bookmark
import com.vivianludrick.browse.data.model.BookmarkFolder
import com.vivianludrick.browse.ui.theme.BrowseTokens

// Bookmark twin of ui/tabs/TabDrag.kt (candidate for a shared, subject-agnostic ui/components version).

/** What is being dragged in the bookmarks grid. [key] matches the card's grid key. */
internal sealed interface BookmarkDragSubject {
  val key: String

  data class BookmarkSubject(val bookmark: Bookmark) : BookmarkDragSubject {
    override val key get() = bookmarkKey(bookmark.id)
  }

  data class FolderSubject(val folder: BookmarkFolder) : BookmarkDragSubject {
    override val key get() = folderKey(folder.id)
  }
}

internal fun bookmarkKey(id: String) = "bm:$id"

internal fun folderKey(id: String) = "folder:$id"

/** Drop-zone keys for moving things out of the current folder. */
internal const val ZONE_PARENT = "zone:parent"
internal const val ZONE_TOP = "zone:top"

/**
 * Drag-and-drop state for the bookmarks grid. Cards and drop zones register their on-screen
 * bounds; the dragged card is drawn as a floating ghost by the screen while the original stays
 * in place, dimmed.
 */
@Stable
internal class BookmarkDragState {
  var subject by mutableStateOf<BookmarkDragSubject?>(null)
    private set

  /** Finger position in root coordinates. */
  var pointer by mutableStateOf(Offset.Zero)
    private set

  /** Bounds of the dragged card when the drag started, and where the finger grabbed it. */
  var subjectBounds by mutableStateOf(Rect.Zero)
    private set
  var grabOffset by mutableStateOf(Offset.Zero)
    private set

  private val targets = mutableStateMapOf<String, Rect>()

  /** The target under the finger: drop zones win over cards; never the dragged card itself. */
  val hoverKey: String? by derivedStateOf {
    val s = subject ?: return@derivedStateOf null
    val p = pointer
    targets.entries.filter { it.key.startsWith("zone:") }.firstOrNull { it.value.contains(p) }?.key
      ?: targets.entries.firstOrNull { it.key != s.key && !it.key.startsWith("zone:") && it.value.contains(p) }?.key
  }

  fun register(key: String, bounds: Rect) {
    targets[key] = bounds
  }

  fun unregister(key: String) {
    targets.remove(key)
  }

  internal fun start(subject: BookmarkDragSubject, pointerInRoot: Offset) {
    val b = targets[subject.key] ?: Rect(pointerInRoot, pointerInRoot)
    this.subject = subject
    subjectBounds = b
    grabOffset = pointerInRoot - b.topLeft
    pointer = pointerInRoot
  }

  internal fun move(delta: Offset) {
    pointer += delta
  }

  internal fun end() {
    subject = null
  }
}

/** Registers this element's bounds as a drop target (cards and zones). */
internal fun Modifier.dropTarget(state: BookmarkDragState, key: String): Modifier =
  this.onGloballyPositioned { state.register(key, it.boundsInRoot()) }

@Composable
internal fun UnregisterOnDispose(state: BookmarkDragState, key: String) {
  DisposableEffect(state, key) { onDispose { state.unregister(key) } }
}

/**
 * Card gestures in one detector so they never conflict: tap → [onTap]; long-press and release
 * without moving → [onMenu]; long-press then drag → drag-and-drop, finishing with [onDrop]
 * (target key or null). With [dragEnabled] false (search results) a long-press only opens the menu.
 */
@Composable
internal fun Modifier.cardGestures(
  state: BookmarkDragState,
  subject: BookmarkDragSubject,
  dragEnabled: Boolean,
  onTap: () -> Unit,
  onMenu: () -> Unit,
  onDrop: (subject: BookmarkDragSubject, targetKey: String?) -> Unit,
): Modifier {
  val haptics = LocalHapticFeedback.current
  val slop = LocalViewConfiguration.current.touchSlop
  val interactions = remember { MutableInteractionSource() }
  val currentSubject by rememberUpdatedState(subject)
  val canDrag by rememberUpdatedState(dragEnabled)
  val tap by rememberUpdatedState(onTap)
  val menu by rememberUpdatedState(onMenu)
  val drop by rememberUpdatedState(onDrop)
  var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
  return this
    .onGloballyPositioned { coords = it }
    .clip(BrowseTokens.Shape.lg)
    .indication(interactions, ripple())
    .pointerInput(state) {
      awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val press = PressInteraction.Press(down.position)
        interactions.tryEmit(press)
        val longPress = awaitLongPressOrCancellation(down.id)
        if (longPress == null) {
          // Released (tap), taken over by the grid's scroll, or consumed by the card's ⋮ (cancel).
          val up = currentEvent.changes.firstOrNull { it.id == down.id }
          if (up != null && up.changedToUp() && !up.isConsumed) {
            up.consume()
            interactions.tryEmit(PressInteraction.Release(press))
            tap()
          } else {
            interactions.tryEmit(PressInteraction.Cancel(press))
          }
          return@awaitEachGesture
        }
        interactions.tryEmit(PressInteraction.Cancel(press))
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        if (!canDrag) {
          drag(longPress.id) { it.consume() }
          menu()
          return@awaitEachGesture
        }
        val origin = coords?.localToRoot(longPress.position) ?: longPress.position
        state.start(currentSubject, origin)
        var travelled = 0f
        val completed =
          drag(longPress.id) { change ->
            val d = change.positionChange()
            travelled += d.getDistance()
            state.move(d)
            change.consume()
          }
        val target = state.hoverKey
        val dragged = state.subject
        state.end()
        when {
          travelled < slop -> menu()
          completed && dragged != null -> drop(dragged, target)
        }
      }
    }
}
