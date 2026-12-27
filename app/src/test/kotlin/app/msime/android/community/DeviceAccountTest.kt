package app.msime.android.community

import app.msime.android.credentials.CredentialStatus
import app.msime.android.net.Endpoint
import app.msime.android.net.Exchange
import app.msime.android.net.NetFeature
import app.msime.android.net.NetRequest
import app.msime.android.net.NetResult
import app.msime.android.net.NetTimeouts
import app.msime.android.net.SecretUse
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private val SUBJECT = Regex("msime-[a-z0-9]{16}")
private val SECRET = Regex("[a-z0-9]{48}")
private const val FORGET_HEAD_START_MILLIS = 300L

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeviceAccountTest {
    private lateinit var accounts: AccountServer

    private fun fake(rest: (Exchange) -> Unit = { respond(it) }): CommunityFake {
        accounts = AccountServer(rest)
        return CommunityFake(accounts::answer)
    }

    private fun respond(exchange: Exchange) =
        if (accounts.authorized(exchange)) exchange.respond(200, "{}") else exchange.respond(401, "")

    private fun CommunityFake.guarded(): NetResult = account.send { bearer: SecretUse ->
        NetRequest(
            NetFeature.COMMUNITY,
            "msime",
            requireNotNull(Endpoint.userSupplied("${server.url}/guarded")),
            NetTimeouts.TEST,
            secrets = bearer
        )
    }

    @Test
    fun aForgottenAccountLeavesNothingBehindAndTheNextUseMakesAnother() {
        fake().use {
            it.guarded()
            val first = it.lines.size

            it.account.forget()

            assertFalse(it.account.exists())
            for (name in listOf("anonymous_subject", "anonymous_secret", "access_token", "refresh_token")) {
                assertFalse(name, it.store.status("community.$name") is CredentialStatus.Filled)
            }
            it.guarded()
            assertTrue(it.account.exists())
            assertTrue(it.lines.drop(first).any { line -> line == "POST /v1/auth/login" })
        }
    }

    private fun status(result: NetResult) = (result as? NetResult.Success)?.status

    @Test
    fun theFirstUseMakesARandomPairAndSignsIn() {
        fake().use {
            assertFalse(it.account.exists())
            assertEquals(200, status(it.guarded()))
            assertTrue(it.account.exists())
            val challenge = it.requests[0].json()
            assertEquals(setOf("provider", "target", "purpose"), challenge.keys().asSequence().toSet())
            assertEquals("anonymous", challenge.getString("provider"))
            assertEquals("login", challenge.getString("purpose"))
            assertTrue(SUBJECT.matches(challenge.getString("target")))
            val login = it.requests[1].json()
            assertEquals(setOf("challenge_id", "credential"), login.keys().asSequence().toSet())
            assertEquals("challenge-1", login.getString("challenge_id"))
            assertTrue(SECRET.matches(login.getString("credential")))
            assertEquals("msime-android/1.2.3", it.requests[0].headers["user-agent"])
        }
    }

    @Test
    fun twoDevicesDoNotShareAPair() {
        val pairs = (1..2).map {
            fake().use { server ->
                server.guarded()
                server.requests[0].json().getString("target") to server.requests[1].json().getString("credential")
            }
        }
        assertTrue(pairs[0].first != pairs[1].first)
        assertTrue(pairs[0].second != pairs[1].second)
    }

    @Test
    fun theSessionIsKeptForTheNextUse() {
        fake().use {
            it.guarded()
            it.guarded()
            assertEquals(1, accounts.logins)
            assertEquals(4, it.requests.size)
        }
    }

    @Test
    fun anExpiredSessionIsRenewedAndTheRequestSentAgain() {
        fake().use {
            it.guarded()
            accounts.valid = "expired"
            assertEquals(200, status(it.guarded()))
            assertEquals(1, accounts.refreshes)
            assertEquals("refresh-1", it.requests[4].json().getString("refresh_token"))
            assertEquals("Bearer renewed-1", it.requests.last().headers["authorization"])
        }
    }

    @Test
    fun aRefusedRefreshSignsInAgainWithTheSamePair() {
        fake().use {
            it.guarded()
            val first = it.requests[0].json().getString("target")
            accounts.valid = "expired"
            accounts.refreshWorks = false
            assertEquals(200, status(it.guarded()))
            assertEquals(2, accounts.logins)
            assertEquals(first, it.requests[5].json().getString("target"))
        }
    }

    @Test
    fun aRequestStillRefusedAfterRenewingIsNotSentAThirdTime() {
        fake { it.respond(401, "") }.use {
            assertEquals(401, (it.guarded() as NetResult.Failure).status)
            assertEquals(2, it.lines.count { line -> line.endsWith("/guarded") })
        }
    }

    @Test
    fun aFailedSignInIsReportedAndThePairKept() {
        fake().use {
            accounts.loginStatus = 429
            assertEquals(429, (it.guarded() as NetResult.Failure).status)
            val first = it.requests[0].json().getString("target")
            accounts.loginStatus = 200
            assertEquals(200, status(it.guarded()))
            assertEquals(first, it.requests[2].json().getString("target"))
        }
    }

    @Test
    fun aLoginAnswerWithoutTokensIsAFailure() {
        CommunityFake {
            val body = if (it.request.target.endsWith("challenges")) """{"challenge_id":"c"}""" else "{}"
            it.respond(200, body)
        }.use {
            assertTrue(it.guarded() is NetResult.Failure)
            assertEquals(2, it.requests.size)
        }
    }

    @Test
    fun theSecretsStayInTheCredentialStoreAndOutOfTheLog() {
        fake().use {
            it.guarded()
            val secret = it.requests[1].json().getString("credential")
            val subject = it.requests[0].json().getString("target")
            val log = it.harness.log.joinToString("\n")
            for (kept in listOf(secret, subject, "access-1", "refresh-1")) assertFalse(log, kept in log)
            val stored = it.store.status("community.anonymous_secret") as CredentialStatus.Filled
            assertEquals("http://127.0.0.1:${it.server.port}", stored.origin)
        }
    }

    @Test
    fun clearingTheStoredKeysStartsANewAccount() {
        fake().use {
            it.guarded()
            val first = it.requests[0].json().getString("target")
            it.store.reset()
            assertFalse(it.account.exists())
            it.guarded()
            assertTrue(first != it.requests[3].json().getString("target"))
        }
    }

    @Test
    fun forgettingWhileSigningInStillLeavesNothingBehind() {
        val reached = CountDownLatch(1)
        val release = CountDownLatch(1)
        val server = AccountServer(::respond)
        accounts = server
        CommunityFake {
            if (it.request.target == "/v1/auth/login") {
                reached.countDown()
                release.await(30, TimeUnit.SECONDS)
            }
            server.answer(it)
        }.use {
            val pool = Executors.newFixedThreadPool(2)
            val using = pool.submit<NetResult> { it.guarded() }
            assertTrue(reached.await(30, TimeUnit.SECONDS))
            val forgetting = pool.submit { it.account.forget() }
            Thread.sleep(FORGET_HEAD_START_MILLIS)
            release.countDown()
            using.get(30, TimeUnit.SECONDS)
            forgetting.get(30, TimeUnit.SECONDS)
            pool.shutdown()

            for (name in listOf("anonymous_subject", "anonymous_secret", "access_token", "refresh_token")) {
                assertFalse(name, it.store.status("community.$name") is CredentialStatus.Filled)
            }
        }
    }

    @Test
    fun aSignInAnswerNestedTooDeepIsAFailureInsteadOfEndingTheProcess() {
        val deep = "[".repeat(100_000) + "]".repeat(100_000)
        CommunityFake { it.respond(200, """{"challenge_id":"c","padding":$deep}""") }.use {
            assertTrue(it.guarded() is NetResult.Failure)
            assertEquals(1, it.requests.size)
        }
    }

    @Test
    fun usesThatOverlapMakeOneAccount() {
        fake().use {
            val pool = Executors.newFixedThreadPool(4)
            val results = (1..4).map { _ -> pool.submit<NetResult> { it.guarded() } }
            results.forEach { result -> assertEquals(200, status(result.get(30, TimeUnit.SECONDS))) }
            pool.shutdown()
            assertEquals(1, accounts.logins)
        }
    }
}
