package com.example.yourheatmaps

import android.annotation.SuppressLint
import android.content.SharedPreferences

/**
 * Saves synchronously and reports whether the write succeeded.
 *
 * KTX `edit(commit = true)` discards that result, but callers must not treat an unsaved setting as saved.
 */
@SuppressLint("UseKtx")
internal fun SharedPreferences.commitEdit(block: SharedPreferences.Editor.() -> Unit): Boolean {
  val editor = edit()
  editor.block()
  return editor.commit()
}
