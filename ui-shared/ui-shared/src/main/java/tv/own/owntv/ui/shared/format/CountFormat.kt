package tv.own.owntv.ui.shared.format

import java.text.NumberFormat

/** A whole count grouped as the device's language writes it: 1284 is "1,284" in English. */
fun formatCount(count: Int): String = NumberFormat.getIntegerInstance().format(count)
