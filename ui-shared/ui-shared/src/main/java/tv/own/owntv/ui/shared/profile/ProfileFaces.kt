package tv.own.owntv.ui.shared.profile

// Written by a script from docs/design/avatars/expressions.py: change the drawing there, not here.

internal enum class FaceColour { INK, GROUND, TONGUE }

/** One shape of a face on a 200 x 200 field: filled, or a round line when [line] is above 0. */
internal class FacePart(val path: String, val colour: FaceColour, val line: Float, val alpha: Float)

/** [shade] is the face's place in the five steps from a light ground to a dark one, [tilt] its turn in degrees. */
internal class Face(val shade: Int, val tilt: Float, val parts: List<FacePart>)

private fun part(path: String, colour: FaceColour = FaceColour.INK, line: Float = 0f, alpha: Float = 1f) = FacePart(path, colour, line, alpha)

/** The 20 faces a profile can have. */
internal val ProfileFaces: List<Face> = listOf(
    Face(0, 0f, listOf(
        part("M60 78 A10 13 0 1 1 80 78 A10 13 0 1 1 60 78Z"),
        part("M70 74 A3 3 0 1 1 76 74 A3 3 0 1 1 70 74Z", FaceColour.GROUND),
        part("M120 78 A10 13 0 1 1 140 78 A10 13 0 1 1 120 78Z"),
        part("M130 74 A3 3 0 1 1 136 74 A3 3 0 1 1 130 74Z", FaceColour.GROUND),
        part("M70 114 Q100 142 130 114", line = 8.5f),
    )),
    Face(2, 0f, listOf(
        part("M58 82 Q70 63 82 82", line = 8.5f),
        part("M118 82 Q130 63 142 82", line = 8.5f),
        part("M62 108 H138 C138 136 122 152 100 152 C78 152 62 136 62 108Z"),
        part("M78 145 C82 131 118 131 122 145 C116 150 108 152 100 152 C92 152 84 150 78 145Z", FaceColour.TONGUE),
    )),
    Face(1, -5f, listOf(
        part("M60 78 A10 13 0 1 1 80 78 A10 13 0 1 1 60 78Z"),
        part("M70 74 A3 3 0 1 1 76 74 A3 3 0 1 1 70 74Z", FaceColour.GROUND),
        part("M117 80 H143", line = 8.5f),
        part("M74 116 Q106 138 132 110", line = 8.5f),
    )),
    Face(3, 3f, listOf(
        part("M34 64 H166 C168 64 169 66 169 68 C168 92 154 101 138 101 C120 101 110 90 107 76 H93 C90 90 80 101 62 101 C46 101 32 92 31 68 C31 66 32 64 34 64Z"),
        part("M48 73 L62 73 L52 90Z M124 73 L138 73 L128 90Z", FaceColour.GROUND, alpha = 0.35f),
        part("M80 128 Q104 138 126 122", line = 8.5f),
    )),
    Face(4, -4f, listOf(
        part("M58 78 Q70 92 82 78", line = 8.5f),
        part("M118 78 Q130 92 142 78", line = 8.5f),
        part("M91 124 A9 11 0 1 1 109 124 A9 11 0 1 1 91 124Z"),
        part("M146 34 H164 L146 54 H164", line = 5.5f),
    )),
    Face(3, 0f, listOf(
        part("M58 80 A12 15.6 0 1 1 82 80 A12 15.6 0 1 1 58 80Z"),
        part("M69.4 76 A3.6 3.6 0 1 1 76.6 76 A3.6 3.6 0 1 1 69.4 76Z", FaceColour.GROUND),
        part("M118 80 A12 15.6 0 1 1 142 80 A12 15.6 0 1 1 118 80Z"),
        part("M129.4 76 A3.6 3.6 0 1 1 136.6 76 A3.6 3.6 0 1 1 129.4 76Z", FaceColour.GROUND),
        part("M56 48 Q69 39 82 46", line = 7f),
        part("M118 46 Q131 39 144 48", line = 7f),
        part("M87 132 A13 16 0 1 1 113 132 A13 16 0 1 1 87 132Z"),
    )),
    Face(4, 5f, listOf(
        part("M68 98 C41 80 51 58 68 71 C85 58 95 80 68 98Z"),
        part("M132 98 C105 80 115 58 132 71 C149 58 159 80 132 98Z"),
        part("M74 118 Q100 142 126 118", line = 8.5f),
    )),
    Face(0, -4f, listOf(
        part("M33 106 A13 8 0 1 1 59 106 A13 8 0 1 1 33 106Z", alpha = 0.22f),
        part("M141 106 A13 8 0 1 1 167 106 A13 8 0 1 1 141 106Z", alpha = 0.22f),
        part("M58 78 Q70 92 82 78", line = 8.5f),
        part("M118 78 Q130 92 142 78", line = 8.5f),
        part("M88 118 Q100 128 112 118", line = 8.5f),
    )),
    Face(2, 4f, listOf(
        part("M57 78 H83 A13 15 0 0 1 57 78Z"),
        part("M71.2 83 A2.8 2.8 0 1 1 76.8 83 A2.8 2.8 0 1 1 71.2 83Z", FaceColour.GROUND),
        part("M117 78 H143 A13 15 0 0 1 117 78Z"),
        part("M131.2 83 A2.8 2.8 0 1 1 136.8 83 A2.8 2.8 0 1 1 131.2 83Z", FaceColour.GROUND),
        part("M52 60 L84 72", line = 8.5f),
        part("M148 60 L116 72", line = 8.5f),
        part("M70 118 Q110 142 136 108", line = 8.5f),
    )),
    Face(1, 0f, listOf(
        part("M68.0 61.0L72.7 72.5L85.1 73.4L75.6 81.5L78.6 93.6L68.0 87.0L57.4 93.6L60.4 81.5L50.9 73.4L63.3 72.5Z"),
        part("M68.0 61.0L72.7 72.5L85.1 73.4L75.6 81.5L78.6 93.6L68.0 87.0L57.4 93.6L60.4 81.5L50.9 73.4L63.3 72.5Z", line = 4f),
        part("M132.0 61.0L136.7 72.5L149.1 73.4L139.6 81.5L142.6 93.6L132.0 87.0L121.4 93.6L124.4 81.5L114.9 73.4L127.3 72.5Z"),
        part("M132.0 61.0L136.7 72.5L149.1 73.4L139.6 81.5L142.6 93.6L132.0 87.0L121.4 93.6L124.4 81.5L114.9 73.4L127.3 72.5Z", line = 4f),
        part("M72 114 H128 C128 138 116 148 100 148 C84 148 72 138 72 114Z"),
    )),
    Face(1, 4f, listOf(
        part("M64 78 A10 13 0 1 1 84 78 A10 13 0 1 1 64 78Z"),
        part("M75 72 A3 3 0 1 1 81 72 A3 3 0 1 1 75 72Z", FaceColour.GROUND),
        part("M124 78 A10 13 0 1 1 144 78 A10 13 0 1 1 124 78Z"),
        part("M135 72 A3 3 0 1 1 141 72 A3 3 0 1 1 135 72Z", FaceColour.GROUND),
        part("M58 52 Q70 46 84 53", line = 7f),
        part("M120 50 L148 41", line = 7f),
        part("M84 124 L118 117", line = 8.5f),
    )),
    Face(0, -5f, listOf(
        part("M60 78 A10 13 0 1 1 80 78 A10 13 0 1 1 60 78Z"),
        part("M70 74 A3 3 0 1 1 76 74 A3 3 0 1 1 70 74Z", FaceColour.GROUND),
        part("M118 82 Q130 63 142 82", line = 8.5f),
        part("M66 110 H134", line = 8.5f),
        part("M94 112 H126 V130 C126 151 94 151 94 130Z"),
        part("M110 116 V128", FaceColour.GROUND, line = 4f),
    )),
    Face(3, 0f, listOf(
        part("M57 74 H83 A13 15 0 0 1 57 74Z"),
        part("M71.2 79 A2.8 2.8 0 1 1 76.8 79 A2.8 2.8 0 1 1 71.2 79Z", FaceColour.GROUND),
        part("M117 74 H143 A13 15 0 0 1 117 74Z"),
        part("M131.2 79 A2.8 2.8 0 1 1 136.8 79 A2.8 2.8 0 1 1 131.2 79Z", FaceColour.GROUND),
        part("M55 74 H85", line = 8.5f),
        part("M115 74 H145", line = 8.5f),
        part("M82 122 H118", line = 8.5f),
    )),
    Face(4, 5f, listOf(
        part("M58 82 Q70 63 82 82", line = 8.5f),
        part("M118 82 Q130 63 142 82", line = 8.5f),
        part("M68 112 Q100 146 132 112", line = 8.5f),
        part("M33 106 A13 8 0 1 1 59 106 A13 8 0 1 1 33 106Z", alpha = 0.22f),
        part("M141 106 A13 8 0 1 1 167 106 A13 8 0 1 1 141 106Z", alpha = 0.22f),
    )),
    Face(0, -3f, listOf(
        part("M60 82 A10 13 0 1 1 80 82 A10 13 0 1 1 60 82Z"),
        part("M67 76 A3 3 0 1 1 73 76 A3 3 0 1 1 67 76Z", FaceColour.GROUND),
        part("M120 82 A10 13 0 1 1 140 82 A10 13 0 1 1 120 82Z"),
        part("M127 76 A3 3 0 1 1 133 76 A3 3 0 1 1 127 76Z", FaceColour.GROUND),
        part("M56 60 Q68 50 82 50", line = 7f),
        part("M144 60 Q132 50 118 50", line = 7f),
        part("M80 128 Q100 112 120 128", line = 8.5f),
    )),
    Face(2, 0f, listOf(
        part("M45 78 A23 23 0 1 1 91 78 A23 23 0 1 1 45 78Z", line = 7f),
        part("M60.5 79 A7.5 9.8 0 1 1 75.5 79 A7.5 9.8 0 1 1 60.5 79Z"),
        part("M67.8 76 A2.2 2.2 0 1 1 72.2 76 A2.2 2.2 0 1 1 67.8 76Z", FaceColour.GROUND),
        part("M109 78 A23 23 0 1 1 155 78 A23 23 0 1 1 109 78Z", line = 7f),
        part("M124.5 79 A7.5 9.8 0 1 1 139.5 79 A7.5 9.8 0 1 1 124.5 79Z"),
        part("M131.8 76 A2.2 2.2 0 1 1 136.2 76 A2.2 2.2 0 1 1 131.8 76Z", FaceColour.GROUND),
        part("M91 74 Q100 68 109 74", line = 7f),
        part("M80 124 Q100 138 120 124", line = 8.5f),
    )),
    Face(3, 4f, listOf(
        part("M60 78 A10 13 0 1 1 80 78 A10 13 0 1 1 60 78Z"),
        part("M70 74 A3 3 0 1 1 76 74 A3 3 0 1 1 70 74Z", FaceColour.GROUND),
        part("M120 78 A10 13 0 1 1 140 78 A10 13 0 1 1 120 78Z"),
        part("M130 74 A3 3 0 1 1 136 74 A3 3 0 1 1 130 74Z", FaceColour.GROUND),
        part("M66 110 H134 C134 126 124 138 100 138 C76 138 66 126 66 110Z"),
        part("M74 113 H126 C126 121 120 124 100 124 C80 124 74 121 74 113Z", FaceColour.GROUND),
    )),
    Face(1, 0f, listOf(
        part("M58 68 L82 80 L58 92", line = 8.5f),
        part("M142 68 L118 80 L142 92", line = 8.5f),
        part("M62 108 H138 C138 136 122 152 100 152 C78 152 62 136 62 108Z"),
        part("M78 145 C82 131 118 131 122 145 C116 150 108 152 100 152 C92 152 84 150 78 145Z", FaceColour.TONGUE),
    )),
    Face(0, -3f, listOf(
        part("M60 78 A10 13 0 1 1 80 78 A10 13 0 1 1 60 78Z"),
        part("M70 74 A3 3 0 1 1 76 74 A3 3 0 1 1 70 74Z", FaceColour.GROUND),
        part("M120 78 A10 13 0 1 1 140 78 A10 13 0 1 1 120 78Z"),
        part("M130 74 A3 3 0 1 1 136 74 A3 3 0 1 1 130 74Z", FaceColour.GROUND),
        part("M70 116 Q100 132 130 116", line = 8.5f),
        part("M100 105 C94 94 74 92 66 106 C76 114 92 114 100 105 C108 114 124 114 134 106 C126 92 106 94 100 105Z"),
    )),
    Face(2, -6f, listOf(
        part("M26 78 C26 -2 174 -2 174 78", line = 9f),
        part("M16 79 A11 11 0 0 1 38 79 V99 A11 11 0 0 1 16 99Z"),
        part("M162 79 A11 11 0 0 1 184 79 V99 A11 11 0 0 1 162 99Z"),
        part("M58 82 Q70 63 82 82", line = 8.5f),
        part("M118 82 Q130 63 142 82", line = 8.5f),
        part("M78 118 Q104 136 124 114", line = 8.5f),
    )),
)
