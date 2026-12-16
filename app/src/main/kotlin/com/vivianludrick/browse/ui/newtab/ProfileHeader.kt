package com.vivianludrick.browse.ui.newtab

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.layout
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.lerp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.core.view.WindowCompat
import com.vivianludrick.browse.data.BrowserRepository
import com.vivianludrick.browse.data.collectSlice
import com.vivianludrick.browse.data.model.BrowserState
import com.vivianludrick.browse.data.model.Profile
import com.vivianludrick.browse.ui.theme.BrowseMotion
import com.vivianludrick.browse.ui.theme.BrowseTheme
import com.vivianludrick.browse.ui.theme.BrowseTokens
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/**
 * Shared "spaces" pager state for the new-tab page and the tabs overview. Page 0 is Incognito,
 * pages 1..n are the profiles, so incognito is just another space you swipe to (left of the
 * first profile). Kept in sync with the repository both ways: an external switch animates the
 * pager; a user swipe that settles on another page switches space.
 */
@Stable
class ProfileSpaces internal constructor(
  val pagerState: PagerState,
  private val sliceRef: State<SpacesSlice>,
  val repository: BrowserRepository,
) {
  private val slice: SpacesSlice get() = sliceRef.value
  val profiles: List<Profile> get() = slice.profiles
  val incognito: Boolean get() = slice.incognito

  /** Incognito + profiles. */
  val pageCount: Int get() = profiles.size + 1

  /** Page of the active space. */
  val activePage: Int get() = slice.page

  /** 1 while on the incognito page, 0 on a profile, in between while swiping. */
  val incognitoAmount: Float get() = (1f - position).coerceIn(0f, 1f)

  /** Fractional pager position (page + offset). Reading it subscribes to scroll changes. */
  val position: Float get() = pagerState.currentPage + pagerState.currentPageOffsetFraction

  fun nameOf(page: Int): String = if (page == INCOGNITO_PAGE) "Incognito" else profiles.getOrNull(page - 1)?.name.orEmpty()

  private fun gradientOf(page: Int): BrowseTokens.ProfileGradient =
    if (page == INCOGNITO_PAGE) BrowseTokens.incognitoGradient else gradientFor(profiles.getOrNull(page - 1)?.gradientIndex ?: 0)

  /** Gradient for the current pager position, cross-faded between neighbouring spaces. */
  fun currentGradient(): BrowseTokens.ProfileGradient {
    val p = position.coerceIn(0f, (pageCount - 1).toFloat())
    val i = floor(p).toInt()
    return lerpGradient(gradientOf(i), gradientOf((i + 1).coerceAtMost(pageCount - 1)), p - i)
  }

  /** Make [page]'s space active. */
  fun switchTo(page: Int) {
    if (page == INCOGNITO_PAGE) {
      if (repository.state.value.incognito) return
      repository.setIncognito(true)
    } else {
      profiles.getOrNull(page - 1)?.let { repository.switchProfile(it.id) }
    }
  }

  companion object {
    const val INCOGNITO_PAGE = 0

    fun pageOf(state: BrowserState): Int =
      if (state.incognito) INCOGNITO_PAGE else 1 + state.profiles.indexOfFirst { it.id == state.activeProfileId }.coerceAtLeast(0)
  }
}

/** What the spaces pager needs from the state: changes only on profile / space switches. */
@Immutable
internal data class SpacesSlice(val profiles: List<Profile>, val incognito: Boolean, val page: Int)

