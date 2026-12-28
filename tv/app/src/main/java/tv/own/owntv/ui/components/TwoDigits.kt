package tv.own.owntv.ui.components

import tv.own.owntv.ui.shared.format.westernDigits

/** A clock number as two Western digits, "07". */
internal fun twoDigits(n: Int): String = n.toString().padStart(2, '0').westernDigits()
