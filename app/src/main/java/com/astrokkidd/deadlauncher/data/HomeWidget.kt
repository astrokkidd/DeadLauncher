package com.astrokkidd.deadlauncher.data

/** Panels that can be placed on the HOME page, in any order. */
enum class HomeWidget(val label: String, val description: String) {
    CLOCK("SYS.CLOCK", "BIG SEVEN-SEGMENT TIME AND DATE"),
    WEATHER("WEATHER", "CONDITIONS FOR YOUR LOCATION"),
    CALENDAR("CALENDAR", "MONTH GRID AND UPCOMING EVENTS"),
    FAVORITES("FAVORITES", "YOUR PINNED APPS"),
    BATTERY("POWER", "BATTERY LEVEL AND CHARGING STATE"),
    MUSIC("MUSIC", "PLAY, PAUSE AND SKIP FOR YOUR MUSIC APP"),
    ;

    companion object {
        val DEFAULT = listOf(CLOCK, WEATHER, CALENDAR, FAVORITES)

        fun parse(raw: String?): List<HomeWidget> =
            raw?.split(',')
                ?.mapNotNull { name -> entries.firstOrNull { it.name == name.trim() } }
                ?.distinct()
                ?: DEFAULT
    }
}

/** Screensaver animations. */
enum class SaverStyle(val label: String) {
    LOGO("BOUNCING LOGO"),
    STARS("STARFIELD"),
    RAIN("ASCII RAIN"),
}
