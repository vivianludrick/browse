package com.vivianludrick.browse.engine.webview

import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

/**
 * Minimal built-in host blocklist for common ad / tracking networks. A request is blocked when
 * its host equals an entry or is a subdomain of it. Intentionally small: this is a convenience
 * filter, not a full EasyList engine.
 */
internal object AdBlocker {
  private val hosts =
    hashSetOf(
      "doubleclick.net",
      "googlesyndication.com",
      "googleadservices.com",
      "google-analytics.com",
      "googletagmanager.com",
      "googletagservices.com",
      "adservice.google.com",
      "2mdn.net",
      "adnxs.com",
      "adsrvr.org",
      "advertising.com",
      "amazon-adsystem.com",
      "criteo.com",
      "criteo.net",
      "taboola.com",
      "outbrain.com",
      "pubmatic.com",
      "rubiconproject.com",
      "openx.net",
      "casalemedia.com",
      "moatads.com",
      "scorecardresearch.com",
      "quantserve.com",
      "quantcount.com",
      "adform.net",
      "smartadserver.com",
      "media.net",
      "yieldmo.com",
      "sharethrough.com",
      "teads.tv",
      "bidswitch.net",
      "contextweb.com",
      "33across.com",
      "zedo.com",
      "adcolony.com",
      "applovin.com",
      "unityads.unity3d.com",
      "mopub.com",
      "inmobi.com",
      "hotjar.com",
      "mixpanel.com",
      "branch.io",
      "adjust.com",
      "appsflyer.com",
      "facebook.net",
      "ads-twitter.com",
      "ads.linkedin.com",
      "analytics.tiktok.com",
    )

  fun isBlocked(host: String?): Boolean {
    var h = host?.lowercase() ?: return false
    while (true) {
      if (h in hosts) return true
      val dot = h.indexOf('.')
      if (dot < 0) return false
      h = h.substring(dot + 1)
    }
  }

  fun emptyResponse(): WebResourceResponse = WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
}
