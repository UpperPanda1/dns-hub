package org.rafee_m.dnshub.viewmodel.adguard

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.account.AccountCredential
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.account.repository
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceType
import org.rafee_m.dnshub.data.adguard.device.AdGuardSecretAddress
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardAppleProfile
import org.rafee_m.dnshub.domain.adguard.AdGuardProfileEntryError
import org.rafee_m.dnshub.domain.adguard.AdGuardProfileList
import org.rafee_m.dnshub.domain.adguard.AdGuardProfileProtocol

/** The page of a device's Apple profile (plan 2027-01-01-profile-options-and-start, Task W3), on a real account store. */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardProfileViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val calls = object : AdGuardProfileCalls {
        val seen = mutableListOf<String>()
        val asked = mutableListOf<AdGuardAppleProfile>()
        var closed = false
        var device: ApiResult<AdGuardDevice>? = null
        var file: ApiResult<ByteArray> = ok("profile".encodeToByteArray())
        var link: ApiResult<AdGuardSecretAddress> = ok(AdGuardSecretAddress("https://api.adguard-dns.io/x"))
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun device(account: AccountId, deviceId: String): ApiResult<AdGuardDevice> {
            seen += "device $deviceId"
            return device ?: ok(AdGuardDevice(deviceId, "iPhone", AdGuardDeviceType.Ios, "s1", true, null, false, closed))
        }

        override suspend fun file(account: AccountId, deviceId: String, profile: AdGuardAppleProfile): ApiResult<ByteArray> {
            seen += "file $deviceId"
            asked += profile
            gate?.await()
            return file
        }

        override suspend fun link(account: AccountId, deviceId: String, profile: AdGuardAppleProfile): ApiResult<AdGuardSecretAddress> {
            seen += "link $deviceId"
            asked += profile
            gate?.await()
            return link
        }
    }
    private val files = FakeDocuments()
    private val password = AdGuardCredential.OAuth("access", "refresh", Long.MAX_VALUE)

    private suspend fun accounts(credential: AdGuardCredential = password): AccountRepository = repository(ioDispatcher = dispatcher).apply {
        saveSignIn(DnsService.ADGUARD, "me@example.com", AccountCredential.AdGuard(credential), activate = true, target = null)
    }

    private suspend fun TestScope.opened(accounts: AccountRepository? = null): AdGuardProfileViewModel =
        AdGuardProfileViewModel(accounts ?: accounts(), calls, files).also {
            it.open("d1")
            advanceUntilIdle()
        }

    private val AdGuardProfileViewModel.now get() = state.value

    private fun AdGuardProfileViewModel.add(list: AdGuardProfileList, text: String) {
        startEntry(list)
        setEntry(text)
        confirmEntry()
    }

    @Test
    fun `the plain profile needs no choice, and is there before anyone is asked where to save it`() = runTest(dispatcher) {
        val vm = opened()
        vm.createFile()
        vm.createFile()
        assertEquals(AdGuardProfileWork.File, vm.now.working)
        advanceUntilIdle()

        assertEquals("two taps, one call", listOf(AdGuardAppleProfile()), calls.asked)
        assertEquals(AdGuardProfileReady.AskWhere, vm.now.ready)
        vm.readyHandled()
        assertNull("asked once, also after turning the phone", vm.now.ready)
        vm.saveFile("content://downloads/1")
        advanceUntilIdle()
        assertEquals(mapOf("content://downloads/1" to "profile"), files.written)
        assertEquals(AdGuardProfileNotice.Saved, vm.now.notice)
    }

    @Test
    fun `what is chosen is in the file and in the link`() = runTest(dispatcher) {
        val vm = opened()
        vm.setProtocol(AdGuardProfileProtocol.Tls)
        vm.add(AdGuardProfileList.Wifi, "Home")
        vm.add(AdGuardProfileList.Domains, "a.example, b.example")
        vm.add(AdGuardProfileList.Domains, "c.example")
        vm.remove(AdGuardProfileList.Domains, "b.example")
        val chosen = AdGuardAppleProfile(AdGuardProfileProtocol.Tls, listOf("Home"), listOf("a.example", "c.example"))

        vm.createFile()
        advanceUntilIdle()
        vm.readyHandled()
        vm.createLink()
        advanceUntilIdle()

        assertEquals(listOf(chosen, chosen), calls.asked)
        assertEquals("https://api.adguard-dns.io/x", (vm.now.ready as AdGuardProfileReady.Share).link.reveal())
    }

    @Test
    fun `a wrong entry stays in the dialog with its reason, and typing clears it`() = runTest(dispatcher) {
        val vm = opened()
        vm.add(AdGuardProfileList.Domains, "good.example bad_one")
        assertEquals(AdGuardProfileEntryError.NotDomain, vm.now.entry?.error)
        assertEquals("bad_one", vm.now.entry?.wrong)
        assertTrue(vm.now.profile.domains.isEmpty())
        vm.setEntry("good.example")
        assertNull(vm.now.entry?.error)
        vm.confirmEntry()
        assertNull(vm.now.entry)
        assertEquals(listOf("good.example"), vm.now.profile.domains)
    }

    @Test
    fun `an entry can be corrected, and saved as it was`() = runTest(dispatcher) {
        val vm = opened()
        vm.add(AdGuardProfileList.Wifi, "Hme")
        vm.startEntry(AdGuardProfileList.Wifi, "Hme")
        assertEquals("Hme", vm.now.entry?.text)
        vm.confirmEntry()
        assertEquals("it isn't taken by itself", listOf("Hme"), vm.now.profile.wifi)
        vm.startEntry(AdGuardProfileList.Wifi, "Hme")
        vm.setEntry("Home")
        vm.confirmEntry()
        assertEquals(listOf("Home"), vm.now.profile.wifi)
    }

    @Test
    fun `while a profile is on its way nothing of it changes`() = runTest(dispatcher) {
        calls.gate = CompletableDeferred()
        val vm = opened()
        vm.createFile()
        runCurrent()
        vm.setProtocol(AdGuardProfileProtocol.Tls)
        vm.startEntry(AdGuardProfileList.Wifi)
        vm.createLink()
        runCurrent()
        assertEquals(AdGuardProfileProtocol.Https, vm.now.profile.protocol)
        assertNull(vm.now.entry)
        assertEquals(listOf("device d1", "file d1"), calls.seen)
    }

    @Test
    fun `cancelling writes nothing and says nothing`() = runTest(dispatcher) {
        val vm = opened()
        vm.createFile()
        advanceUntilIdle()
        vm.readyHandled()
        vm.saveFile(null)
        advanceUntilIdle()
        assertTrue(files.written.isEmpty())
        assertTrue(files.discarded.isEmpty())
        assertNull(vm.now.notice)
    }

    @Test
    fun `a file that can't be read or written is said, and no empty one stays behind`() = runTest(dispatcher) {
        val vm = opened()
        calls.file = ApiResult.NetworkFailure(IOException("offline"))
        vm.createFile()
        advanceUntilIdle()
        assertNull("nobody is asked for a place in vain", vm.now.ready)
        assertEquals(AdGuardProfileNotice.Failed(AdGuardSettingWriteError.Offline), vm.now.notice)

        calls.file = ApiResult.ServerFailure(414, emptyList())
        vm.createFile()
        advanceUntilIdle()
        assertEquals(AdGuardProfileNotice.TooManyExceptions, vm.now.notice)

        calls.file = ok(byteArrayOf(1))
        files.works = false
        vm.createFile()
        advanceUntilIdle()
        vm.readyHandled()
        vm.saveFile("content://full")
        advanceUntilIdle()
        assertEquals(AdGuardProfileNotice.NotSaved, vm.now.notice)
        // Android ended the app while the place was chosen: the profile is gone.
        vm.saveFile("content://again")
        advanceUntilIdle()
        assertEquals(listOf("content://full", "content://again"), files.discarded)
    }

    @Test
    fun `leaving the page opens nothing later, and keeps what was chosen`() = runTest(dispatcher) {
        val vm = opened()
        vm.add(AdGuardProfileList.Wifi, "Home")
        // AdGuard's answer comes only when the user has gone.
        calls.gate = CompletableDeferred()
        vm.createLink()
        runCurrent()
        vm.pageLeft()
        calls.gate?.complete(Unit)
        advanceUntilIdle()
        vm.open("d1")
        advanceUntilIdle()
        assertNull(vm.now.ready)
        assertNull(vm.now.working)
        assertEquals(listOf("Home"), vm.now.profile.wifi)
        vm.createLink()
        advanceUntilIdle()
        assertTrue("a new tap works", vm.now.ready is AdGuardProfileReady.Share)
    }

    @Test
    fun `no profile for a device it would leave unfiltered`() = runTest(dispatcher) {
        val vm = opened()
        calls.closed = true
        vm.open("d1")
        advanceUntilIdle()
        assertTrue(vm.now.closed)
        vm.createFile()
        vm.createLink()
        advanceUntilIdle()
        assertEquals(listOf("device d1", "device d1"), calls.seen)
    }

    @Test
    fun `with an API key there is the file but no link`() = runTest(dispatcher) {
        val vm = opened(accounts(AdGuardCredential.ApiKey("key")))
        assertFalse(vm.now.canShare)
        vm.createLink()
        advanceUntilIdle()
        assertFalse("link d1" in calls.seen)
        vm.createFile()
        advanceUntilIdle()
        assertEquals(AdGuardProfileReady.AskWhere, vm.now.ready)
    }

    @Test
    fun `another device and another account start empty`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = opened(accounts)
        vm.add(AdGuardProfileList.Wifi, "Home")
        vm.open("d2")
        advanceUntilIdle()
        assertTrue(vm.now.profile.wifi.isEmpty())
        vm.add(AdGuardProfileList.Wifi, "Home")
        calls.gate = CompletableDeferred()
        vm.createFile()
        runCurrent()
        // Another token: with the same one it would be the same account.
        accounts.saveSignIn(DnsService.ADGUARD, "other@example.com", AccountCredential.AdGuard(AdGuardCredential.OAuth("a2", "r2", Long.MAX_VALUE)), activate = true, target = null)
        calls.gate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(AdGuardProfileUiState(), vm.now)
    }

    @Test
    fun `a device that is gone is said, and a failed read can be repeated`() = runTest(dispatcher) {
        calls.device = ApiResult.NetworkFailure(IOException())
        val vm = opened()
        assertEquals(AdGuardLoadError.Offline, vm.now.error)
        vm.createFile()
        advanceUntilIdle()
        assertTrue(calls.asked.isEmpty())
        calls.device = ApiResult.ServerFailure(404, emptyList())
        vm.refresh()
        advanceUntilIdle()
        assertTrue(vm.now.gone)
        assertNull(vm.now.error)
    }

    @Test
    fun `neither a Wi-Fi name nor the link is printed`() = runTest(dispatcher) {
        val vm = opened()
        vm.add(AdGuardProfileList.Wifi, "My street 5")
        vm.startEntry(AdGuardProfileList.Wifi)
        vm.setEntry("Flat 7")
        vm.createLink()
        advanceUntilIdle()
        val printed = vm.now.toString()
        assertFalse(printed, printed.contains("street") || printed.contains("Flat") || printed.contains("https"))
    }
}
