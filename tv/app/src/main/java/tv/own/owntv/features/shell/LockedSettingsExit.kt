package tv.own.owntv.features.shell

import tv.own.owntv.core.nav.MainSection

/**
 * Where to go when the Settings PIN prompt is dismissed: back to the section Settings was opened
 * from, or to For you when that section is no longer in the bar.
 */
internal fun sectionAfterLockedSettings(previous: MainSection, visible: Set<MainSection>): MainSection =
    when (previous) {
        MainSection.SEARCH -> previous
        else -> if (previous in visible) previous else MainSection.HOME
    }
