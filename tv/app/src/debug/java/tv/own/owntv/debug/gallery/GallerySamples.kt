package tv.own.owntv.debug.gallery

internal class Title(val id: Int, val name: String, val year: String?, val rating: Double?)

internal class Channel(val id: Int, val name: String, val programme: String?, val progress: Float?)

private fun titles(vararg names: String) = names.mapIndexed { index, name ->
    Title(
        id = index,
        name = name,
        // The third has neither, to show the empty line.
        year = if (index % 5 == 4 || index == 2) null else (2025 - index % 7).toString(),
        rating = if (index % 4 == 3 || index == 2) null else 8.9 - index % 6 * 0.6,
    )
}

internal val films = titles(
    "حكاية المدينة التي لا تنام على ضفاف النهر العظيم", "The Long Road Home", "مملكة الرياح",
    "Northern Lights", "جزيرة الأحلام", "A Very Long English Film Title That Will Not Fit",
    "بيت من زجاج", "Echo Valley", "صقور الجنوب", "Paper Boats", "ليالي الحي القديم", "Glass Harbor",
    "رحلة إلى المجهول",
)

internal val stills = titles(
    "الحلقة الأخيرة من موسم الخريف الطويل", "Signal Fire", "طريق الحرير", "Low Tide",
    "عائلة الحاج محمود", "The Cartographer", "ضوء في آخر الشارع", "Winter Garden",
)

internal val series = titles(
    "مسلسل أيام العز والمجد في حارة الياسمين الشرقية", "يوميات طبيب في قرية بعيدة عن كل شيء",
    "أسرار البيت الكبير: الجزء الثاني", "على خطى الأجداد في صحراء الربع الخالي", "Harbor Street",
    "حين يعود الغائبون إلى ديارهم بعد سنين طويلة", "قهوة الصباح", "The Night Desk",
)

internal val channels = listOf(
    Channel(0, "الأخبار الأولى", "نشرة الظهيرة مع آخر المستجدات", 0.35f),
    Channel(1, "Sports One International HD", "Championship Final: the second half, live from the stadium", 0.8f),
    Channel(2, "قناة الوثائقية العالمية", "أعماق المحيط الهادئ", 0.1f),
    Channel(3, "Cinema Gold", "Midnight Feature", 0.55f),
    Channel(4, "أطفال المستقبل", "مغامرات سلمى وياسر", 0.95f),
    Channel(5, "Nature HD", null, null),
    Channel(6, "دراما الشرق", "حلقة جديدة", 0.6f),
    Channel(7, "Music Box", "Top Twenty", 0.2f),
)

internal val englishTabs = listOf("For you", "Live", "Movies", "Series", "Sports", "Library")
internal val arabicTabs = listOf("لك", "مباشر", "أفلام", "مسلسلات", "رياضة", "المكتبة")

internal const val englishStory =
    "A surveyor follows an old map past the last village, where the river changes course every spring " +
        "and nobody agrees on which bank the story began."
internal const val arabicStory =
    "يتبع مسّاحٌ خريطة قديمة إلى ما بعد القرية الأخيرة، حيث يغيّر النهر مجراه كل ربيع، " +
        "ولا يتفق أحد على الضفة التي بدأت منها الحكاية."
