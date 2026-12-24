package com.bawa.wallet

import android.content.SharedPreferences

/**
 * B0-CRASH-HARDENING: typed preference reads that cannot crash
 * startup. SharedPreferences getters throw [ClassCastException]
 * when a key was stored under a different type by an older (or
 * corrupt) build — on the cold-start path that was a launch
 * crash loop with no recovery. These helpers return the
 * caller's default for exactly that case; the stored value is
 * left untouched (loading never writes back), and every other
 * failure still propagates. The default is the same one the
 * call site already used for "key absent", so a type-drifted
 * value behaves as absent — the safe, already-designed state.
 */
fun SharedPreferences.safeGetString(key: String, default: String?): String? =
    try {
        getString(key, default)
    } catch (e: ClassCastException) {
        default
    }

fun SharedPreferences.safeGetInt(key: String, default: Int): Int =
    try {
        getInt(key, default)
    } catch (e: ClassCastException) {
        default
    }

fun SharedPreferences.safeGetLong(key: String, default: Long): Long =
    try {
        getLong(key, default)
    } catch (e: ClassCastException) {
        default
    }

fun SharedPreferences.safeGetBoolean(key: String, default: Boolean): Boolean =
    try {
        getBoolean(key, default)
    } catch (e: ClassCastException) {
        default
    }

fun SharedPreferences.safeGetStringSet(
    key: String,
    default: Set<String>?,
): Set<String>? =
    try {
        getStringSet(key, default)
    } catch (e: ClassCastException) {
        default
    }
