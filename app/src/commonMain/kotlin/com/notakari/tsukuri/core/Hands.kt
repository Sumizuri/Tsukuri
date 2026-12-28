package com.notakari.tsukuri.core

// Hints are written for a mouse. On a phone the same words speak of a finger and of the place the part is in there.
object Hands {
    fun say(text: String): String = if (!Platform.phone) text else text
        .replace("Right-click", "Hold").replace("right-click", "hold")
        .replace("Clicks", "Taps").replace("clicks", "taps")
        .replace("Click", "Tap").replace("click", "tap")
        .replace("in the page on the right", "under Page and parts").replace("on the right", "under Page and parts")
        .replace("this computer", "this phone")
}
