package com.oneclick.adminsync.notifications

import android.content.Context
import java.util.Locale

/**
 * Persistent local state store backed by SharedPreferences (`oneclick_alert_state_prefs`)
 * surviving app restarts, listener reconnects, and operator logouts:
 *  - `seen_alert_ids`: viewed, dismissed, or approved alert/document IDs (one-time alerts only).
 *  - `deleted_feed_ids`: permanently deleted feed/notification/log `collection/docId` keys.
 */
object AlertStateStore {
    private const val PREFS_NAME = "oneclick_alert_state_prefs"
    private const val KEY_SEEN_ALERT_IDS = "seen_alert_ids"
    private const val KEY_DELETED_FEED_IDS = "deleted_feed_ids"
    private const val MAX_STORED_IDS = 3000

    private val lock = Any()

    private val STRICT_COMPLETED_STATUSES = setOf(
        "completed",
        "paid",
        "success",
        "captured"
    )

    private val BLOCKED_NON_COMPLETED_STATUSES = setOf(
        "pending",
        "initiated",
        "in_process",
        "in process",
        "not_processed",
        "not processed",
        "failed",
        "failure",
        "cancelled",
        "canceled",
        "unpaid",
        "dropped",
        "aborted",
        "expired",
        "partial"
    )

    fun isStrictCompletedPaymentStatus(rawStatus: String?): Boolean {
        val normalized = rawStatus?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return normalized in STRICT_COMPLETED_STATUSES
    }

    fun isBlockedNonCompletedStatus(rawStatus: String?): Boolean {
        val normalized = rawStatus?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return normalized in BLOCKED_NON_COMPLETED_STATUSES
    }

    fun isEligibleCompletedRealPayment(
        status: String?,
        paymentStatus: String?,
        isTest: Boolean,
        isTestPayment: Boolean
    ): Boolean {
        if (isTest || isTestPayment) return false
        return isStrictCompletedPaymentStatus(paymentStatus) ||
            isStrictCompletedPaymentStatus(status)
    }

    private fun readSet(context: Context, prefKey: String): MutableSet<String> {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(prefKey, emptySet())
            ?: emptySet()
        return raw.mapNotNull { it?.trim()?.takeIf { s -> s.isNotEmpty() } }.toMutableSet()
    }

    private fun writeSet(context: Context, prefKey: String, updated: Set<String>) {
        val trimmed = if (updated.size > MAX_STORED_IDS) {
            updated.toList().takeLast(MAX_STORED_IDS).toSet()
        } else {
            updated.toSet()
        }
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(prefKey, trimmed)
            .apply()
    }

    fun isSeen(context: Context, vararg keys: String?): Boolean {
        val valid = keys.mapNotNull { it?.trim()?.takeIf { k -> k.isNotEmpty() } }
        if (valid.isEmpty()) return false
        synchronized(lock) {
            val existing = readSet(context, KEY_SEEN_ALERT_IDS)
            return valid.any { it in existing }
        }
    }

    fun isDocSeen(
        context: Context,
        collection: String,
        docId: String,
        vararg extraKeys: String?
    ): Boolean {
        val col = collection.trim()
        val id = docId.trim()
        val candidates = buildList {
            if (id.isNotEmpty()) {
                add(id)
                if (col.isNotEmpty()) add("$col/$id")
            }
            extraKeys.forEach { k ->
                val clean = k?.trim().orEmpty()
                if (clean.isNotEmpty()) add(clean)
            }
        }
        if (candidates.isEmpty()) return false
        synchronized(lock) {
            val existing = readSet(context, KEY_SEEN_ALERT_IDS)
            return candidates.any { it in existing }
        }
    }

    fun markSeen(context: Context, vararg keys: String?) {
        val valid = keys.mapNotNull { it?.trim()?.takeIf { k -> k.isNotEmpty() } }
        if (valid.isEmpty()) return
        synchronized(lock) {
            val existing = readSet(context, KEY_SEEN_ALERT_IDS)
            if (existing.addAll(valid)) {
                writeSet(context, KEY_SEEN_ALERT_IDS, existing)
            }
        }
    }

    fun markDocSeen(
        context: Context,
        collection: String,
        docId: String,
        vararg extraKeys: String?
    ) {
        val col = collection.trim()
        val id = docId.trim()
        val toAdd = buildList {
            if (id.isNotEmpty()) {
                add(id)
                if (col.isNotEmpty()) add("$col/$id")
            }
            extraKeys.forEach { k ->
                val clean = k?.trim().orEmpty()
                if (clean.isNotEmpty()) add(clean)
            }
        }
        if (toAdd.isEmpty()) return
        synchronized(lock) {
            val existing = readSet(context, KEY_SEEN_ALERT_IDS)
            if (existing.addAll(toAdd)) {
                writeSet(context, KEY_SEEN_ALERT_IDS, existing)
            }
        }
    }

    fun isDeleted(context: Context, collection: String, docId: String): Boolean {
        val col = collection.trim()
        val id = docId.trim()
        if (id.isEmpty()) return false
        val composite = if (col.isNotEmpty()) "$col/$id" else id
        synchronized(lock) {
            val deleted = readSet(context, KEY_DELETED_FEED_IDS)
            return composite in deleted || id in deleted
        }
    }

    fun markDeleted(context: Context, collection: String, docId: String) {
        val col = collection.trim()
        val id = docId.trim()
        if (id.isEmpty()) return
        val composite = if (col.isNotEmpty()) "$col/$id" else id
        synchronized(lock) {
            val deleted = readSet(context, KEY_DELETED_FEED_IDS)
            var changed = deleted.add(composite)
            if (col.isEmpty()) {
                changed = deleted.add(id) || changed
            }
            if (changed) {
                writeSet(context, KEY_DELETED_FEED_IDS, deleted)
            }
        }
        markDocSeen(context, col, id)
    }

    fun clearSeenOnly(context: Context) {
        synchronized(lock) {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_SEEN_ALERT_IDS)
                .apply()
        }
    }
}
