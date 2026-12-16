package com.vivianludrick.browse

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/** Root: the active tab (web page, or the new-tab page when the tab has no URL). */
@Serializable data object Browser : NavKey

@Serializable data object Tabs : NavKey


@Serializable data object Downloads : NavKey

@Serializable data object History : NavKey

/** [folderId]: optional initial folder level (null = top level). Folders then open in place. */
@Serializable data class Bookmarks(val folderId: String? = null) : NavKey

/** Placeholder until the settings design is finalised. */
@Serializable data object Settings : NavKey
