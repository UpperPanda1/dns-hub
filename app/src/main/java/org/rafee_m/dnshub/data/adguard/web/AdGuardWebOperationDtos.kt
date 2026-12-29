package org.rafee_m.dnshub.data.adguard.web

import com.google.gson.annotations.SerializedName

/** `DELETE …/clear_log_stats`: AdGuard does it on the side; this names the job (live 2026-12-29). */
class AdGuardWebOperationDto(@SerializedName("operation_id") val id: String? = null)

/** `GET /api/v1/operations/{id}`. */
class AdGuardWebProgressDto(@SerializedName("done") val done: Boolean? = null)
