package com.tudorioan1.tvhome

/** Bridge to the Rust library in rust/. Lists are comma-separated package names. */
object Core {
    init { System.loadLibrary("tvcore") }

    external fun arrange(saved: String, installed: String): String

    external fun blur(pixels: IntArray, width: Int, radius: Int)

    external fun move(list: String, id: String, step: Int): String
}
