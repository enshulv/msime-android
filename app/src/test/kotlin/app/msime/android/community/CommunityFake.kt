package app.msime.android.community

import app.msime.android.credentials.CredentialStore
import app.msime.android.credentials.softwareCipher
import app.msime.android.net.Exchange
import app.msime.android.net.FakeServer
import app.msime.android.net.Harness
import app.msime.android.net.Seen
import app.msime.android.skin.SkinDesign
import java.io.Closeable
import java.nio.file.Files
import org.json.JSONArray
import org.json.JSONObject

const val WORK = "11111111-2222-3333-4444-555555555555"
const val OTHER_WORK = "66666666-7777-8888-9999-aaaaaaaaaaaa"

fun designOf(json: JSONObject): SkinDesign? =
    if (json.has("broken")) null else SkinDesign(background = json.optInt("background", 1))

fun skinJson(
    id: String = WORK,
    name: String = "竹影",
    design: JSONObject = JSONObject().put("background", 7)
): JSONObject = JSONObject()
    .put("id", id)
    .put("name", name)
    .put("description", "说明")
    .put("author", "作者")
    .put("design", design)
    .put("downloads", 3)
    .put("category", "nature")

fun resourceJson(kind: String, content: JSONObject, id: String = WORK, revision: Int = 1): JSONObject = JSONObject()
    .put("id", id)
    .put("kind", kind)
    .put("name", "常用词")
    .put("description", "")
    .put("author", "作者")
    .put("content", content)
    .put("revision", revision)

fun pageJson(key: String, hasMore: Boolean, vararg items: Any): String {
    val array = JSONArray()
    items.forEach { array.put(it) }
    return JSONObject().put(key, array).put("has_more", hasMore).toString()
}

fun wordsContent(vararg words: Pair<String, String>): JSONObject {
    val entries = JSONArray()
    words.forEach { (code, word) ->
        entries.put(JSONObject().put("kind", "pinyin").put("code", code).put("word", word).put("weight", 5))
    }
    return JSONObject().put("entries", entries)
}

class CommunityFake(answer: (Exchange) -> Unit) : Closeable {
    val server = FakeServer(handler = answer)
    val store = CredentialStore(Files.createTempDirectory("community").toFile(), softwareCipher())
    val harness = Harness(credentials = store)
    val account = DeviceAccount(server.url, "1.2.3", store.editor(), harness.client::execute)
    val api = CommunityApi(server.url, "1.2.3", harness.client::execute, account, ::designOf)

    val requests: List<Seen> get() = server.requests.toList()

    val lines: List<String> get() = requests.map { "${it.method} ${it.target}" }

    override fun close() = server.close()
}

class AccountServer(private val rest: (Exchange) -> Unit) {
    var logins = 0
    var refreshes = 0
    var refreshWorks = true
    var loginStatus = 200
    var valid = "access-1"

    fun answer(exchange: Exchange) {
        when (exchange.request.target) {
            "/v1/auth/challenges" -> exchange.respond(200, """{"challenge_id":"challenge-1","expires_in":300}""")

            "/v1/auth/login" -> if (loginStatus != 200) {
                exchange.respond(loginStatus, """{"error":{"code":"rate_limit_exceeded"}}""")
            } else {
                logins++
                valid = "access-$logins"
                exchange.respond(200, tokens(valid, "refresh-$logins"))
            }

            "/v1/auth/refresh" -> if (refreshWorks) {
                refreshes++
                valid = "renewed-$refreshes"
                exchange.respond(200, tokens(valid, "refresh-renewed-$refreshes"))
            } else {
                exchange.respond(401, """{"error":{"code":"invalid_credentials"}}""")
            }

            else -> rest(exchange)
        }
    }

    fun authorized(exchange: Exchange) = exchange.request.headers["authorization"] == "Bearer $valid"

    private fun tokens(access: String, refresh: String) =
        """{"access_token":"$access","refresh_token":"$refresh","token_type":"Bearer","expires_in":900,"user":{}}"""
}

fun Seen.json() = JSONObject(String(body, Charsets.UTF_8))
