package com.notakari.tsukuri.ui

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration

@OptIn(ExperimentalForeignApi::class)
internal fun siteView(): WKWebView = WKWebView(CGRectZero.readValue(), WKWebViewConfiguration()).apply { allowsBackForwardNavigationGestures = true }

internal fun WKWebView.open(address: String) {
    NSURL.URLWithString(address)?.let { loadRequest(NSURLRequest(uRL = it)) }
}
