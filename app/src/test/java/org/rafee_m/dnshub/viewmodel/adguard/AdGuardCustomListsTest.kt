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

        var answer: ApiResult<Unit> = ApiResult.Success(Unit, 200)

        /** Whether AdGuard does what [answer] is about. */
        var applies = true

        override suspend fun change(account: AccountId, id: String, name: String?, description: String?): ApiResult<Unit> {
            log += "change $id $name|$description"
            gate?.await()
            if (applies) stored = stored.map { if (it.id == id) it.copy(name = name ?: it.name, description = (description ?: it.description)?.ifEmpty { null }) else it }
            return answer
        }

        override suspend fun remove(account: AccountId, id: String): ApiResult<Unit> {
            log += "remove $id"
            if (applies) stored = stored.filterNot { it.id == id }
            return answer
        }

        override suspend fun update(account: AccountId): ApiResult<Unit> {
            log += "update"
            gate?.await()
            return answer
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
        refresh = { adGuard.log += "refresh" },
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

    // --- change, remove, update (Task 5) ---

    private val mine = AdGuardBlocklist("custom_1", "Mine", "By hand", customState = AdGuardCustomListState.Working, source = url)
    private val noAnswer = ApiResult.NetworkFailure(IOException("timeout"))
    private val gone = ApiResult.ServerFailure(404, emptyList())

    private fun TestScope.withMine() = lists().also {
        adGuard.stored = listOf(mine)
        adGuard.shown = adGuard.stored
    }

    @Test
    fun `only what changed is sent, and nothing when nothing did`() = runTest {
        val own = withMine()
        own.openChange(mine)
        own.setNewName(" Ours ")
        own.saveChange()
        advanceUntilIdle()
        assertEquals(listOf("change custom_1 Ours|null", "reread"), adGuard.log)
        assertEquals(AdGuardCustomListMessage.Saved, own.state.value.message)
        assertNull(own.state.value.change)

        adGuard.log.clear()
        own.openChange(mine)
        own.setNewDescription("")
        own.saveChange()
        advanceUntilIdle()
        assertEquals("the description goes", "change custom_1 null|", adGuard.log.first())

        adGuard.log.clear()
        own.openChange(mine)
        own.setNewName("Mine ")
        own.saveChange()
        advanceUntilIdle()
        assertEquals(emptyList<String>(), adGuard.log)
        assertNull(own.state.value.change)
        own.openChange(mine)
        own.setNewName(" ")
        assertFalse("a list needs a name", requireNotNull(own.state.value.change).canSave)
    }

    @Test
    fun `a change that failed keeps the dialog, one that arrived without an answer doesn't`() = runTest {
        val own = withMine()
        adGuard.applies = false
        adGuard.answer = noAnswer
        own.openChange(mine)
        own.setNewName("Ours")
        own.saveChange()
        advanceUntilIdle()
        assertEquals(AdGuardListProblem.NoAnswer, own.state.value.change?.problem)
        assertEquals("Ours", own.state.value.change?.name)

        adGuard.applies = true
        own.saveChange()
        advanceUntilIdle()
        assertEquals(AdGuardCustomListMessage.Saved, own.state.value.message)
    }

    @Test
    fun `a list removed elsewhere can't be changed, and is as good as removed`() = runTest {
        val own = withMine()
        adGuard.answer = gone
        own.openChange(mine)
        own.setNewName("Ours")
        own.saveChange()
        advanceUntilIdle()
        assertEquals(AdGuardCustomListMessage.Gone, own.state.value.message)
        assertNull(own.state.value.change)
        assertTrue("the page shows AdGuard's lists", "reread" in adGuard.log)

        own.askRemove(mine)
        own.confirmRemove()
        advanceUntilIdle()
        assertEquals(AdGuardCustomListMessage.Removed("Mine"), own.state.value.message)
    }

    @Test
    fun `removing asks, then reads the page again`() = runTest {
        val own = withMine()
        own.askRemove(mine)
        advanceUntilIdle()
        assertEquals(emptyList<String>(), adGuard.log)
        own.dismissRemove()
        own.confirmRemove()
        advanceUntilIdle()
        assertEquals(emptyList<String>(), adGuard.log)

        own.askRemove(mine)
        own.confirmRemove()
        own.confirmRemove()
        advanceUntilIdle()
        assertEquals("once", listOf("remove custom_1", "reread", "refresh"), adGuard.log)
        assertNull(own.state.value.removal)
    }

    @Test
    fun `a removal that failed says so and can be tried again`() = runTest {
        val own = withMine()
        adGuard.applies = false
        for (answer in listOf(noAnswer, ApiResult.ServerFailure(500, emptyList()))) {
            adGuard.answer = answer
            own.askRemove(mine)
            own.confirmRemove()
            advanceUntilIdle()
            assertNotNull(own.state.value.removal?.problem)
            assertEquals(false, own.state.value.removal?.busy)
            assertNull(own.state.value.message)
        }
        adGuard.applies = true
        adGuard.answer = noAnswer
        own.confirmRemove()
        advanceUntilIdle()
        assertEquals("AdGuard did it without a word", AdGuardCustomListMessage.Removed("Mine"), own.state.value.message)
    }

    @Test
    fun `updating is possible once an hour`() = runTest {
        val own = withMine()
        adGuard.gate = CompletableDeferred()
        own.updateAll()
        own.updateAll()
        advanceUntilIdle()
        assertTrue(own.state.value.updating)
        assertEquals("one at a time", listOf("update"), adGuard.log)
        adGuard.gate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(AdGuardCustomListMessage.Updating, own.state.value.message)
        assertFalse(own.state.value.updating)

        adGuard.answer = ApiResult.ServerFailure(429, listOf(ApiProblem("TOO_MANY_REQUESTS")))
        own.updateAll()
        advanceUntilIdle()
        assertEquals(AdGuardCustomListMessage.UpdatedLately, own.state.value.message)
        adGuard.answer = noAnswer
        own.updateAll()
        advanceUntilIdle()
        assertEquals(AdGuardCustomListMessage.Failed(AdGuardListProblem.NoAnswer), own.state.value.message)
    }

    @Test
    fun `another server closes every dialog and drops its answer`() = runTest {
        val own = withMine()
        adGuard.gate = CompletableDeferred()
        own.openChange(mine)
        own.setNewName("Ours")
        own.saveChange()
        advanceUntilIdle()
        own.closeAll()
        adGuard.gate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(AdGuardCustomListsState(), own.state.value)
    }

    @Test
    fun `closing the form doesn't stop an update under way`() = runTest {
        val own = withMine()
        adGuard.gate = CompletableDeferred()
        own.updateAll()
        advanceUntilIdle()
        own.openForm()
        own.closeForm()
        adGuard.gate?.complete(Unit)
        advanceUntilIdle()
        assertFalse(own.state.value.updating)
        assertEquals(AdGuardCustomListMessage.Updating, own.state.value.message)
    }

    @Test
    fun `a new list that can't be read back yet is asked for with the whole page`() = runTest {
        val own = filled()
        own.preview()
        advanceUntilIdle()
        // The connection breaks after AdGuard's yes: the lists on screen stay the old ones.
        adGuard.adds = false
        own.add()
        advanceUntilIdle()
        assertEquals(AdGuardCustomListMessage.Added("Mine"), own.state.value.message)
        assertEquals("refresh", adGuard.log.last())
    }
}
