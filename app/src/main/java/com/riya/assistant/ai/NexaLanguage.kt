package com.riya.assistant.ai

/**
 * Telugu-first language handling: default tag, greetings, spoken-form mapping,
 * "continue in English/Telugu" parsing, and Telugu-script -> English command-word normalisation
 * (Google's te-IN recogniser writes English words like "open chrome" in Telugu script).
 */
object NexaLanguage {
    const val TELUGU = "te-IN"
    const val ENGLISH = "en-IN"

    private const val GREETING_TE = "Hmm"
    private const val GREETING_EN = "Hmm"
    const val SWITCHED_EN = "Okay, let's continue in English."
    const val SWITCHED_TE = "Sare, Telugu lo matladukundam."

    fun isTelugu(tag: String) = tag.lowercase().startsWith("te")

    fun greeting(tag: String) = if (isTelugu(tag)) GREETING_TE else GREETING_EN

    fun hasTeluguScript(s: String) = s.any { it in '\u0C00'..'\u0C7F' }

    fun hasDevanagariScript(s: String) = s.any { it in '\u0900'..'\u097F' }

    // Shown in Latin letters, spoken in Telugu script so the Telugu voice pronounces it correctly.
    private val spokenTelugu = mapOf(
        GREETING_TE to "Hmm",
        SWITCHED_TE to "సరే, తెలుగులో మాట్లాడుకుందాం"
    )

    fun spokenForm(text: String, tag: String): String =
        if (isTelugu(tag)) spokenTelugu[text] ?: text else text

    // ---- "let's continue in English" ----
    private val noSwitchPrefix = Regex("""^(search|play|open|call|whatsapp|translate|type|write|dictate|weather|google|look up|convert|calculate|how|what|why|who|when|where|meaning|tell me|explain)\b""")
    private val switchVerb = Regex("""\b(continue|speak|talk|switch|change|use|reply|respond|answer|matladu|maatladu|mattladu|matladandi|cheppu|lets|let's|let us|lo|in|set|go)\b""")

    fun parseSwitch(input: String): String? {
        val t = normalize(input).lowercase().replace(Regex("""[.,!?]+"""), " ").replace(Regex("""\s+"""), " ").trim()
        if (t.isEmpty() || t.split(' ').size > 9) return null
        if (noSwitchPrefix.containsMatchIn(t)) return null
        val en = t.contains("english") || t.contains("inglish")
        val te = t.contains("telugu")
        if (en == te) return null
        if (!switchVerb.containsMatchIn(t)) return null
        return if (en) ENGLISH else TELUGU
    }

    // ---- Telugu script -> English command words ----
    private val map: List<Pair<String, String>> = listOf(
        "తెలుగులో" to " telugu lo ", "ఇంగ్లీషులో" to " english lo ", "ఇంగ్లీష్‌లో" to " english lo ", "ఇంగ్లిష్‌లో" to " english lo ",
        "ఇంగ్లీష్" to " english ", "ఇంగ్లీషు" to " english ", "ఇంగ్లిష్" to " english ", "తెలుగు" to " telugu ",
        "మేఘన" to " meghana ", "మేఘనా" to " meghana ", "మేఘ్న" to " meghna ", "మేఘా" to " megha ", "మేఘ" to " megha ", "మాగ్నా" to " magna ", "మెఘనా" to " meghana ", "మెఘన" to " meghana ", "రక్షి" to " rakshi ", "రాక్షి" to " rakshi ", "రక్షీ" to " rakshi ", "రాఖీ" to " rakshi ", "రక్షా" to " rakshi ",
        "హే" to " hey ", "ఓకే" to " ok ", "హాయ్" to " hi ",
        "మాట్లాడండి" to " matladandi ", "మాట్లాడు" to " matladu ", "చెప్పు" to " cheppu ", "మార్చు" to " change ",
        "కంటిన్యూ" to " continue ", "లెట్స్" to " let's ", "స్పీక్" to " speak ", "టాక్" to " talk ", "స్విచ్" to " switch ",
        "వెనక్కి వెళ్ళు" to " go back ", "వెనక్కి వెళ్లు" to " go back ", "హోమ్ కి వెళ్ళు" to " go home ", "హోమ్‌కి వెళ్ళు" to " go home ",
        "ఓపెన్" to " open ", "క్రోమ్" to " chrome ", "యూట్యూబ్" to " youtube ", "స్పాటిఫై" to " spotify ",
        "ఇన్స్టాగ్రామ్" to " instagram ", "ఇన్‌స్టాగ్రామ్" to " instagram ", "వాట్సాప్" to " whatsapp ", "వాట్సప్" to " whatsapp ",
        "బ్యాక్" to " back ", "హోమ్" to " home ", "గో" to " go ",
        "నెక్స్ట్" to " next ", "ప్రివియస్" to " previous ", "ప్రీవియస్" to " previous ", "స్కిప్" to " skip ",
        "ప్లే" to " play ", "పాజ్" to " pause ", "రెజ్యూమ్" to " resume ", "రిజ్యూమ్" to " resume ", "స్టాప్" to " stop ",
        "సెర్చ్" to " search ", "సాంగ్" to " song ", "పాట" to " song ", "వీడియో" to " video ", "రీల్" to " reel ", "షార్ట్" to " short ",
        "లో" to " lo ", "లాక్" to " lock ", "కాల్" to " call ", "ఇన్" to " in "
    ).sortedByDescending { it.first.length }

    fun normalize(text: String): String {
        if (!hasTeluguScript(text)) return text
        var out = text
        for ((te, en) in map) out = out.replace(te, en)
        return out.replace(Regex("""\s+"""), " ").trim()
    }
}