@Composable
fun rememberProfileSpaces(repository: BrowserRepository): ProfileSpaces {
  val sliceRef = repository.collectSlice { SpacesSlice(it.profiles, it.incognito, ProfileSpaces.pageOf(it)) }
  val slice = sliceRef.value

  val activePage = slice.page
  val pagerState = rememberPagerState(initialPage = activePage) { sliceRef.value.profiles.size + 1 }
  val spaces = remember(pagerState, repository) { ProfileSpaces(pagerState, sliceRef, repository) }

  // Repository -> pager: animate to the active space when it changes elsewhere.
  LaunchedEffect(activePage, slice.profiles.size) {
    if (pagerState.currentPage != activePage && !pagerState.isScrollInProgress) {
      pagerState.animateScrollToPage(activePage, animationSpec = BrowseMotion.standard())
    }
  }

  // Pager -> repository: only user-driven swipes switch spaces, so programmatic scrolls and
  // page-count changes (profile deleted) never fight the repository.
  LaunchedEffect(pagerState) {
    var userDragged = false
    launch { pagerState.interactionSource.interactions.collect { if (it is DragInteraction.Start) userDragged = true } }
    snapshotFlow { pagerState.isScrollInProgress }
      .filter { !it }
      .collect {
        if (userDragged) {
          userDragged = false
          val page = pagerState.currentPage
          if (page != sliceRef.value.page) spaces.switchTo(page)
        }
      }
  }
  return spaces
}

/** Full-bleed mesh gradient that follows the pager and the incognito switch. Redraws without recomposing. */
@Composable
fun SpaceGradient(spaces: ProfileSpaces, modifier: Modifier = Modifier) {
  val cache = remember { MeshGradientCache() }
  Canvas(modifier) { cache.draw(this, spaces.currentGradient()) }
}

/**
 * Renders the mesh gradient once into a small bitmap and draws it scaled up. Drawn directly, the
 * gradient is four blended full-screen shader passes the GPU re-runs every frame while anything
 * scrolls over it (measured ~12 ms/frame of GPU time on a mid-range phone). The gradient is very
 * soft, so 1/[SCALE] resolution + bilinear filtering is visually identical and costs one texture
 * read per pixel. Re-rendered only when the gradient (e.g. pager position) or size changes.
 */
private class MeshGradientCache {
  private var bitmap: ImageBitmap? = null
  private var key: BrowseTokens.ProfileGradient? = null
  private val small = CanvasDrawScope()

  fun draw(scope: DrawScope, gradient: BrowseTokens.ProfileGradient) {
    val w = (scope.size.width / SCALE).toInt().coerceAtLeast(1)
    val h = (scope.size.height / SCALE).toInt().coerceAtLeast(1)
    var bmp = bitmap
    if (bmp == null || bmp.width != w || bmp.height != h) {
      bmp = ImageBitmap(w, h)
      bitmap = bmp
      key = null
    }
    if (key != gradient) {
      small.draw(scope, scope.layoutDirection, androidx.compose.ui.graphics.Canvas(bmp), Size(w.toFloat(), h.toFloat())) {
        drawMeshGradient(gradient)
      }
      key = gradient
    }
    scope.drawImage(
      bmp,
      dstSize = IntSize(scope.size.width.toInt(), scope.size.height.toInt()),
      filterQuality = FilterQuality.Low,
    )
  }

  private companion object {
    const val SCALE = 4f
  }
}

private class TitleLabel(val text: String, val distance: Float, val description: String, val onClick: () -> Unit)

/**
 * Profile title row (DESIGN.md §9.3 / §9.4): active name centred in displaySmall, neighbours
 * peeking at the edges in titleLarge / textTertiary, sliding with the pager. Swipe anywhere in
 * this composable to switch; tap a peeking name to switch to it; tap the active name for
 * [onOpenSpaces]. Incognito is the first page, so it peeks to the left of the first profile.
 *
 * Neighbouring spaces peek in only halfway at the screen edges ("gnito · Personal · wor"), kept
 * at least [minGap] away from the centred name so the row never feels crowded.
 *
 * @param titleTop distance from the top of this composable to the title row.
 * @param screenEdgeOffset how far this composable's edges are inset from the screen edges (e.g.
 *   the tabs grid's margin), so "half visible" is measured against the real screen edge.
 */
