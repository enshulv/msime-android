package app.msime.android.upgrade

import android.content.Context
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.data.statistics.StatisticsStore
import java.io.File
import java.util.UUID
import org.robolectric.RuntimeEnvironment

class RecordingTarget(private val succeeds: Boolean = true) : UserDataTarget {
    val words = ArrayList<String>()
    val snapshots = ArrayList<String>()
    val calls = ArrayList<String>()
    val codeTable = HashSet<Triple<String, String, String>>()

    override fun inCodeTable(dictionary: String, code: String, word: String): Boolean =
        Triple(dictionary, code, word) in codeTable

    override fun stage(file: File) {
        calls += "stage ${file.name}"
    }

    override fun importWords(words: File): Boolean {
        calls += "commit ${words.name}"
        this.words += words.readText()
        return succeeds
    }

    override fun merge(snapshot: File): Boolean {
        calls += "commit ${snapshot.name}"
        snapshots += snapshot.readText()
        return succeeds
    }

    override fun keepSwitchedOff(words: File, name: String, source: String): Boolean {
        switchedOff += "$source $name\n${words.readText()}"
        return succeeds
    }

    val switchedOff = ArrayList<String>()

    fun records(): List<String> = snapshots.flatMap { text ->
        text.lines().filter { it.isNotEmpty() && !it.startsWith("H\t") && !it.startsWith("E\t") }
            .map { it.substringBeforeLast('\t') }
    }
}

class LegacyFixture(
    appFiles: File? = null,
    records: SharedPreferences? = null,
    preferences: SharedPreferences? = null,
    private val store: SecretSaver? = null,
    private val sending: SendingRules? = null
) {
    private val context: Context = RuntimeEnvironment.getApplication()
    val root = File(context.cacheDir, "fixture-" + UUID.randomUUID())
    val files = appFiles ?: File(root, "files")
    val cache = File(root, "cache")
    val settings = preferences
        ?: context.getSharedPreferences("settings-" + UUID.randomUUID(), Context.MODE_PRIVATE)
    val state = records ?: context.getSharedPreferences("state-" + UUID.randomUUID(), Context.MODE_PRIVATE)
    private val legacy = File(files, "bootstrap/state")

    val saved = ArrayList<Triple<String, String, String>>()
    var accepts = true
    val released = HashMap<String, Map<String, *>>()
    var failure: Exception? = null
    var whenReleasedIsRead: () -> Unit = {}

    private val secrets = SecretSaver { id, oldAddress, secret ->
        failure?.let { throw it }
        if (accepts) saved += Triple(id, oldAddress, secret)
        accepts
    }

    internal var readDictionary: DictionaryReader = ::readEntries

    fun upgrade(build: Long = 1) = LegacyUpgrade(
        files,
        cache,
        settings,
        state,
        store ?: secrets,
        { ClipboardHistory(context) },
        { StatisticsStore(context) },
        {
            whenReleasedIsRead()
            released[it].orEmpty()
        },
        build,
        "旧版自定义双拼",
        SkinNames("旧版当前皮肤", "（旧版）"),
        context.resources.getStringArray(app.msime.android.R.array.released_factory_phrases).toSet(),
        sending ?: SendingRules({ it() }) {
            settings.getString("voice_input.asr_provider", "local") == "local" &&
                !settings.getBoolean("voice_input.polish_text", false)
        },
        readDictionary
    )

    fun run(target: UserDataTarget = RecordingTarget(), build: Long = 1): LegacyUpgrade {
        val upgrade = upgrade(build)
        upgrade.importSettings()
        upgrade.apply(upgrade.prepare(), target)
        return upgrade
    }

    fun write(path: String, content: String) {
        val file = File(legacy, path)
        file.parentFile?.mkdirs()
        file.writeText(content)
    }

    fun preferences(body: String) =
        write("preferences.json", """{"format_version":1,"revision":1,"preferences":$body}""")

    fun android(body: String) = write("android-settings.json", """{"version":1,"settings":$body}""")

    fun journal(wal: Boolean = false, fill: SQLiteDatabase.() -> Unit): File {
        val file = File(legacy, "user/msime_user.db")
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            if (wal) db.enableWriteAheadLogging()
            db.execSQL(
                "CREATE TABLE user_dictionary_operations(dictionary TEXT NOT NULL,key TEXT NOT NULL," +
                    "value TEXT NOT NULL,operation TEXT NOT NULL,weight INTEGER NOT NULL DEFAULT 0," +
                    "display TEXT NOT NULL DEFAULT '',user_inserted INTEGER NOT NULL DEFAULT 0," +
                    "updated_at INTEGER NOT NULL DEFAULT 0,PRIMARY KEY(dictionary,key,value))"
            )
            db.fill()
        }
        return file
    }

    fun lexicon(generation: String = "g1", tables: Map<String, List<Pair<String, String>>>) {
        val file = File(legacy, "user/dictionaries/$generation/msime-pinyin.db")
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            tables.forEach { (table, rows) ->
                db.execSQL("CREATE TABLE $table(key TEXT,jp TEXT,value TEXT,weight INTEGER)")
                rows.forEachIndexed { index, (key, value) ->
                    db.execSQL("INSERT INTO $table VALUES(?,'',?,?)", arrayOf<Any>(key, value, 100_000 - index))
                }
            }
        }
    }

    fun delete() {
        root.deleteRecursively()
    }
}

fun SQLiteDatabase.operation(
    dictionary: String,
    key: String,
    value: String,
    operation: String = "upsert",
    weight: Long = 10_000,
    userInserted: Int = 0,
    updatedAt: Long = 1_760_000_000
) = execSQL(
    "INSERT INTO user_dictionary_operations VALUES(?,?,?,?,?,'',?,?)",
    arrayOf<Any>(dictionary, key, value, operation, weight, userInserted, updatedAt)
)
