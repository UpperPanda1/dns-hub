package org.rafee_m.dnshub.viewmodel.adguard

import java.io.IOException
import java.net.UnknownHostException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklist
import org.rafee_m.dnshub.data.adguard.settings.AdGuardCustomListState
import org.rafee_m.dnshub.domain.ApiProblem
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.adguard.AdGuardListPreview
import org.rafee_m.dnshub.domain.adguard.AdGuardListProblem
import org.rafee_m.dnshub.domain.adguard.AdGuardListSource

/** The dialog "Add custom blocklist" (plan 2026-12-27-adguard-custom-blocklists, Task 4). */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardCustomListsTest {

    private val url = "https://example.org/list.txt"
    private val good = ApiResult.Success(AdGuardListPreview("||ads.example^"), 200)

    private inner class FakeAdGuard : AdGuardCustomListCalls {
        val log = mutableListOf<String>()
        var account: AccountId? = AccountId("a")
        var stored = listOf<AdGuardBlocklist>()
        var shown = listOf<AdGuardBlocklist>()
        var previewAnswer: ApiResult<AdGuardListPreview> = good
        var addAnswer: ApiResult<Unit> = ApiResult.Success(Unit, 200)

        /** Whether AdGuard adds the list, whatever it answers. */
        var adds = true
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun preview(account: AccountId, source: AdGuardListSource): ApiResult<AdGuardListPreview> {
            log += "preview ${source.url} ${source.user} ${source.password}"
            gate?.await()
            return previewAnswer
        }

        override suspend fun add(account: AccountId, name: String, description: String, source: AdGuardListSource): ApiResult<Unit> {
            log += "add $name|$description|${source.url} ${source.user} ${source.password}"
            gate?.await()
            if (adds) stored = stored + list(source.url)
            return addAnswer
        }
    }

    private val adGuard = FakeAdGuard()
    private fun list(source: String) = AdGuardBlocklist("custom_1", "Mine", customState = AdGuardCustomListState.Checking, source = source)

    private fun TestScope.lists() = AdGuardCustomLists(
        scope = this,
        calls = adGuard,
        shown = { adGuard.account },
        lists = { adGuard.shown },
        reread = {
            adGuard.log += "reread"
            adGuard.shown = adGuard.stored
        },
    )

    private fun TestScope.filled(login: Boolean = false) = lists().apply {
        openForm()
        setName(" Mine ")
        setUrl(" $url ")
        setDescription("By hand")
        if (login) {
            setWithLogin(true)
            setUser("me")
            setPassword("secret ")
        }
    }

    private val AdGuardCustomLists.form get() = requireNotNull(state.value.form) { "no form" }

    @Test
    fun `a list is looked at first and added after that`() = runTest {
        val own = filled(login = true)
        assertTrue(own.form.canGoOn)
        own.add()
        advanceUntilIdle()
        assertEquals("not before it was seen", emptyList<String>(), adGuard.log)

        own.preview()
        advanceUntilIdle()
        assertEquals(listOf("preview $url me secret "), adGuard.log)
        assertEquals("||ads.example^", own.form.preview?.start)

        own.add()
        advanceUntilIdle()
        assertEquals(listOf("add Mine|By hand|$url me secret ", "reread"), adGuard.log.drop(1))
        assertNull("the form is gone, and the login with it", own.state.value.form)
        assertEquals(AdGuardCustomListMessage.Added("Mine"), own.state.value.message)
        own.consumeMessage()
        assertNull(own.state.value.message)
    }

    @Test
    fun `a wrong address is said at once, and typing takes the message away`() = runTest {
        val own = filled()
        own.setUrl("$url?x=1")
        own.preview()
        advanceUntilIdle()
        assertEquals(AdGuardListProblem.HasQuery, own.form.problem)
        assertEquals(emptyList<String>(), adGuard.log)
        own.setUrl(url)
        assertNull(own.form.problem)

        adGuard.shown = listOf(list("https://***@example.org/list.txt"))
        own.preview()
        assertEquals(AdGuardListProblem.AlreadyAdded, own.form.problem)
    }

    @Test
    fun `without a name or an address there is no Next`() = runTest {
        val own = lists()
        own.openForm()
        assertFalse(own.form.canGoOn)
        own.setName("Mine")
        assertFalse(own.form.canGoOn)
        own.setUrl(url)
        assertTrue(own.form.canGoOn)
        own.setName(" ")
        own.preview()
        advanceUntilIdle()
        assertEquals(emptyList<String>(), adGuard.log)
    }

    @Test
    fun `an address AdGuard can't open keeps what was typed`() = runTest {
        val own = filled(login = true)
        adGuard.previewAnswer = ApiResult.ServerFailure(400, listOf(ApiProblem("CUSTOM_FILTER_SOURCE_FORBIDDEN")))
        own.preview()
        advanceUntilIdle()
        assertEquals(AdGuardListProblem.NoAccess, own.form.problem)
        assertNull(own.form.preview)
        assertEquals("me", own.form.user)
        assertEquals("secret ", own.form.password)
        assertTrue(own.form.canGoOn)
    }

    @Test
    fun `a list that can't be used is shown and can't be added`() = runTest {
        val own = filled()
        adGuard.previewAnswer = ApiResult.Success(AdGuardListPreview("<html>", AdGuardListProblem.NotText), 200)
        own.preview()
        advanceUntilIdle()
        assertFalse(own.form.canAdd)
        own.add()
        advanceUntilIdle()
        assertEquals(1, adGuard.log.size)
        own.back()
        assertNull(own.form.preview)
        assertEquals("the fields are as they were", " $url ", own.form.url)
    }

    @Test
    fun `a refused list leads back to its address, another failure stays with the preview`() = runTest {
        adGuard.adds = false
        val own = filled()
        own.preview()
        advanceUntilIdle()
        adGuard.addAnswer = ApiResult.ServerFailure(400, listOf(ApiProblem("ALREADY_EXISTS")))
        own.add()
        advanceUntilIdle()
        assertNull(own.form.preview)
        assertEquals(AdGuardListProblem.AlreadyAdded, own.form.problem)

        own.preview()
        advanceUntilIdle()
        adGuard.addAnswer = ApiResult.ServerFailure(500, emptyList())
        own.add()
        advanceUntilIdle()
        assertNotNull(own.form.preview)
        assertEquals(AdGuardListProblem.Unknown, own.form.problem)
        assertTrue("it can be tried again", own.form.canAdd)
    }

    @Test
    fun `without an answer AdGuard's own lists say whether it was added`() = runTest {
        val own = filled()
        own.preview()
        advanceUntilIdle()
        adGuard.addAnswer = ApiResult.NetworkFailure(IOException("timeout"))
        adGuard.adds = false
        own.add()
        advanceUntilIdle()
        assertEquals(AdGuardListProblem.NoAnswer, own.form.problem)

        adGuard.adds = true
        own.add()
        advanceUntilIdle()
        assertEquals(AdGuardCustomListMessage.Added("Mine"), own.state.value.message)

        // Offline from the start: nothing was sent, so nothing is looked up.
        val offline = filled()
        adGuard.shown = emptyList()
        offline.preview()
        advanceUntilIdle()
        adGuard.log.clear()
        adGuard.addAnswer = ApiResult.NetworkFailure(UnknownHostException())
        adGuard.adds = false
        offline.add()
        advanceUntilIdle()
        assertFalse("reread" in adGuard.log)
    }

    @Test
    fun `closing the form drops the answer on its way and the login`() = runTest {
        val own = filled(login = true)
        adGuard.gate = CompletableDeferred()
        own.preview()
        advanceUntilIdle()
        assertTrue(own.form.busy)
        own.closeForm()
        adGuard.gate?.complete(Unit)
        advanceUntilIdle()
        assertNull(own.state.value.form)
        own.openForm()
        assertEquals("", own.form.password + own.form.user + own.form.url)
    }

    @Test
    fun `the login fields forget what was in them when they are closed`() = runTest {
        val own = filled(login = true)
        own.setWithLogin(false)
        own.preview()
        advanceUntilIdle()
        assertEquals(listOf("preview $url null null"), adGuard.log)
        assertEquals("", own.form.password)
    }

    @Test
    fun `an API key has no form, and the form prints no secret`() = runTest {
        val own = filled(login = true)
        assertFalse("secret" in own.state.value.toString() || "example.org" in own.state.value.toString())
        own.closeForm()
        adGuard.account = null
        own.openForm()
        assertNull(own.state.value.form)
    }

    @Test
    fun `name and description end where AdGuard's fields end`() = runTest {
        val own = lists()
        own.openForm()
        own.setName("n".repeat(200))
        own.setDescription("d".repeat(600))
        assertEquals(128, own.form.name.length)
        assertEquals(512, own.form.description.length)
    }
}
