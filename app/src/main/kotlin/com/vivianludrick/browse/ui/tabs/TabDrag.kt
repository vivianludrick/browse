package com.vivianludrick.browse.ui.tabs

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
import com.vivianludrick.browse.data.model.Tab
import com.vivianludrick.browse.data.model.TabGroup
import com.vivianludrick.browse.ui.theme.BrowseTokens

/** What is being dragged in the tabs grid. */
internal sealed interface DragSubject {
  val key: String

  data class TabSubject(val tab: Tab) : DragSubject {
    override val key get() = "tab:${tab.id}"
  }

  data class GroupSubject(val group: TabGroup) : DragSubject {
    override val key get() = "group:${group.id}"
  }
}

/** Drop-zone keys for moving things out of the current folder. */
internal const val ZONE_PARENT = "zone:parent"
internal const val ZONE_TOP = "zone:top"

/**
 * Drag-and-drop state for the tabs grid. Cards and drop zones register their on-screen bounds;
 * the dragged card is drawn as a floating "ghost" by the screen (so it is always on top), while
 * the original stays in place, dimmed.
 */
@Stable
internal class TabDragState {
  var subject by mutableStateOf<DragSubject?>(null)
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

  fun boundsOf(key: String): Rect? = targets[key]

  internal fun start(subject: DragSubject, pointerInRoot: Offset) {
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
internal fun Modifier.dropTarget(state: TabDragState, key: String): Modifier =
  this.onGloballyPositioned { state.register(key, it.boundsInRoot()) }

@Composable
internal fun UnregisterOnDispose(state: TabDragState, key: String) {
  DisposableEffect(state, key) { onDispose { state.unregister(key) } }
}

/**
 * Card gestures in one detector so they never conflict: tap → [onTap]; long-press and release
 * without moving → [onMenu]; long-press then drag → drag-and-drop, finishing with [onDrop]
 * (target key or null). Shows a ripple clipped to the card shape. Vertical scrolling of the grid
 * still works because a drag only starts after the long-press timeout.
 */
@Composable
internal fun Modifier.cardGestures(
  state: TabDragState,
  subject: DragSubject,
  onTap: () -> Unit,
  onMenu: () -> Unit,
  onDrop: (subject: DragSubject, targetKey: String?) -> Unit,
): Modifier {
  val haptics = LocalHapticFeedback.current
  val slop = LocalViewConfiguration.current.touchSlop
  val interactions = remember { MutableInteractionSource() }
  val currentSubject by rememberUpdatedState(subject)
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
          // Released (tap) or taken over by the grid's scroll (cancel).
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