@Composable
fun ProfileHeader(
  spaces: ProfileSpaces,
  onOpenSpaces: () -> Unit,
  modifier: Modifier = Modifier,
  titleTop: Dp = 0.dp,
  rowHeight: Dp = BrowseTokens.Size.topBar,
  screenEdgeOffset: Dp = 0.dp,
  minGap: Dp = BrowseTokens.Space.xxl,
  /** Tap on empty space (not a space name), e.g. to leave the new-tab screen. */
  onTapEmpty: (() -> Unit)? = null,
) {
  val colors = BrowseTheme.colors
  val typography = MaterialTheme.typography
  val openSpaces by rememberUpdatedState(onOpenSpaces)
  val tapEmpty by rememberUpdatedState(onTapEmpty)

  val labels: List<TitleLabel> = run {
    val p = spaces.position
    (0 until spaces.pageCount).filter { abs(it - p) < 2f }.map { i ->
      val d = i - p
      val name = spaces.nameOf(i)
      if (abs(d) < 0.5f) TitleLabel(name, d, "$name, show spaces") { openSpaces() }
      else TitleLabel(name, d, "Switch to $name") { spaces.switchTo(i) }
    }
  }

  // Hit rectangles recorded during layout, used by the tap detector below.
  val hits = remember { ArrayList<Pair<Rect, () -> Unit>>() }
  val currentLabels by rememberUpdatedState(labels)

  Box(
    modifier.pointerInput(Unit) {
      detectTapGestures { pos ->
        val hit = synchronized(hits) { hits.firstOrNull { it.first.contains(pos) }?.second }
        if (hit != null) hit() else tapEmpty?.invoke()
      }
    }
  ) {
    HorizontalPager(
      state = spaces.pagerState,
      modifier = Modifier.matchParentSize(),
      userScrollEnabled = spaces.pageCount > 1,
      beyondViewportPageCount = 0,
    ) {
      Box(Modifier.fillMaxSize())
    }
    Layout(
      modifier = Modifier.fillMaxWidth().height(titleTop + rowHeight),
      content = {
        labels.forEach { label ->
          val t = abs(label.distance).coerceAtMost(1f)
          val alpha = (2f - abs(label.distance)).coerceIn(0f, 1f)
          Text(
            label.text,
            style = lerp(typography.displaySmall, typography.titleLarge, t),
            color = lerp(colors.textPrimary, colors.textTertiary, t),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier =
              Modifier.graphicsLayer { this.alpha = alpha }.semantics {
                role = Role.Button
                onClick(label.description) { label.onClick(); true }
              },
          )
        }
      },
    ) { measurables, constraints ->
      val width = constraints.maxWidth
      val top = titleTop.roundToPx()
      val rowPx = rowHeight.roundToPx()
      val edge = screenEdgeOffset.toPx()
      val gap = minGap.toPx()
      val slop = BrowseTokens.Space.sm.toPx()
      val current = currentLabels
      val placeables =
        measurables.mapIndexed { i, m ->
          val t = abs(current.getOrNull(i)?.distance ?: 0f).coerceAtMost(1f)
          val maxW = (width * (0.6f - 0.28f * t)).roundToInt().coerceAtLeast(0)
          m.measure(Constraints(maxWidth = maxW))
        }
      layout(width, top + rowPx) {
        val newHits = ArrayList<Triple<Float, Rect, () -> Unit>>()
        // The label nearest the centre sets how far out the neighbours must sit.
        val centreIdx = current.indices.minByOrNull { abs(current[it].distance) }
        val centreHalf = (centreIdx?.let { placeables.getOrNull(it)?.width } ?: 0) / 2f
        placeables.forEachIndexed { i, pl ->
          val label = current.getOrNull(i) ?: return@forEachIndexed
          val d = label.distance
          val centre = (width - pl.width) / 2f
          // Resting neighbour: its middle on the screen edge (half visible), but never closer than
          // [gap] to the centred name.
          val right = maxOf(width + edge - pl.width / 2f, width / 2f + centreHalf + gap)
          val left = minOf(-edge - pl.width / 2f, width / 2f - centreHalf - gap - pl.width)
          val x =
            when {
              d >= 1f -> right + (d - 1f) * width * 0.5f
              d >= 0f -> centre + (right - centre) * d
              d >= -1f -> centre + (left - centre) * -d
              else -> left + (d + 1f) * width * 0.5f
            }
          val y = top + (rowPx - pl.height) / 2
          pl.place(x.roundToInt(), y)
          if (abs(d) < 1.5f) {
            newHits += Triple(abs(d), Rect(x - slop, top.toFloat(), x + pl.width + slop, (top + rowPx).toFloat()), label.onClick)
          }
        }
        // The label nearest the centre wins where hit areas overlap.
        synchronized(hits) {
          hits.clear()
          newHits.sortedBy { it.first }.forEach { hits += it.second to it.third }
        }
      }
    }
  }
}

