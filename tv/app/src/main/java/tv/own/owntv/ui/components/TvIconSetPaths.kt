package tv.own.owntv.ui.components

/**
 * The marks redrawn so that every icon reads as one set: a 24-unit grid, one 2-unit line, round caps, softened
 * corners, nothing solid. Laid over [TvGlyphPaths] and the shared glyphs in [OwnTVIcon].
 */
internal val TvIconSetPaths: Map<OwnTVIcon, String> = mapOf(
    // The speaker of VOLUME_HIGH with one wave, and with a cross.
    OwnTVIcon.VOLUME_LOW to "M4 9.5h3.5L12 5.5v13l-4.5-4H4zM15.5 9a4.2 4.2 0 0 1 0 6",
    OwnTVIcon.VOLUME_MUTE to "M4 9.5h3.5L12 5.5v13l-4.5-4H4zM16 9.5l5 5M21 9.5l-5 5",
    // The transport marks: triangles with the rounded corners of PLAY.
    OwnTVIcon.REWIND to "M9.92 5.72Q11.5 4.5 11.5 6.5L11.5 17.5Q11.5 19.5 9.92 18.28L3.38 13.22Q1.8 12 3.38 10.78ZM19.92 5.72Q21.5 4.5 21.5 6.5L21.5 17.5Q21.5 19.5 19.92 18.28L13.38 13.22Q11.8 12 13.38 10.78Z",
    OwnTVIcon.FORWARD to "M14.08 5.72Q12.5 4.5 12.5 6.5L12.5 17.5Q12.5 19.5 14.08 18.28L20.62 13.22Q22.2 12 20.62 10.78ZM4.08 5.72Q2.5 4.5 2.5 6.5L2.5 17.5Q2.5 19.5 4.08 18.28L10.62 13.22Q12.2 12 10.62 10.78Z",
    OwnTVIcon.SKIP_PREVIOUS to "M17.36 5.64Q19 4.5 19 6.5L19 17.5Q19 19.5 17.36 18.36L9.84 13.14Q8.2 12 9.84 10.86ZM5 5v14",
    OwnTVIcon.SKIP_NEXT to "M6.64 5.64Q5 4.5 5 6.5L5 17.5Q5 19.5 6.64 18.36L14.16 13.14Q15.8 12 14.16 10.86ZM19 5v14",
    // SKIP_NEXT under a forward arrow: it goes on by itself.
    OwnTVIcon.AUTOPLAY_NEXT to "M6.37 10.83Q5 10 5 11.6L5 19.4Q5 21 6.37 20.17L12.63 16.33Q14 15.5 12.63 14.67ZM18 10.5v10M4.5 6.2a10.5 10.5 0 0 1 13.5 0M18.3 2.6v3.8h-3.8",
    // Circles r9: start, stop, done.
    OwnTVIcon.PLAY_CIRCLE to "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0zM11 8.67Q10 8 10 9.2L10 14.8Q10 16 11 15.33L15 12.67Q16 12 15 11.33Z",
    OwnTVIcon.STOP_CIRCLE to "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0zM9.2 9.2h5.6v5.6H9.2z",
    OwnTVIcon.CHECK_CIRCLE to "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0zM8 12.3l2.8 2.8 5.4-5.8",
    // Two servers, one above the other. The globe is only LANGUAGE.
    OwnTVIcon.NETWORK to "M5.5 3H18.5A2.5 2.5 0 0 1 21 5.5V7.5A2.5 2.5 0 0 1 18.5 10H5.5A2.5 2.5 0 0 1 3 7.5V5.5A2.5 2.5 0 0 1 5.5 3ZM5.5 14H18.5A2.5 2.5 0 0 1 21 16.5V18.5A2.5 2.5 0 0 1 18.5 21H5.5A2.5 2.5 0 0 1 3 18.5V16.5A2.5 2.5 0 0 1 5.5 14ZM7 6.5h.01M7 17.5h.01M12 6.5h5M12 17.5h5",
    // A name tag: DNS is the address book.
    OwnTVIcon.DNS to "M5.5 3H12a2.5 2.5 0 0 1 1.8.7l6.4 6.5a2.5 2.5 0 0 1 0 3.5l-6.5 6.5a2.5 2.5 0 0 1-3.5 0L3.7 13.8A2.5 2.5 0 0 1 3 12V5.5A2.5 2.5 0 0 1 5.5 3zM8 8h.01",
    // LIVE_TV with clock hands: television from an earlier time.
    OwnTVIcon.CATCHUP to "M5.5 6H18.5A3 3 0 0 1 21.5 9V17A3 3 0 0 1 18.5 20H5.5A3 3 0 0 1 2.5 17V9A3 3 0 0 1 5.5 6zM8 2.5l4 3.5 4-3.5M12 9.8V13.3l2.8 1.7",
    // The sun behind a cloud.
    OwnTVIcon.WEATHER to "M8.2 2.4v.5M2 8.6h.5M3.8 4.2l.3.3M12.6 4.2l-.3.3M5.9 10.6A3 3 0 1 1 11 7.5M9 21h8.3a3.7 3.7 0 0 0 .4-7.4a5 5 0 0 0-9.5 1a3.2 3.2 0 0 0 .8 6.4z",
    // An arrow to a wall: to the first place, to the last.
    OwnTVIcon.PAGE_TOWARD_FIRST to "M4 5v14M20 12H9M13.5 7L8.5 12l5 5",
    OwnTVIcon.PAGE_TOWARD_LAST to "M20 5v14M4 12h11M10.5 7l5 5-5 5",
    // DOWNLOADS with the arrow turned up; the two stand together in Local sync.
    OwnTVIcon.SEND to "M12 15V3M7 8l5-5 5 5M4 17v2a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-2",
    // A note.
    OwnTVIcon.AUDIO to "M6 17.5a2.8 2.8 0 1 0 5.6 0a2.8 2.8 0 1 0-5.6 0M11.6 17.5V4.5l6 2.3v4l-6-2.3",
    // A screen with PLAY in it.
    OwnTVIcon.VIDEO to "M6 5H18A3 3 0 0 1 21 8V16A3 3 0 0 1 18 19H6A3 3 0 0 1 3 16V8A3 3 0 0 1 6 5ZM11.02 9.03Q10 8.4 10 9.6L10 14.4Q10 15.6 11.02 14.97L14.78 12.63Q15.8 12 14.78 11.37Z",
    // A screen; the small one inside is in TvGlyphSolids.
    OwnTVIcon.PIP to "M5.5 4.5H18.5A3 3 0 0 1 21.5 7.5V16.5A3 3 0 0 1 18.5 19.5H5.5A3 3 0 0 1 2.5 16.5V7.5A3 3 0 0 1 5.5 4.5Z",
    // A list with PLAY at its end.
    OwnTVIcon.PLAYLIST to "M4 7h12M4 12h12M4 17h6M15.75 14.36Q14.8 13.8 14.8 14.9L14.8 19.5Q14.8 20.6 15.75 20.04L19.65 17.76Q20.6 17.2 19.65 16.64Z",
    // A bulb: the light around the picture.
    OwnTVIcon.GLOW to "M9 17.5c0-2-3-3.7-3-7.5a6 6 0 0 1 12 0c0 3.8-3 5.5-3 7.5zM10 21h4",
    // A record button; its dot is in TvGlyphSolids.
    OwnTVIcon.RECORDINGS to "M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0z",
    // Waves to both sides of a dot: on the air.
    OwnTVIcon.LIVE_DOT to "M12 12h.01M8.5 8.5a5 5 0 0 0 0 7M15.5 8.5a5 5 0 0 1 0 7M5.3 5.3a9.5 9.5 0 0 0 0 13.4M18.7 5.3a9.5 9.5 0 0 1 0 13.4",
    // A row inside the corners of a frame.
    OwnTVIcon.FOCUS_HIGHLIGHT to "M9 8.5H15A2 2 0 0 1 17 10.5V13.5A2 2 0 0 1 15 15.5H9A2 2 0 0 1 7 13.5V10.5A2 2 0 0 1 9 8.5ZM3 8V6a2 2 0 0 1 2-2h2M17 4h2a2 2 0 0 1 2 2v2M21 16v2a2 2 0 0 1-2 2h-2M7 20H5a2 2 0 0 1-2-2v-2",
    // A bin with rounded corners.
    OwnTVIcon.TRASH to "M4 7h16M9 7V5a1.5 1.5 0 0 1 1.5-1.5h3A1.5 1.5 0 0 1 15 5v2M6 7l.8 11.2A2 2 0 0 0 8.8 20h6.4a2 2 0 0 0 2-1.8L18 7",
    // The Developer page.
    OwnTVIcon.CODE to "M8.5 7L3.5 12l5 5M15.5 7l5 5-5 5",
    // A television with an arrow into it: the update is about to be installed.
    OwnTVIcon.INSTALL to "M9 21h6M12 17v4M5 3.5h14a2.5 2.5 0 0 1 2.5 2.5v8.5A2.5 2.5 0 0 1 19 17H5a2.5 2.5 0 0 1-2.5-2.5V6A2.5 2.5 0 0 1 5 3.5zM12 6.5v7M9 10.7l3 3 3-3",
)

/** The one solid part inside an outline: the small screen of picture in picture. */
internal val TvGlyphSolids: Map<OwnTVIcon, String> = mapOf(
    OwnTVIcon.RECORDINGS to "M9 12a3 3 0 1 0 6 0a3 3 0 1 0-6 0z",
    OwnTVIcon.PIP to "M11.9 11H17.3A1.4 1.4 0 0 1 18.7 12.4V15.3A1.4 1.4 0 0 1 17.3 16.7H11.9A1.4 1.4 0 0 1 10.5 15.3V12.4A1.4 1.4 0 0 1 11.9 11Z",
)
