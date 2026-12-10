package org.fossify.filemanager.helpers

/**
 * The naming rules behind batch rename, kept free of Android so they can be tested on their own.
 * A file keeps its extension; a folder keeps its whole name.
 */
object RenamePlan {
    /** How many digits the numbering needs, so 9 does not come out wider than 10. */
    fun digitsFor(count: Int, startNumber: Int): Int {
        val last = startNumber + (count - 1).coerceAtLeast(0)
        return last.toString().length.coerceAtLeast(1)
    }

    fun newName(
        originalName: String,
        isDirectory: Boolean,
        prefix: String,
        suffix: String,
        numbering: Boolean,
        startNumber: Int,
        index: Int,
        digits: Int,
    ): String {
        val dot = if (isDirectory) -1 else originalName.lastIndexOf('.')
        val base = if (dot > 0) originalName.substring(0, dot) else originalName
        val extension = if (dot > 0) originalName.substring(dot) else ""
        val number = if (numbering) {
            (startNumber + index).toString().padStart(digits, '0')
        } else {
            ""
        }
        val newBase = prefix + base + number + suffix
        return newBase.trim().ifEmpty { base } + extension
    }

    /** The new names for a list of items, in the same order. */
    fun names(
        originals: List<Pair<String, Boolean>>,
        prefix: String,
        suffix: String,
        numbering: Boolean,
        startNumber: Int,
    ): List<String> {
        val digits = digitsFor(originals.size, startNumber)
        return originals.mapIndexed { index, (name, isDirectory) ->
            newName(name, isDirectory, prefix, suffix, numbering, startNumber, index, digits)
        }
    }

    /** A free name when the target already exists: "name (2).ext", "name (3).ext" and so on. */
    fun uniqueName(targetName: String, taken: (String) -> Boolean): String {
        if (!taken(targetName)) {
            return targetName
        }

        val dot = targetName.lastIndexOf('.')
        val base = if (dot > 0) targetName.substring(0, dot) else targetName
        val extension = if (dot > 0) targetName.substring(dot) else ""
        var counter = 2
        while (counter < 1000) {
            val candidate = "$base ($counter)$extension"
            if (!taken(candidate)) {
                return candidate
            }
            counter++
        }
        return targetName
    }
}
