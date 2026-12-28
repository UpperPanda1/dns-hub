package org.rafee_m.dnshub.viewmodel.adguard

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessRisk
import org.rafee_m.dnshub.data.account.AccountCredential
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.account.repository
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.domain.ApiProblem
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleFile
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleImportMode.Add
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleImportMode.Replace
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleLineProblem

/** Import, export, the editor and "Undo" of User rules (plan 2026-12-26-adguard-rules-import-export, Tasks 3 and 5). */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardUserRulesBulkTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val own = listOf("||ads.example^", "! my note", "!rule@@||ok.example^")
    private val calls = FakeRulesCalls().apply { rules = own }
    private val usage = FakeRulesUsage().apply { used = 1 }
    private val files = FakeDocuments()
    private lateinit var accounts: AccountRepository

    private suspend fun TestScope.opened(): AdGuardUserRulesViewModel {
        accounts = repository(ioDispatcher = dispatcher).apply {
            saveSignIn(DnsService.ADGUARD, "me@example.com", AccountCredential.AdGuard(AdGuardCredential.ApiKey("key")), activate = true, target = null)
            setProfile(AccountId("id-1"), "s1", "Default")
        }
        return AdGuardUserRulesViewModel(accounts, calls, usage, AdGuardServerWrites(), files, cpu = dispatcher).also {
            it.open()
            advanceUntilIdle()
        }
    }

    private fun AdGuardUserRulesViewModel.stored() = state.value.rows?.map { it.stored }
    private val AdGuardUserRulesViewModel.question get() = requireNotNull(state.value.question) { "no question" }
    private val AdGuardUserRulesViewModel.message get() = state.value.bulk.message

    private suspend fun TestScope.choosing(vm: AdGuardUserRulesViewModel, text: String) {
        files.files["f"] = text.toByteArray()
        vm.bulk.fileChosen("f")
        advanceUntilIdle()
    }

    private val limitReached = ApiResult.ServerFailure(
        400,
        listOf(ApiProblem("BAD_REQUEST"), ApiProblem("FIELD_REACHED_LIMIT", "user_rules_settings.rules")),
    )

    // --- import ---

    @Test
    fun `a chosen file only asks, with its numbers`() = runTest(dispatcher) {
        val vm = opened()

        choosing(vm, "# mine\r\n||new.example^\r\n||ads.example^\r\n@@||good.example^\r\n")

        assertEquals(2, vm.question.add.addedRules)
        assertEquals(1, vm.question.add.addedComments)
        assertEquals(1, vm.question.add.alreadyThere)
        assertEquals(1, vm.question.add.unblocking)
        assertEquals(1, vm.question.lines.freedComments)
        assertEquals(2, vm.question.replace.removed)
        assertEquals(100L, vm.question.free)
        assertTrue(calls.sent.isEmpty())
    }

    @Test
    fun `adding keeps a rule the website added after the question`() = runTest(dispatcher) {
        val vm = opened()
        choosing(vm, "||new.example^")
        calls.rules = own + "||web.example^"

        assertTrue(vm.bulk.importRules(vm.question, Add))
        advanceUntilIdle()

        assertEquals(own + "||web.example^" + "||new.example^", calls.sent.single())
        assertNull(vm.state.value.question)
        assertEquals(AdGuardRulesMessage.Done(AdGuardRulesDone.Imported, canUndo = true), vm.message)
    }

    @Test
    fun `replacing is refused when the list changed after the question, which then shows the new numbers`() = runTest(dispatcher) {
        val vm = opened()
        choosing(vm, "||new.example^")
        calls.rules = own + "||web.example^"

        vm.bulk.importRules(vm.question, Replace)
        advanceUntilIdle()

        assertTrue(calls.sent.isEmpty())
        assertEquals(AdGuardSettingWriteError.ChangedElsewhere, vm.state.value.bulk.importError)
        assertNull("said once, in the question", vm.state.value.page.notice)
        assertEquals(4, vm.question.replace.removed)

        vm.bulk.importRules(vm.question, Replace)
        advanceUntilIdle()
        assertEquals(listOf("||new.example^"), calls.rules)
    }

    @Test
    fun `the question keeps its numbers while the import runs`() = runTest(dispatcher) {
        val vm = opened()
        choosing(vm, "||new.example^")
        calls.gate = CompletableDeferred()

        vm.bulk.importRules(vm.question, Add)
        advanceUntilIdle()

        assertEquals("the page shows it at once", own + "||new.example^", vm.stored())
        assertEquals(1, vm.question.add.addedRules)
        calls.gate?.complete(Unit)
        advanceUntilIdle()
        assertNull(vm.state.value.question)
    }

    @Test
    fun `too many rules are counted before anything is sent, with the other servers' rules`() = runTest(dispatcher) {
        usage.used = 98 // 97 of them on other servers
        val vm = opened()

        choosing(vm, "||a.example^\n||b.example^\n||c.example^\n! free")

        assertEquals(3L, vm.question.free)
        assertEquals(1L, vm.question.tooMany(Add))
        assertEquals(0L, vm.question.tooMany(Replace))
        assertEquals(101L, vm.question.usageAfter(Add)?.used)
        assertEquals(100L, vm.question.usageAfter(Replace)?.used)
    }

    @Test
    fun `without the counter AdGuard decides, and its answer is said in the question`() = runTest(dispatcher) {
        usage.fails = true
        val vm = opened()
        choosing(vm, "||new.example^\n! note")
        assertNull(vm.question.free)
        assertEquals(0L, vm.question.tooMany(Add))
        calls.writeFails = limitReached

        vm.bulk.importRules(vm.question, Add)
        advanceUntilIdle()

        assertEquals(AdGuardSettingWriteError.LimitReached, vm.state.value.bulk.importError)
        assertNotNull(vm.state.value.question)
        assertEquals(own, vm.stored())
    }

    @Test
    fun `a file full of comments names the limit for comments`() = runTest(dispatcher) {
        val vm = opened()
        choosing(vm, "||new.example^\n" + (1..200).joinToString("\n") { "! c$it" })
        calls.writeFails = limitReached

        vm.bulk.importRules(vm.question, Add)
        advanceUntilIdle()

        assertEquals(AdGuardSettingWriteError.CommentLimitReached, vm.state.value.bulk.importError)
    }

    @Test
    fun `a file that can't be used says why and asks nothing`() = runTest(dispatcher) {
        val vm = opened()
        choosing(vm, "\u0000")
        assertEquals(AdGuardRulesMessage.NoRules(AdGuardRuleFile.NotText), vm.message)
        choosing(vm, " \n")
        assertEquals(AdGuardRulesMessage.NoRules(AdGuardRuleFile.Empty), vm.message)
        vm.bulk.fileChosen("gone")
        advanceUntilIdle()
        assertEquals(AdGuardRulesMessage.NoRules(null), vm.message)

        assertNull(vm.state.value.question)
        assertFalse(vm.state.value.bulk.reading)
    }

    @Test
    fun `going back in the picker changes nothing`() = runTest(dispatcher) {
        val vm = opened()
        vm.bulk.fileChosen(null)
        vm.bulk.export(null, "x")
        advanceUntilIdle()
        assertEquals(AdGuardRulesBulkState(), vm.state.value.bulk)
        assertTrue(files.written.isEmpty())
    }

    @Test
    fun `a file chosen before the rules are known waits for them`() = runTest(dispatcher) {
        calls.rules = null
        val vm = opened()
        choosing(vm, "||new.example^")
        assertNull(vm.state.value.question)

        calls.rules = own
        vm.refresh()
        advanceUntilIdle()
        assertEquals(1, vm.question.add.addedRules)
    }

    // --- undo ---

    @Test
    fun `undo puts back exactly what was there`() = runTest(dispatcher) {
        val messy = listOf("||b.example^", "||a.example^", "||b.example^", "!rule||off.example^", "")
        calls.rules = messy
        val vm = opened()
        choosing(vm, "||new.example^")
        vm.bulk.importRules(vm.question, Replace)
        advanceUntilIdle()
        assertEquals(listOf("||new.example^"), calls.rules)

        vm.bulk.undo()
        advanceUntilIdle()

        assertEquals(messy, calls.rules)
        assertEquals(AdGuardRulesMessage.Done(AdGuardRulesDone.Undone, canUndo = false), vm.message)
        vm.bulk.undo()
        advanceUntilIdle()
        assertEquals("once only", 2, calls.sent.size)
    }

    @Test
    fun `undo after an import keeps what the import found, not what the page showed`() = runTest(dispatcher) {
        val vm = opened()
        choosing(vm, "||new.example^")
        calls.rules = own + "||web.example^"
        vm.bulk.importRules(vm.question, Add)
        advanceUntilIdle()

        vm.bulk.undo()
        advanceUntilIdle()

        assertEquals(own + "||web.example^", calls.rules)
    }

    @Test
    fun `undo is refused when the rules changed since`() = runTest(dispatcher) {
        val vm = opened()
        vm.delete("||ads.example^")
        advanceUntilIdle()
        assertEquals(AdGuardRulesMessage.Done(AdGuardRulesDone.Deleted, canUndo = true), vm.message)
        calls.rules = listOf("||web.example^")

        vm.bulk.undo()
        advanceUntilIdle()

        assertEquals(listOf("||web.example^"), calls.rules)
        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.ChangedElsewhere), vm.state.value.page.notice)
        assertNull(vm.message)
    }

    @Test
    fun `an undo that failed can be tried again`() = runTest(dispatcher) {
        val vm = opened()
        vm.delete("||ads.example^")
        advanceUntilIdle()
        calls.writeFails = ApiResult.ServerFailure(500, emptyList())
        vm.bulk.undo()
        advanceUntilIdle()
        assertEquals(AdGuardRulesMessage.Done(AdGuardRulesDone.Deleted, canUndo = true), vm.message)

        calls.writeFails = null
        vm.bulk.undo()
        advanceUntilIdle()
        assertEquals(own, calls.rules)
    }

    @Test
    fun `another change ends the undo of the one before`() = runTest(dispatcher) {
        val vm = opened()
        vm.delete("||ads.example^")
        advanceUntilIdle()
        vm.setOn("!rule@@||ok.example^", on = true)
        advanceUntilIdle()
        val before = calls.rules

        vm.bulk.undo()
        advanceUntilIdle()

        assertEquals(before, calls.rules)
        assertNull(vm.message)
    }

    @Test
    fun `another server has nothing of the last one`() = runTest(dispatcher) {
        val vm = opened()
        vm.delete("||ads.example^")
        advanceUntilIdle()
        choosing(vm, "||new.example^")
        vm.editor.open()
        val sent = calls.sent.size

        accounts.setProfile(AccountId("id-1"), "s2", "Other")
        advanceUntilIdle()
        vm.open()
        advanceUntilIdle()
        vm.bulk.undo()
        advanceUntilIdle()

        assertNull(vm.state.value.question)
        assertNull(vm.editor.state.value)
        assertEquals(sent, calls.sent.size)
    }

    // --- export ---

    @Test
    fun `an export holds the rules as they are stored`() = runTest(dispatcher) {
        val vm = opened()
        vm.bulk.export("out", vm.rulesText())
        advanceUntilIdle()
        assertEquals("||ads.example^\n! my note\n!rule@@||ok.example^", files.written["out"])
        assertEquals(AdGuardRulesMessage.Exported, vm.message)
    }

    @Test
    fun `an export that fails leaves no empty file`() = runTest(dispatcher) {
        val vm = opened()
        files.works = false
        vm.bulk.export("out", vm.rulesText())
        advanceUntilIdle()
        assertEquals(listOf("out"), files.discarded)
        assertEquals(AdGuardRulesMessage.NotExported, vm.message)
    }

    // --- the editor ---

    private fun AdGuardUserRulesViewModel.typed(text: String) =
        editor.type(text, requireNotNull(editor.state.value) { "closed" }.revision)

    @Test
    fun `the editor opens with the rules and saves its lines`() = runTest(dispatcher) {
        val vm = opened()
        assertTrue(vm.editor.open())
        assertEquals("||ads.example^\n! my note\n!rule@@||ok.example^", vm.editor.state.value?.text)
        assertEquals(false, vm.editor.state.value?.changed)

        vm.typed("||ads.example^\n\n  ||new.example^  \n")
        assertTrue(vm.editor.save())
        advanceUntilIdle()

        assertEquals(listOf("||ads.example^", "||new.example^"), calls.rules)
        assertNull("closed", vm.editor.state.value)
        assertEquals(AdGuardRulesMessage.Done(AdGuardRulesDone.Saved, canUndo = true), vm.message)
        vm.bulk.undo()
        advanceUntilIdle()
        assertEquals(own, calls.rules)
    }

    @Test
    fun `saving without a change sends nothing and closes`() = runTest(dispatcher) {
        val vm = opened()
        vm.editor.open()
        vm.typed(requireNotNull(vm.editor.state.value).text + "\n\n")
        assertTrue(vm.editor.save())
        advanceUntilIdle()
        assertTrue(calls.sent.isEmpty())
        assertNull(vm.editor.state.value)
    }

    @Test
    fun `rules changed elsewhere are never overwritten, and the text stays`() = runTest(dispatcher) {
        val vm = opened()
        vm.editor.open()
        vm.typed("||mine.example^")
        calls.rules = own + "||web.example^"

        vm.editor.save()
        advanceUntilIdle()

        assertTrue(calls.sent.isEmpty())
        val open = requireNotNull(vm.editor.state.value)
        assertEquals("||mine.example^", open.text)
        assertEquals(own + "||web.example^", open.conflict)
        assertNull("said once, by the editor's question", vm.state.value.page.notice)

        vm.editor.loadAgain()
        advanceUntilIdle()
        val again = requireNotNull(vm.editor.state.value)
        assertEquals((own + "||web.example^").joinToString("\n"), again.text)
        assertTrue(again.revision > open.revision)
        assertFalse(again.changed)
        vm.typed("||mine.example^")
        vm.editor.save()
        advanceUntilIdle()
        assertEquals(listOf("||mine.example^"), calls.rules)
    }

    @Test
    fun `a refresh while typing changes neither the text nor what it is compared with`() = runTest(dispatcher) {
        val vm = opened()
        vm.editor.open()
        vm.typed("||mine.example^")
        calls.rules = listOf("||web.example^")
        vm.refresh()
        advanceUntilIdle()

        assertEquals("||mine.example^", vm.editor.state.value?.text)
        assertEquals(own, vm.editor.state.value?.base)
        vm.editor.save()
        advanceUntilIdle()
        assertEquals(listOf("||web.example^"), calls.rules)
    }

    @Test
    fun `a line that can't be stored is named and nothing is sent`() = runTest(dispatcher) {
        val vm = opened()
        vm.editor.open()
        vm.typed("||a.example^\n" + "x".repeat(1025))
        assertFalse(vm.editor.save())
        advanceUntilIdle()
        assertEquals(mapOf(2 to AdGuardRuleLineProblem.TooLong), vm.editor.state.value?.check?.problems)
        assertTrue(calls.sent.isEmpty())
    }

    @Test
    fun `a save that fails keeps the text`() = runTest(dispatcher) {
        val vm = opened()
        vm.editor.open()
        vm.typed("||mine.example^\n||two.example^")
        calls.writeFails = limitReached
        assertTrue(vm.editor.save())
        advanceUntilIdle()
        assertEquals("||mine.example^\n||two.example^", vm.editor.state.value?.text)
        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.LimitReached), vm.state.value.page.notice)
    }

    @Test
    fun `lines are counted once the keys rest`() = runTest(dispatcher) {
        val vm = opened()
        vm.editor.open()
        advanceUntilIdle()
        assertEquals(3, vm.editor.state.value?.check?.rules?.size)

        vm.typed("||a.example^")
        advanceTimeBy(200)
        vm.typed("||a.example^\n||b.example^")
        advanceTimeBy(200)
        assertEquals("not yet", 3, vm.editor.state.value?.check?.rules?.size)
        advanceUntilIdle()
        assertEquals(2, vm.editor.state.value?.check?.rules?.size)
    }

    @Test
    fun `a file in the editor takes the place of the text, with a way back`() = runTest(dispatcher) {
        val vm = opened()
        vm.editor.open()
        vm.typed("||mine.example^")
        val before = requireNotNull(vm.editor.state.value)
        files.files["f"] = "\uFEFF||file.example^\r\n# note".toByteArray()

        vm.editor.fileChosen("f")
        advanceUntilIdle()
        assertEquals("||file.example^\n# note", vm.editor.state.value?.text)
        assertEquals(AdGuardRulesMessage.TextReplaced, vm.message)
        // The old text field is still on its way out.
        vm.editor.type("||late.example^", before.revision)
        assertEquals("||file.example^\n# note", vm.editor.state.value?.text)

        vm.editor.undoFile()
        assertEquals("||mine.example^", vm.editor.state.value?.text)
        assertTrue(calls.sent.isEmpty())
    }

    @Test
    fun `text that was neither saved nor given up is still there`() = runTest(dispatcher) {
        val vm = opened()
        vm.editor.open()
        vm.typed("||mine.example^")
        assertTrue(vm.editor.open())
        assertEquals("||mine.example^", vm.editor.state.value?.text)

        vm.editor.close()
        vm.editor.open()
        assertEquals(own.joinToString("\n"), vm.editor.state.value?.text)
    }

    @Test
    fun `an import that is too long opens in the editor`() = runTest(dispatcher) {
        val vm = opened()
        choosing(vm, "||new.example^")
        assertTrue(vm.editor.open(vm.question.add.after.joinToString("\n")))
        assertEquals(own, vm.editor.state.value?.base)
        assertEquals(true, vm.editor.state.value?.changed)
    }

    @Test
    fun `an import or a text that locks the app out is noticed`() = runTest(dispatcher) {
        val vm = opened()
        choosing(vm, "0.0.0.0 api.adguard-dns.io")
        assertEquals(AdGuardAccessRisk.AdGuardItself, vm.risk(AdGuardUserRuleChange.All(vm.question.add.after)))
        choosing(vm, "||new.example^")
        assertNull(vm.risk(AdGuardUserRuleChange.All(vm.question.add.after)))
        vm.editor.open()
        vm.typed("/adguard-dns/")
        assertEquals(AdGuardAccessRisk.AdGuardItself, vm.risk(AdGuardUserRuleChange.All(requireNotNull(vm.editor.rulesNow()))))
    }

    // --- found by the second review ---

    @Test
    fun `an undo that would lock the app out is noticed`() = runTest(dispatcher) {
        calls.rules = own + "||api.adguard-dns.io^"
        val vm = opened()
        vm.delete("||api.adguard-dns.io^")
        advanceUntilIdle()
        assertEquals(AdGuardAccessRisk.AdGuardItself, vm.undoRisk())

        vm.delete("||ads.example^")
        advanceUntilIdle()
        assertNull(vm.undoRisk())
    }

    @Test
    fun `opening the editor ends the undo of the change before, or its text would be old`() = runTest(dispatcher) {
        val vm = opened()
        vm.delete("||ads.example^")
        advanceUntilIdle()
        val after = calls.rules

        vm.editor.open()
        advanceUntilIdle()
        assertNull(vm.message)
        vm.bulk.undo()
        advanceUntilIdle()
        assertEquals(after, calls.rules)
    }

    @Test
    fun `a file without one usable line can't replace the rules`() = runTest(dispatcher) {
        val vm = opened()
        choosing(vm, "x".repeat(2000))
        assertEquals(1, vm.question.lines.problems.size)
        assertFalse(vm.question.possible(Replace))
        assertFalse(vm.question.possible(Add))
        choosing(vm, "||new.example^")
        assertTrue(vm.question.possible(Replace))
    }

    @Test
    fun `saving without a key pressed leaves stored rules as they are, however they look`() = runTest(dispatcher) {
        calls.rules = listOf("  ||spaces.example^ ", "||münchen.de^", "||a.example^\r")
        val vm = opened()
        vm.editor.open()
        assertTrue(vm.editor.save())
        advanceUntilIdle()
        assertTrue(calls.sent.isEmpty())
        assertNull(vm.editor.state.value)
    }

    @Test
    fun `a save whose answer was lost isn't taken for somebody else's change`() = runTest(dispatcher) {
        val vm = opened()
        vm.editor.open()
        vm.typed("||mine.example^")
        calls.rules = listOf("||mine.example^")

        vm.editor.save()
        advanceUntilIdle()

        assertNull("closed, no conflict", vm.editor.state.value)
        assertEquals(AdGuardRulesMessage.Done(AdGuardRulesDone.Saved, canUndo = false), vm.message)
    }

    @Test
    fun `a file still being read doesn't land in an editor that was closed`() = runTest(dispatcher) {
        val vm = opened()
        files.files["f"] = "||file.example^".toByteArray()
        vm.editor.open()
        vm.editor.fileChosen("f")
        vm.editor.close()
        vm.editor.open()
        advanceUntilIdle()
        assertEquals(own.joinToString("\n"), vm.editor.state.value?.text)
        assertFalse(vm.state.value.bulk.reading)
    }

    @Test
    fun `the exception for AdGuard is asked about when an import, the editor or Undo takes it away`() = runTest(dispatcher) {
        val exception = "@@||adguard-dns.io^"
        calls.rules = own + exception
        val vm = opened()
        assertEquals(AdGuardAccessRisk.ExceptionGoes, vm.risk(AdGuardUserRuleChange.All(listOf("||new.example^"))))
        assertEquals(AdGuardAccessRisk.ExceptionGoes, vm.risk(AdGuardUserRuleChange.Delete(exception)))
        assertEquals(AdGuardAccessRisk.ExceptionGoes, vm.risk(AdGuardUserRuleChange.SetOn(exception, on = false)))
        assertNull(vm.risk(AdGuardUserRuleChange.All(listOf(exception))))

        choosing(vm, "||new.example^")
        vm.bulk.importRules(vm.question, Add)
        advanceUntilIdle()
        assertNull("the undo of another change keeps it", vm.undoRisk())
    }
}