/**
 * Page indicator for spaces (DESIGN.md §9.3): active 16×6 pill, others 6 dp dots. The incognito
 * page is a tiny glasses glyph so it reads as "private", not just another profile.
 */
@Composable
fun ProfilePageDots(spaces: ProfileSpaces, modifier: Modifier = Modifier) {
  val colors = BrowseTheme.colors
  // The pager position is read only in layout / draw lambdas: swiping doesn't recompose the dots.
  fun distance(i: Int): Float = abs(i - spaces.position).coerceAtMost(1f)
  val glasses = rememberVectorPainter(GlassesIcon)
  Row(modifier, horizontalArrangement = Arrangement.spacedBy(BrowseTokens.Space.xs), verticalAlignment = Alignment.CenterVertically) {
    repeat(spaces.pageCount) { i ->
      if (i == ProfileSpaces.INCOGNITO_PAGE) {
        Box(
          Modifier.size(BrowseTokens.Size.pageDot * 2).drawBehind {
            with(glasses) { draw(size, colorFilter = ColorFilter.tint(lerp(colors.textPrimary, colors.textTertiary, distance(i)))) }
          }
        )
      } else {
        Box(
          Modifier.layout { measurable, _ ->
            val w = lerp(BrowseTokens.Size.pageDotActiveWidth, BrowseTokens.Size.pageDot, distance(i)).roundToPx()
            val h = BrowseTokens.Size.pageDot.roundToPx()
            val placeable = measurable.measure(Constraints.fixed(w, h))
            layout(w, h) { placeable.place(0, 0) }
          }
            .clip(BrowseTokens.Shape.pill)
            .drawBehind { drawRect(lerp(colors.textTertiary, colors.hairline, distance(i))) }
        )
      }
    }
  }
}

/**
 * Requests dark or light status-bar icons while this composable is shown. Requests stack: the
 * most recently shown screen wins, and leaving only withdraws its own request. During a screen
 * transition, the outgoing screen disposing late can't undo the incoming screen's colour.
 */
@Composable
fun StatusBarIcons(darkIcons: Boolean) {
  val view = LocalView.current
  if (view.isInEditMode) return
  val token = remember { Any() }
  DisposableEffect(view, darkIcons) {
    val controller = view.context.findActivity()?.window?.let { WindowCompat.getInsetsController(it, view) }
    StatusBarRequests.push(token, darkIcons, controller)
    onDispose { StatusBarRequests.remove(token, controller) }
  }
}

private object StatusBarRequests {
  private val stack = ArrayList<Pair<Any, Boolean>>()

  fun push(token: Any, dark: Boolean, controller: androidx.core.view.WindowInsetsControllerCompat?) {
    stack.removeAll { it.first === token }
    stack.add(token to dark)
    controller?.isAppearanceLightStatusBars = dark
  }

  fun remove(token: Any, controller: androidx.core.view.WindowInsetsControllerCompat?) {
    stack.removeAll { it.first === token }
    stack.lastOrNull()?.let { controller?.isAppearanceLightStatusBars = it.second }
  }
}

private tailrec fun Context.findActivity(): Activity? =
  when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
  }
