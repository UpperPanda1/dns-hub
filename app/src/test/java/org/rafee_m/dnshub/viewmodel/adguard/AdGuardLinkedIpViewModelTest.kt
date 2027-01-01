package org.rafee_m.dnshub.viewmodel.adguard

import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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
import org.rafee_m.dnshub.data.account.AccountCredential
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.account.repository
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.device.AdGuardDdns
import org.rafee_m.dnshub.data.adguard.device.AdGuardIpLink
import org.rafee_m.dnshub.data.adguard.device.AdGuardLinkedDevice
import org.rafee_m.dnshub.domain.ApiProblem
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardAddressUse
import org.rafee_m.dnshub.domain.adguard.AdGuardConnection
import org.rafee_m.dnshub.domain.adguard.PhoneNetwork

/** Linking a home's address to a device (plan 2026-12-31-adguard-linked-ip, Tasks 2 and 3), on a real account store. */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardLinkedIpViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val here = "203.0.113.7"
    private val neverSent: ApiResult<Nothing> = ApiResult.NetworkFailure(UnknownHostException("no route"))
    private val lost: ApiResult<Nothing> = ApiResult.NetworkFailure(SocketTimeoutException())
    private fun refused(code: Int, problem: String? = null) = ApiResult.ServerFailure(code, listOfNotNull(problem?.let { ApiProblem(it) }))

    /** Changes what it has, as AdGuard does, unless told otherwise. */
    private inner class FakeAdGuard : AdGuardLinkedIpCalls {
        val calls = mutableListOf<String>()
        var stored = AdGuardLinkedDevice(
            id = "d1", name = "TV", address = null, link = AdGuardIpLink("d1", "t"), ddnsLink = AdGuardIpLink("d1", "t"), ddnsId = null,
            dnsServers = listOf("94.140.14.49"), dohPasswordOnly = false,
        )
        var name: AdGuardDdns? = null
        var use: ApiResult<AdGuardConnection> = ok(AdGuardConnection(here, AdGuardAddressUse.Free))

        /** The address AdGuard links; not always the one it showed. */
        var links = here
        var applies = true
        var answer: ApiResult<Unit> = ok(Unit)

        /** Instead of what is stored; one for each read. */
        val reads = ArrayDeque<ApiResult<AdGuardLinkedDevice>>()
        var readGate: CompletableDeferred<Unit>? = null
        var changeGate: CompletableDeferred<Unit>? = null

        val changes get() = calls.filterNot { it.startsWith("read") || it == "status" || it.startsWith("name") }

        override suspend fun device(account: AccountId, deviceId: String): ApiResult<AdGuardLinkedDevice> {
            calls += "read $deviceId"
            val taken = reads.removeFirstOrNull() ?: ok(stored.copy(id = deviceId))
            readGate?.await()
            return taken
        }

        /** Instead of [name]; one for each read. */
        val names = ArrayDeque<ApiResult<AdGuardDdns?>>()

        override suspend fun ddns(account: AccountId, ddnsId: Long): ApiResult<AdGuardDdns?> =
            (names.removeFirstOrNull() ?: ok(name)).also { calls += "name $ddnsId" }
        override suspend fun connection(link: AdGuardIpLink) = use.also { calls += "status" }

        private suspend fun change(what: String, apply: () -> Unit): ApiResult<Unit> {
            calls += what
            changeGate?.await()
            if (applies) apply()
            return answer
        }

        override suspend fun link(link: AdGuardIpLink) = change("link") {
            stored = stored.copy(address = links)
            use = ok(AdGuardConnection(here, AdGuardAddressUse.ThisDevice))
        }
        override suspend fun unlink(account: AccountId, deviceId: String) = change("unlink") {
            stored = stored.copy(address = null, ddnsId = null)
            name = null
        }
        override suspend fun setDdns(link: AdGuardIpLink, name: String) = change("set $name") {
            stored = stored.copy(address = links, ddnsId = 5)
            this.name = AdGuardDdns(name, 1L, failed = false)
        }
        override suspend fun updateDdns(account: AccountId, deviceId: String) = change("update") { name = name?.copy(updatedMillis = 2L) }
        override suspend fun removeDdns(account: AccountId, deviceId: String) = change("remove") {
            stored = stored.copy(ddnsId = null)
            name = null
        }
    }

    private val adGuard = FakeAdGuard()
    private var network = PhoneNetwork.Home
    private val password = AdGuardCredential.OAuth("access", "refresh", Long.MAX_VALUE)

    private suspend fun AccountRepository.add(email: String, credential: AdGuardCredential) =
        saveSignIn(DnsService.ADGUARD, email, AccountCredential.AdGuard(credential), activate = true, target = null)

    private suspend fun accounts(credential: AdGuardCredential = password) = repository(ioDispatcher = dispatcher).apply { add("me@example.com", credential) }

    private fun viewModel(accounts: AccountRepository) = AdGuardLinkedIpViewModel(accounts, adGuard) { network }

    /** The page, read once; what follows is counted from zero. */
    private suspend fun TestScope.page(accounts: AccountRepository? = null): AdGuardLinkedIpViewModel {
        val vm = viewModel(accounts ?: accounts())
        vm.open("d1")
        advanceUntilIdle()
        adGuard.calls.clear()
        return vm
    }

    private val AdGuardLinkedIpViewModel.now get() = state.value
    private val AdGuardLinkedIpViewModel.linkQuestion get() = now.question as? AdGuardLinkQuestion.Link

    private fun TestScope.tapLink(vm: AdGuardLinkedIpViewModel) {
        vm.link()
        advanceUntilIdle()
    }

    private fun TestScope.yes(vm: AdGuardLinkedIpViewModel) {
        vm.confirm()
        advanceUntilIdle()
    }

    // --- reading ---

    @Test
    fun `opening reads and changes nothing`() = runTest(dispatcher) {
        adGuard.stored = adGuard.stored.copy(address = "198.51.100.4", ddnsId = 5)
        adGuard.name = AdGuardDdns("home.example.org", 1L, false)
        val vm = viewModel(accounts())
        advanceUntilIdle()
        assertEquals(emptyList<String>(), adGuard.calls)
        vm.open("d1")
        assertTrue(vm.now.loading)
        advanceUntilIdle()
        assertEquals(setOf("read d1", "status", "name 5"), adGuard.calls.toSet())
        assertEquals(3, adGuard.calls.size)
        assertEquals(AdGuardLinkStatus.CanLink(here, linked = "198.51.100.4"), vm.now.status)
        assertEquals("home.example.org", vm.now.ddns?.name)
    }

    @Test
    fun `an API key asks nothing`() = runTest(dispatcher) {
        val vm = page(accounts(AdGuardCredential.ApiKey("key")))
        vm.refresh()
        tapLink(vm)
        assertEquals(emptyList<String>(), adGuard.calls)
        assertFalse(vm.now.loading)
    }

    @Test
    fun `what the card says for each answer`() = runTest(dispatcher) {
        val vm = page()
        suspend fun status(use: ApiResult<AdGuardConnection>): AdGuardLinkStatus? {
            adGuard.use = use
            vm.refresh()
            advanceUntilIdle()
            return vm.now.status
        }
        assertEquals(AdGuardLinkStatus.LinkedHere(here), status(ok(AdGuardConnection(here, AdGuardAddressUse.ThisDevice))))
        assertEquals(AdGuardLinkStatus.OtherAccount(here, null), status(ok(AdGuardConnection(here, AdGuardAddressUse.OtherAccount))))
        assertEquals(AdGuardLinkStatus.NotHome(here, null), status(ok(AdGuardConnection(here, AdGuardAddressUse.NotHome))))
        assertEquals(AdGuardLinkStatus.AddressUnknown(null), status(ok(AdGuardConnection(here, AdGuardAddressUse.Unknown))))
        assertEquals(AdGuardLinkStatus.AddressUnknown(null), status(lost))
        adGuard.stored = adGuard.stored.copy(link = null)
        assertEquals(AdGuardLinkStatus.NoLink, status(lost))
    }

    @Test
    fun `nothing is sent for an address that can't be linked`() = runTest(dispatcher) {
        val vm = page()
        listOf(AdGuardAddressUse.OtherAccount, AdGuardAddressUse.NotHome, AdGuardAddressUse.Unknown, AdGuardAddressUse.ThisDevice).forEach {
            adGuard.use = ok(AdGuardConnection(here, it))
            tapLink(vm)
            assertEquals("$it", emptyList<String>(), adGuard.changes)
            assertNull(vm.now.question)
            assertNull(vm.now.working)
        }
    }

    @Test
    fun `a device that is gone`() = runTest(dispatcher) {
        adGuard.reads += refused(404)
        val vm = page()
        assertTrue(vm.now.gone)
        assertNull(vm.now.error)
        assertNotNull("the account stays, for the way back", vm.now.account)
    }

    @Test
    fun `no connection, and trying again`() = runTest(dispatcher) {
        adGuard.reads += neverSent
        val vm = page()
        assertEquals(AdGuardLoadError.Offline, vm.now.error)
        vm.refresh()
        advanceUntilIdle()
        assertNull(vm.now.error)
        assertNotNull(vm.now.device)
    }

    @Test
    fun `a refused private call doesn't ask to sign in again`() = runTest(dispatcher) {
        adGuard.reads += refused(401)
        assertEquals(AdGuardLoadError.Unknown, page().now.error)
    }

    // --- linking ---

    @Test
    fun `at home one tap links, and the message names what AdGuard has`() = runTest(dispatcher) {
        adGuard.links = "203.0.113.99"
        val vm = page()
        tapLink(vm)
        assertEquals(listOf("link"), adGuard.changes)
        assertEquals("not the address shown before", AdGuardLinkNotice.Linked("203.0.113.99"), vm.now.notice)
        assertEquals("203.0.113.99", vm.now.device?.address)
        assertNull(vm.now.working)
    }

    @Test
    fun `mobile data or a VPN asks before linking`() = runTest(dispatcher) {
        listOf(PhoneNetwork.Other, PhoneNetwork.Vpn).forEach {
            network = it
            val vm = page()
            tapLink(vm)
            assertEquals(it, vm.linkQuestion?.doubts?.network)
            assertEquals(here, vm.linkQuestion?.address)
            assertEquals(emptyList<String>(), adGuard.changes)
        }
    }

    @Test
    fun `an address of another device is asked with its name`() = runTest(dispatcher) {
        adGuard.use = ok(AdGuardConnection(here, AdGuardAddressUse.OtherDevice("Console")))
        val vm = page()
        tapLink(vm)
        assertEquals(AdGuardAddressUse.OtherDevice("Console"), vm.linkQuestion?.doubts?.takenFrom)
        assertEquals(emptyList<String>(), adGuard.changes)
        yes(vm)
        assertEquals(listOf("link"), adGuard.changes)
    }

    @Test
    fun `a device that only takes a password is asked about, also when it is unknown`() = runTest(dispatcher) {
        listOf(true, null).forEach {
            adGuard.stored = adGuard.stored.copy(dohPasswordOnly = it)
            val vm = page()
            tapLink(vm)
            assertEquals("$it", true, vm.linkQuestion?.doubts?.notRecognized)
            assertEquals(emptyList<String>(), adGuard.changes)
        }
    }

    @Test
    fun `it is judged by what is so at the tap, not by what the page shows`() = runTest(dispatcher) {
        val vm = page()
        network = PhoneNetwork.Other
        adGuard.use = ok(AdGuardConnection(here, AdGuardAddressUse.OtherDevice("Console")))
        adGuard.stored = adGuard.stored.copy(dohPasswordOnly = true)
        tapLink(vm)
        val doubts = requireNotNull(vm.linkQuestion).doubts
        assertEquals(PhoneNetwork.Other, doubts.network)
        assertEquals(AdGuardAddressUse.OtherDevice("Console"), doubts.takenFrom)
        assertTrue(doubts.notRecognized)
    }

    @Test
    fun `after a yes the app looks again and asks what is new`() = runTest(dispatcher) {
        adGuard.use = ok(AdGuardConnection(here, AdGuardAddressUse.OtherDevice("Console")))
        val vm = page()
        tapLink(vm)
        network = PhoneNetwork.Other // the phone left the Wi-Fi while the question was open
        yes(vm)
        assertEquals(PhoneNetwork.Other, vm.linkQuestion?.doubts?.network)
        assertEquals(emptyList<String>(), adGuard.changes)
        yes(vm)
        assertEquals(listOf("link"), adGuard.changes)
    }

    @Test
    fun `no to the question sends nothing`() = runTest(dispatcher) {
        network = PhoneNetwork.Other
        val vm = page()
        tapLink(vm)
        vm.dismiss()
        yes(vm)
        assertEquals(emptyList<String>(), adGuard.changes)
    }

    @Test
    fun `a 200 that linked nothing is a failure`() = runTest(dispatcher) {
        adGuard.applies = false
        val vm = page()
        tapLink(vm)
        assertEquals(AdGuardLinkNotice.Failed(AdGuardSettingWriteError.Unknown), vm.now.notice)
    }

    @Test
    fun `a 200 that left the old address isn't a link`() = runTest(dispatcher) {
        adGuard.stored = adGuard.stored.copy(address = "198.51.100.4")
        adGuard.applies = false
        val vm = page()
        tapLink(vm)
        assertEquals(AdGuardLinkNotice.Failed(AdGuardSettingWriteError.Unknown), vm.now.notice)
    }

    @Test
    fun `linked again to the address it had, from a network with several`() = runTest(dispatcher) {
        adGuard.stored = adGuard.stored.copy(address = "203.0.113.99")
        adGuard.links = "203.0.113.99"
        val vm = page()
        tapLink(vm)
        assertEquals(AdGuardLinkNotice.Linked("203.0.113.99"), vm.now.notice)
    }

    @Test
    fun `a link that was sent arrives, also when another device is opened meanwhile`() = runTest(dispatcher) {
        val vm = page()
        adGuard.changeGate = CompletableDeferred()
        tapLink(vm)
        vm.pageLeft()
        vm.open("d2")
        advanceUntilIdle()
        adGuard.changeGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals("it wasn't cancelled half-way", here, adGuard.stored.address)
        assertNull("nothing is said on the other device's page", vm.now.notice)
        assertEquals("d2", vm.now.device?.id)
        assertNull(vm.now.working)
    }

    @Test
    fun `refused by AdGuard`() = runTest(dispatcher) {
        adGuard.applies = false
        adGuard.answer = refused(400)
        adGuard.stored = adGuard.stored.copy(address = "198.51.100.4")
        val vm = page()
        tapLink(vm)
        assertEquals(AdGuardLinkNotice.Refused, vm.now.notice)
        assertEquals("198.51.100.4", vm.now.device?.address)
    }

    @Test
    fun `too many requests isn't a limit of the plan`() = runTest(dispatcher) {
        adGuard.applies = false
        adGuard.answer = refused(429)
        val vm = page()
        tapLink(vm)
        assertEquals(AdGuardLinkNotice.Failed(AdGuardSettingWriteError.TooManyRequests), vm.now.notice)
    }

    @Test
    fun `a lost answer is read again, and it was linked`() = runTest(dispatcher) {
        adGuard.answer = lost
        val vm = page()
        tapLink(vm)
        assertEquals(AdGuardLinkNotice.Linked(here), vm.now.notice)
    }

    @Test
    fun `no answer at all claims nothing, and the page asks again`() = runTest(dispatcher) {
        val vm = page()
        adGuard.answer = lost
        adGuard.reads += ok(adGuard.stored)
        adGuard.reads += lost
        tapLink(vm)
        assertNull(vm.now.notice)
        assertNull("neither linked nor not", vm.now.device)
        assertEquals(AdGuardLoadError.Offline, vm.now.error)
        vm.refresh()
        advanceUntilIdle()
        assertEquals(here, vm.now.device?.address)
    }

    @Test
    fun `without a connection nothing is sent and the page stays`() = runTest(dispatcher) {
        val vm = page()
        adGuard.reads += neverSent
        tapLink(vm)
        assertEquals(AdGuardLinkNotice.Failed(AdGuardSettingWriteError.Offline), vm.now.notice)
        assertEquals(emptyList<String>(), adGuard.changes)
        assertNotNull(vm.now.device)
    }

    @Test
    fun `two taps link once`() = runTest(dispatcher) {
        val vm = page()
        vm.link()
        tapLink(vm)
        assertEquals(listOf("link"), adGuard.changes)
    }

    @Test
    fun `leaving while the app still looks sends nothing, a link on its way goes on`() = runTest(dispatcher) {
        val vm = page()
        adGuard.readGate = CompletableDeferred()
        tapLink(vm)
        vm.pageLeft()
        adGuard.readGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(emptyList<String>(), adGuard.changes)
        assertNull(vm.now.working)

        adGuard.changeGate = CompletableDeferred()
        tapLink(vm)
        vm.pageLeft()
        adGuard.changeGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(AdGuardLinkNotice.Linked(here), vm.now.notice)
    }

    @Test
    fun `leaving takes the question along`() = runTest(dispatcher) {
        network = PhoneNetwork.Other
        val vm = page()
        tapLink(vm)
        vm.pageLeft()
        assertNull(vm.now.question)
    }

    @Test
    fun `another account or device sends nothing with the old link`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = page(accounts)
        adGuard.readGate = CompletableDeferred()
        tapLink(vm)
        accounts.add("other@example.com", AdGuardCredential.OAuth("access 2", "refresh 2", Long.MAX_VALUE))
        adGuard.readGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(emptyList<String>(), adGuard.changes)
        assertNull(vm.now.device)

        vm.open("d1")
        advanceUntilIdle()
        adGuard.readGate = CompletableDeferred()
        tapLink(vm)
        vm.open("d2")
        adGuard.readGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(emptyList<String>(), adGuard.changes)
        assertEquals("d2", vm.now.device?.id)
        assertNull(vm.now.working)
    }

    // --- unlinking ---

    @Test
    fun `unlinking names the DDNS name it takes along`() = runTest(dispatcher) {
        adGuard.stored = adGuard.stored.copy(address = here, ddnsId = 5)
        adGuard.name = AdGuardDdns("home.example.org", 1L, false)
        val vm = page()
        vm.askUnlink()
        assertEquals(AdGuardLinkQuestion.Unlink(hasDdns = true, ddnsName = "home.example.org"), vm.now.question)
        assertEquals(emptyList<String>(), adGuard.calls)
        yes(vm)
        assertEquals(listOf("unlink"), adGuard.changes)
        assertEquals(AdGuardLinkNotice.Unlinked, vm.now.notice)
        assertNull(vm.now.device?.ddnsId)
    }

    @Test
    fun `a name that couldn't be read goes too`() = runTest(dispatcher) {
        adGuard.stored = adGuard.stored.copy(address = here, ddnsId = 5)
        val vm = page()
        vm.askUnlink()
        assertEquals(AdGuardLinkQuestion.Unlink(hasDdns = true, ddnsName = null), vm.now.question)
    }

    @Test
    fun `still linked after unlinking is a failure`() = runTest(dispatcher) {
        adGuard.stored = adGuard.stored.copy(address = here)
        adGuard.applies = false
        val vm = page()
        vm.askUnlink()
        yes(vm)
        assertEquals(AdGuardLinkNotice.Failed(AdGuardSettingWriteError.Unknown), vm.now.notice)
    }

    // --- DDNS ---

    private fun TestScope.save(vm: AdGuardLinkedIpViewModel, name: String? = null) {
        name?.let(vm::setDdnsText)
        vm.saveDdns()
        advanceUntilIdle()
    }

    @Test
    fun `a name is set, and the address with it`() = runTest(dispatcher) {
        val vm = page()
        vm.editDdns()
        save(vm, " Home.Example.org ")
        assertEquals(listOf("set home.example.org"), adGuard.changes)
        assertEquals(AdGuardLinkNotice.DdnsSet("home.example.org"), vm.now.notice)
        assertNull(vm.now.ddnsForm)
        assertEquals(here, vm.now.device?.address)
    }

    @Test
    fun `what is no name asks nothing of AdGuard`() = runTest(dispatcher) {
        val vm = page()
        vm.editDdns()
        listOf("", "home", "203.0.113.7", "a b.example.org", "straße.de").forEach {
            save(vm, it)
            assertEquals(it, AdGuardDdnsError.Invalid, vm.now.ddnsForm?.error)
        }
        assertEquals(emptyList<String>(), adGuard.calls)
    }

    @Test
    fun `the dialog says whose address is taken, and the next Save sends it`() = runTest(dispatcher) {
        adGuard.use = ok(AdGuardConnection(here, AdGuardAddressUse.OtherDevice("Console")))
        val vm = page()
        vm.editDdns()
        save(vm, "home.example.org")
        assertEquals(AdGuardAddressUse.OtherDevice("Console"), vm.now.ddnsForm?.doubts?.takenFrom)
        assertEquals(false, vm.now.ddnsForm?.submitting)
        assertEquals(emptyList<String>(), adGuard.changes)
        vm.setDdnsText("other.example.org")
        assertNull("another name is another question", vm.now.ddnsForm?.doubts)
        save(vm)
        save(vm)
        assertEquals(listOf("set other.example.org"), adGuard.changes)
    }

    @Test
    fun `a refused name stays in the dialog`() = runTest(dispatcher) {
        adGuard.applies = false
        adGuard.answer = refused(400, "IP_ADDRESS_MISMATCH")
        val vm = page()
        vm.editDdns()
        save(vm, "home.example.org")
        assertEquals(AdGuardDdnsForm("home.example.org", error = AdGuardDdnsError.Refused), vm.now.ddnsForm)
        assertNull(vm.now.working)
        assertNull(vm.now.notice)
    }

    @Test
    fun `the name it already has, refused, isn't a success`() = runTest(dispatcher) {
        adGuard.stored = adGuard.stored.copy(ddnsId = 5)
        adGuard.name = AdGuardDdns("home.example.org", 1L, false)
        adGuard.applies = false
        adGuard.answer = refused(400, "IP_ADDRESS_MISMATCH")
        val vm = page()
        vm.editDdns()
        assertEquals("home.example.org", vm.now.ddnsForm?.text)
        save(vm)
        assertEquals(AdGuardDdnsError.Refused, vm.now.ddnsForm?.error)
    }

    @Test
    fun `a refused name whose old name couldn't be read isn't a success either`() = runTest(dispatcher) {
        adGuard.stored = adGuard.stored.copy(ddnsId = 5)
        adGuard.name = AdGuardDdns("home.example.org", 1L, false)
        adGuard.applies = false
        adGuard.answer = refused(400, "IP_ADDRESS_MISMATCH")
        val vm = page()
        vm.editDdns()
        adGuard.names += lost
        save(vm, "home.example.org")
        assertEquals(AdGuardDdnsError.Refused, vm.now.ddnsForm?.error)
    }

    @Test
    fun `saved, but the name can't be read - the page stays and claims nothing`() = runTest(dispatcher) {
        val vm = page()
        vm.editDdns()
        adGuard.names += lost
        save(vm, "home.example.org")
        assertNotNull(vm.now.device)
        assertNull(vm.now.ddnsForm)
        assertNull(vm.now.working)
        assertEquals(AdGuardLinkNotice.NotConfirmed, vm.now.notice)
    }

    @Test
    fun `a device removed meanwhile closes the dialog`() = runTest(dispatcher) {
        val vm = page()
        vm.editDdns()
        adGuard.reads += refused(404)
        save(vm, "home.example.org")
        assertTrue(vm.now.gone)
        assertNull(vm.now.ddnsForm)
    }

    @Test
    fun `too many requests in the dialog`() = runTest(dispatcher) {
        adGuard.applies = false
        adGuard.answer = refused(429)
        val vm = page()
        vm.editDdns()
        save(vm, "home.example.org")
        assertEquals(AdGuardDdnsError.TooManyRequests, vm.now.ddnsForm?.error)
    }

    @Test
    fun `looking the name up now, and a look that failed`() = runTest(dispatcher) {
        adGuard.stored = adGuard.stored.copy(ddnsId = 5)
        adGuard.name = AdGuardDdns("home.example.org", 1L, false)
        val vm = page()
        vm.updateDdns()
        advanceUntilIdle()
        assertEquals(AdGuardLinkNotice.DdnsUpdated, vm.now.notice)
        adGuard.name = AdGuardDdns("home.example.org", 1L, failed = true)
        vm.updateDdns()
        advanceUntilIdle()
        assertEquals(AdGuardLinkNotice.DdnsNotUpdated, vm.now.notice)
    }

    @Test
    fun `a 200 after which the time is the old one is no look`() = runTest(dispatcher) {
        adGuard.stored = adGuard.stored.copy(ddnsId = 5)
        adGuard.name = AdGuardDdns("home.example.org", 1L, false)
        adGuard.applies = false
        val vm = page()
        vm.updateDdns()
        advanceUntilIdle()
        assertEquals(AdGuardLinkNotice.Failed(AdGuardSettingWriteError.Unknown), vm.now.notice)
    }

    @Test
    fun `without the address of this connection no name is sent, for nobody knows whose it is`() = runTest(dispatcher) {
        val vm = page()
        vm.editDdns()
        adGuard.use = lost
        save(vm, "home.example.org")
        assertEquals(AdGuardDdnsError.Offline, vm.now.ddnsForm?.error)
        assertEquals(emptyList<String>(), adGuard.changes)
    }

    @Test
    fun `leaving while the name is being saved - a refusal is a message, not a dialog on the next visit`() = runTest(dispatcher) {
        adGuard.applies = false
        adGuard.answer = refused(400, "IP_ADDRESS_MISMATCH")
        val vm = page()
        vm.editDdns()
        adGuard.changeGate = CompletableDeferred()
        save(vm, "home.example.org")
        vm.pageLeft()
        adGuard.changeGate?.complete(Unit)
        advanceUntilIdle()
        assertNull(vm.now.ddnsForm)
        assertEquals(AdGuardLinkNotice.DdnsRefused, vm.now.notice)
        assertNull(vm.now.working)
    }

    @Test
    fun `removing the name asks, and keeps the address`() = runTest(dispatcher) {
        adGuard.stored = adGuard.stored.copy(address = here, ddnsId = 5)
        val vm = page()
        vm.askRemoveDdns()
        assertEquals(emptyList<String>(), adGuard.calls)
        yes(vm)
        assertEquals(listOf("remove"), adGuard.changes)
        assertEquals(AdGuardLinkNotice.DdnsRemoved, vm.now.notice)
        assertEquals(here, vm.now.device?.address)
    }

    @Test
    fun `nothing of the page prints a link`() = runTest(dispatcher) {
        adGuard.stored = adGuard.stored.copy(link = AdGuardIpLink("d1", "Abc123"), ddnsLink = AdGuardIpLink("d1", "Abc123"))
        assertFalse("Abc123" in page().now.toString())
    }
}
