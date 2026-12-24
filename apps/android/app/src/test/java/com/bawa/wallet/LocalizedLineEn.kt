package com.bawa.wallet

import java.io.File
import java.util.Locale

/**
 * SA-01 batch 13 test support: render a [LocalizedLine] from
 * the shipped English resources (values/strings.xml), so the
 * policy tests keep asserting the exact English safety copy
 * verbatim after the lines moved out of Kotlin. This reads
 * the resource file, never a copy of the copy: rewording a
 * resource breaks the verbatim assertions, as it should.
 */
fun LocalizedLine.en(): String = when (this) {
    is LocalizedLine.Authored -> text
    is LocalizedLine.Resource -> {
        val key = R.string::class.java.fields
            .firstOrNull { it.getInt(null) == resId }?.name
            ?: error("no R.string field for resId $resId")
        val template = englishStrings()[key]
            ?: error("no English string resource for $key")
        if (args.isEmpty()) {
            template
        } else {
            String.format(Locale.US, template, *args.toTypedArray())
        }
    }
}

private var cachedEnglish: Map<String, String>? = null

private fun englishStrings(): Map<String, String> {
    cachedEnglish?.let { return it }
    val file = listOf(
        File("src/main/res/values/strings.xml"),
        File("app/src/main/res/values/strings.xml"),
    ).first { it.exists() }
    val parsed = Regex("""<string name="([^"]+)">(.*?)</string>""")
        .findAll(file.readText())
        .associate { match ->
            match.groupValues[1] to match.groupValues[2]
                .replace("\\'", "'")
                .replace("\\\"", "\"")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
        }
    cachedEnglish = parsed
    return parsed
}
