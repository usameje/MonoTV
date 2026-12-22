package tv.own.owntv.core.live

import java.text.Normalizer

/**
 * Letters the app's font cannot draw, as the plain letter they stand for. Providers decorate names with
 * small capitals, phonetic letters, boxed and circled letters, which a TV without a wide system font shows as
 * an empty box. Letters of other scripts and the accents of real languages are left alone.
 */
object PlainLetters {
    /** Pairs of a small capital and its letter. Unicode has none for X. */
    private const val SMALL_CAPITALS =
        "ɢgɪiɴnʀrʁrʏyʙbʛgʜhʟlᴀaᴃbᴄcᴅdᴆdᴇeᴊjᴋkᴌlᴍmᴎnᴏoᴐoᴘp" +
        "ᴙrᴚrᴛtᴜuᴠvᴡwᴢzᴣzⱻeꜰfꜱsꞮIꞯqꟺmꭆrᴁæɶœᵻiᵾu"

    /** Pairs of any other letter the font lacks and the plain one. */
    private const val OTHERS =
        "ƀbƁBƂBƃbƆOƇCƈcƊDƋDƌdƎEƐEƑFƓGƔGƖIƗIƘKƙkƚlƜMƞnƟOƤPƥpƩSƫtƬTƭtƮTƱUƲVƳYƴyƵZƶz" +
        "ƷZƺzǝeǤGǥgǮZǯzȠNȡdȤZȥzȴlȵnȶtȺAȻCȼcȽLȾTȿsɀzɃBɅVɆEɇeɈJɉjɊQɋqɌRɍrɎYɏyɐaɑaɒa" +
        "ɓbɔoɕcɖdɗdɘeɚeɛeɜeɝeɟjɠgɡgɣgɤyɥhɦhɨiɩiɫlɬlɭlɯmɰmɱmɳnɵoɷoɸfɹrɺrɻrɼrɽrɾrɿr" +
        "ʂsʃsʄjʆsʇtʈtʊuʋvʌvʍwʎyʐzʑzʒzʓzʚeʝjʞkʠqʮhʯhᴈeᴉiᴑoᴒoᴓoᴖoᴗoᴝuᴟmᵬbᵭdᵮfᵯmᵰnᵱp" +
        "ᵲrᵳrᵴsᵵtᵶzᵷgᵹgᵼiᵽpᵿuᶀbᶁdᶂfᶃgᶄkᶅlᶆmᶇnᶈpᶉrᶊsᶋsᶌvᶍxᶎzᶏaᶐaᶑdᶒeᶓeᶔeᶕeᶖiᶗoᶘsᶙu" +
        "ᶚzẜsẝsỼVỽvỾYỿyⱠLⱡlⱢLⱣPⱤRⱥaⱦtⱧHⱨhⱩKⱪkⱫZⱬzⱭAⱮMⱯAⱰAⱱvⱲWⱳwⱴvⱵHⱶhⱷfⱸeⱹrⱺoⱾSⱿZ" +
        "ꜾCꜿcꝀKꝁkꝂKꝃkꝄKꝅkꝆLꝇlꝈLꝉlꝊOꝋoꝌOꝍoꝐPꝑpꝒPꝓpꝔPꝕpꝖQꝗqꝘQꝙqꝞVꝟvꝢZꝣzꝹDꝺdꝻFꝼfꝽGꝾG" +
        "ꝿgꞀLꞁlꞂRꞃrꞄSꞅsꞆTꞇtꞍHꞎlꞐNꞑnꞒCꞓcꞔcꞕhꞖBꞗbꞘFꞙfꞠGꞡgꞢKꞣkꞤNꞥnꞦRꞧrꞨSꞩsꞪHꞫEꞬGꞭLꞰK" +
        "ꞱTꞲJꞳXꞴBꞵbꞸUꞹuꟂWꟃwꟄCꟅSꟆZꟇDꟈdꟉSꟊsꟋYꟌSꟍsꟘSꟙsꬰaꬲeꬳeꬴeꬵfꬶgꬷlꬸlꬹlꬺmꬻnꬽoꬾoꬿoꭅr" +
        "ꭉrꭋrꭌrꭎuꭒuꭓxꭔxꭕxꭖxꭗxꭘxꭙxꭚyꭤaꭨrʉuɄUƉDᴂæᴯBᴻNᵎi"

