package org.rafee_m.dnshub.data.account

import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

internal fun nextDnsKey(key: String) = AccountCredential.NextDnsApiKey(key)

internal fun storedNextDns(
    id: String,
    email: String? = "$id@example.com",
    key: String? = "key-$id",
) = StoredAccount(
    id = AccountId(id),
    service = DnsService.NEXTDNS,
    email = email,
    profileId = null,
    profileName = null,
    adGuardAccountId = null,
    credential = key?.let(::nextDnsKey),
)
