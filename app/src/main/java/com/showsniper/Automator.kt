package com.showsniper

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class Automator : AccessibilityService() {
    companion object {
        @Volatile var qtyDone = false; @Volatile var seatsDone = false
        @Volatile var showDone = false; @Volatile var steps = 0
        fun reset() { qtyDone = false; seatsDone = false; showDone = false; steps = 0 }
    }
    private var last = 0L
    private val seatRx = Regex("^([A-Z]{1,2})[\\s-]*(\\d{1,2})$")
    private val timeRx = Regex("^\\d{1,2}:\\d{2}\\s?(AM|PM)$", RegexOption.IGNORE_CASE)
    private val payScreenRx = Regex("upi|credit|debit|net ?banking|wallet|payment options|pay using", RegexOption.IGNORE_CASE)
    private val payBtnRx = Regex("^pay\\s*(₹|rs\\.?|inr)?\\s*[\\d,]+", RegexOption.IGNORE_CASE)
    private val forbidden = Regex("upi|card|otp|cvv|pin|net ?banking|wallet|vpa", RegexOption.IGNORE_CASE)

    override fun onInterrupt() {}
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        val w = Bus.armed ?: return
        if (Bus.kill) { Bus.armed = null; Bus.log("Kill switch: stopped"); return }
        val now = System.currentTimeMillis(); if (now - last < 600) return; last = now
        if (++steps > 120) { Bus.armed = null; Bus.log("Step cap hit, stopped"); return }
        val root = rootInActiveWindow ?: return
        val all = flatten(root)
        val joined = all.joinToString(" ") { label(it) }

        // 1. Payment screen reached -> hand over to the human. Never touch anything here.
        if (payScreenRx.containsMatchIn(joined) && seatsDone) {
            Bus.armed = null; Bus.log("Payment page reached. Your turn!")
            Notif.alert(this, "Seats held. Pay now!", "Complete payment before the hold expires", Notif.bmsIntent(this, null))
            return
        }
        // 2. Proceed button after seats are chosen
        all.firstOrNull { payBtnRx.containsMatchIn(label(it).trim()) }?.let { seatsDone = true; clickUp(it, "Pay button"); return }
        // 3. Seat map
        val seats = all.mapNotNull { n -> seatRx.matchEntire(label(n).trim())?.let { Seat(n, it.groupValues[1], it.groupValues[2].toInt()) } }
            .filter { it.node.isEnabled }
        if (seats.isNotEmpty() && !seatsDone) { pick(w, seats); return }
        // 4. Quantity dialog
        if (joined.contains("how many seats", true) && !qtyDone) {
            all.firstOrNull { label(it).trim() == w.seats.toString() }?.let { clickUp(it, "qty ${w.seats}") }
            all.firstOrNull { label(it).contains("select seats", true) }?.let { clickUp(it, "Select Seats"); qtyDone = true }
            return
        }
        // 5. Theatre + showtime list
        if (!showDone) {
            val th = all.firstOrNull { n -> w.theatres.any { label(n).contains(it, true) } } ?: return
            var p: AccessibilityNodeInfo? = th
            repeat(5) {
                p = p?.parent ?: return@repeat
                val t = flatten(p!!).firstOrNull { timeRx.matches(label(it).trim()) }
                if (t != null) { showDone = true; clickUp(t, "showtime ${label(t)}"); return }
            }
        }
    }

    private data class Seat(val node: AccessibilityNodeInfo, val row: String, val num: Int)
    private fun rowIdx(r: String) = r.fold(0) { a, c -> a * 26 + (c - 'A' + 1) }

    private fun pick(w: Watch, seats: List<Seat>) {
        val lo = if (w.rowFrom.isBlank()) 0 else rowIdx(w.rowFrom.uppercase())
        val hi = if (w.rowTo.isBlank()) 999 else rowIdx(w.rowTo.uppercase())
        val rows = seats.groupBy { it.row }.filter { rowIdx(it.key) in lo..hi }
        val target = if (w.rowFrom.isNotBlank() && w.rowTo.isNotBlank()) (lo + hi) / 2.0
                     else rows.keys.map { rowIdx(it) }.sorted().let { it.getOrElse(it.size * 2 / 3) { 0 } }.toDouble()
        var best: List<Seat>? = null; var bestCost = Double.MAX_VALUE
        for ((r, list) in rows) {
            val s = list.sortedBy { it.num }; val center = s[s.size / 2].num.toDouble()
            for (i in 0..s.size - w.seats) {
                val win = s.subList(i, i + w.seats)
                if (win.last().num - win.first().num != w.seats - 1) continue   // must be adjacent
                val cost = Math.abs(rowIdx(r) - target) * 2 + Math.abs(win.map { it.num }.average() - center)
                if (cost < bestCost) { bestCost = cost; best = win }
            }
        }
        val b = best ?: run { Bus.log("No ${w.seats} adjacent seats in range"); return }
        Bus.log("Best seats: ${b.first().row}${b.map { it.num }}")
        b.forEach { clickUp(it.node, "seat ${it.row}${it.num}") }
        seatsDone = !Bus.dryRun
    }

    private fun label(n: AccessibilityNodeInfo) = (n.text ?: n.contentDescription)?.toString() ?: ""
    private fun flatten(n: AccessibilityNodeInfo, out: MutableList<AccessibilityNodeInfo> = mutableListOf()): List<AccessibilityNodeInfo> {
        out.add(n); for (i in 0 until n.childCount) n.getChild(i)?.let { flatten(it, out) }; return out
    }
    private fun clickUp(n: AccessibilityNodeInfo, what: String) {
        var c: AccessibilityNodeInfo? = n
        while (c != null && !c.isClickable) c = c.parent
        val t = c ?: return
        if (t.isEditable || forbidden.containsMatchIn(label(t)) || forbidden.containsMatchIn(t.viewIdResourceName ?: "")) {
            Bus.log("Refused to touch sensitive field: $what"); return
        }
        if (Bus.dryRun) { Bus.log("DRY-RUN would click: $what"); return }
        Bus.log("Click: $what"); t.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }
}