    /** Accented letters the font lacks: the letter without its accents. */
    private const val ACCENTED =
        "ſǕǖǗǘǙǚǛǜǞǟǠǡǢǣǨǩǬǭǰǴǵǸǹȞȟȦȧȨȩȮȯḀḁḂḃḄḅḆḇḊḋḐḑḒḓḘḙḚḛḞḟḢḣḦḧḨḩḬḭḰḱḲḳḴḵḸḹḼḽḾḿ" +
        "ṀṁṊṋṔṕṖṗṘṙṜṝṪṫṰṱṲṳṴṵṶṷṼṽṾṿẆẇẈẉẊẋẌẍẐẑẔẕẖẘẙẚẛ"

    private val smallCapitals: Map<Char, Char> = pairs(SMALL_CAPITALS)
    private val others: Map<Char, String> = pairs(OTHERS).mapValues { it.value.toString() } +
        ACCENTED.associateWith { c -> Normalizer.normalize(c.toString(), Normalizer.Form.NFKD).filterNot { Character.getType(it) == Character.NON_SPACING_MARK.toInt() } }

    private fun pairs(text: String): Map<Char, Char> = text.chunked(2).associate { it[0] to it[1] }

    /** [text] with plain letters, its raised letters untouched: they are tags, or [RaisedLetters] reads them. */
    fun of(text: String): String {
        if (text.none { it >= FIRST }) return text
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val code = text.codePointAt(i)
            val c = text[i]
            val small = smallCapitals[c]?.takeUnless { RaisedLetters.raisedAt(text, i) }
            if (small == null && isSmallCapital(c)) { out.append(c); i++; continue }
            when {
                small != null -> out.append(if (capitalAt(text, i)) small.uppercaseChar() else small)
                else -> out.append(others[c] ?: boxed(code) ?: compatible(code) ?: String(Character.toChars(code)))
            }
            i += Character.charCount(code)
        }
        return out.toString()
    }

    internal fun isSmallCapital(c: Char): Boolean = c in smallCapitals

    /** [of], and raised letters plain as well: for a name whose tags are not read. */
    fun flat(text: String): String =
        if (text.none(RaisedLetters::isRaised)) of(text)
        else of(text.map { if (RaisedLetters.isRaised(it)) Normalizer.normalize(it.toString(), Normalizer.Form.NFKC) else it.toString() }.joinToString(""))

    /**
     * A small capital has no case of its own. In a word with lower case it is lower case, also after one
     * capital ("N" and small capitals is "North"); among capitals or alone it reads as a capital.
     */
    private fun capitalAt(text: String, at: Int): Boolean {
        var start = at
        while (start > 0 && text[start - 1].isLetter()) start--
        var end = at
        while (end < text.length && text[end].isLetter()) end++
        val cased = text.substring(start, end).filterNot { it in smallCapitals }
        return cased.none(Char::isLowerCase) && (cased.isEmpty() || cased.count(Char::isUpperCase) > 1 || !text[start].isUpperCase())
    }

    /** Letters in a box or a dark circle, which Unicode does not call letters. */
    private fun boxed(code: Int): String? = BOXED.firstOrNull { code in it..it + 25 }?.let { ('A' + (code - it)).toString() }

    /** Full-width, circled and mathematical letters and digits. A sign such as the trade mark stays. */
    private fun compatible(code: Int): String? {
        if (COMPATIBLE.none { code in it }) return null
        val plain = Normalizer.normalize(String(Character.toChars(code)), Normalizer.Form.NFKC).filter(Char::isLetterOrDigit)
        return plain.takeIf { it.isNotEmpty() && (code !in LETTER_LIKE || it.length == 1) }
    }

    private const val FIRST = '\u017F'
    private val BOXED = listOf(0x1F130, 0x1F150, 0x1F170)
    private val LETTER_LIKE = 0x2100..0x214F
    private val COMPATIBLE = listOf(LETTER_LIKE, 0x2460..0x24FF, 0xFF10..0xFF19, 0xFF21..0xFF3A, 0xFF41..0xFF5A, 0x1D400..0x1D7FF)
}
