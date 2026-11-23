package org.rafee_m.dnshub.data.nextdns.logs

import org.rafee_m.dnshub.domain.nextdns.ApiResult

sealed interface LogExportResult {
    data object Success : LogExportResult
    data class ApiFailure(val result: ApiResult<Nothing>) : LogExportResult
    data class DestinationFailure(val cause: Throwable) : LogExportResult
}
