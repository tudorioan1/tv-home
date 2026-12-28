package com.tudorioan1.tvhome

/** Bridge to the Rust library in rust/. Lists are comma-separated package names. */
object Core {
    init { System.loadLibrary("tvcore") }

    external fun arrange(saved: String, installed: String): String

    external fun blur(pixels: IntArray, width: Int, radius: Int)

    /** Puts `visible` into the places its ids hold in `full`; other ids do not move. */
    external fun merge(full: String, visible: String): String

    external fun move(list: String, id: String, step: Int): String
}
