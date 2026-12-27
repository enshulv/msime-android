package app.msime.android.packs

import java.io.File

private const val LARGEST_MANIFEST = 256 * 1024
private const val SCHEMA = 1L
private const val NAME_BYTES = 80
private const val VERSION_BYTES = 32
private const val LICENSE_BYTES = 64
private const val AUTHOR_BYTES = 120
private const val DESCRIPTION_BYTES = 500
private val LICENSE = Regex("[A-Za-z0-9 .+()-]+")
private const val MODE_KEYS = "keys"
private const val MODE_SEQUENCE = "sequence"

private val COMMON = arrayOf(
    "schema_version", "kind", "id", "name", "version", "license", "author", "description", "permissions"
)

object PackManifest {
    fun read(directory: File): Pack {
        val table = parse(manifestIn(directory))
        val fields = Fields(table, "")
        val kind = PackKind.of(fields.string("kind")) ?: refuse(PackProblem.FIELD, "kind")
        if (unused(kind, table)) return unusedPack(kind, table, directory.name)
        val files = PackFiles(directory)
        fields.integer("schema_version", SCHEMA..SCHEMA)
        val id = fields.string("id").also { fields.check("id", validPackId(it)) }
        val name = fields.text("name", NAME_BYTES)
        val version = fields.text("version", VERSION_BYTES)
        val license = fields.text("license", LICENSE_BYTES).also { fields.check("license", LICENSE.matches(it)) }
        val author = fields.optionalText("author", AUTHOR_BYTES)
        val description = fields.optionalText("description", DESCRIPTION_BYTES)
        fields.emptyListOrAbsent("permissions")
        val content = content(kind, fields, files, id, name)
        files.refuseStrays()
        return Pack(kind, id, name, version, license, author, description, content)
    }

    private fun manifestIn(directory: File): File {
        val file = File(directory, MANIFEST)
        if (!file.isFile) refuse(PackProblem.NO_MANIFEST)
        if (file.length() > LARGEST_MANIFEST) refuse(PackProblem.MANIFEST_TOO_LARGE)
        return file
    }

    private fun parse(file: File): Map<String, Any> {
        val text = decodeUtf8(file.readBytes()) ?: refuse(PackProblem.MANIFEST_UNREADABLE)
        return try {
            parseToml(text)
        } catch (error: RuntimeException) {
            refuse(PackProblem.MANIFEST_UNREADABLE)
        }
    }

    private fun unused(kind: PackKind, table: Map<String, Any>): Boolean = when (kind) {
        PackKind.MUSIC, PackKind.EFFECT, PackKind.SCRIPT -> true
        PackKind.SOUND -> table["mode"] == MODE_SEQUENCE
        else -> false
    }

    private fun unusedPack(kind: PackKind, table: Map<String, Any>, fallback: String): Pack {
        fun text(key: String): String? = (table[key] as? String)?.takeIf(::plain)
        val id = text("id") ?: fallback
        return Pack(
            kind,
            id,
            text("name") ?: id,
            text("version").orEmpty(),
            text("license").orEmpty(),
            text("author"),
            text("description"),
            PackContent.Unused
        )
    }

    private fun content(kind: PackKind, fields: Fields, files: PackFiles, id: String, name: String): PackContent =
        when (kind) {
            PackKind.SOUND -> {
                fields.only(*COMMON, "mode", "sounds", "sequence")
                fields.check("mode", !fields.has("mode") || fields.string("mode") == MODE_KEYS)
                fields.check("sequence", !fields.has("sequence"))
                soundSamples(fields.table("sounds"), files)
            }

            PackKind.COMMAND_TABLE -> {
                fields.only(*COMMON, "commands")
                commands(fields)
            }

            PackKind.PHRASE_TABLE -> {
                fields.only(*COMMON, "phrases")
                phrases(fields)
            }

            PackKind.HELPCODE -> {
                fields.only(*COMMON, "helpcode")
                helpcodeTable(fields.table("helpcode"), files)
            }

            PackKind.WORDBOOK -> {
                fields.only(*COMMON, "wordbook")
                wordList(fields.table("wordbook"), files, id, name)
            }

            PackKind.SYMBOL_SET -> {
                fields.only(*COMMON, "groups")
                symbolGroups(fields)
            }

            PackKind.MUSIC, PackKind.EFFECT, PackKind.SCRIPT -> PackContent.Unused
        }
}
