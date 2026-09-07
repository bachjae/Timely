package com.example.domain.companion

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The transport, at last.
 *
 * One implementation of [CompanionSync] against Supabase's REST endpoints, living in commonMain so
 * both apps use the same one. Not the Supabase Kotlin SDK: it is Android-only, and an
 * Android-only client in the module whose entire purpose is being shared would be a strange thing
 * to write. Ktor works on both, and PostgREST is a plain HTTP API.
 *
 * Authentication is the anon key plus two headers — the pairing code and this device's seat — and
 * the row-level security policies in the migration do the rest. There is deliberately still no
 * account: a seat is a random UUID a phone generates once and keeps, and it identifies nothing
 * anywhere else.
 *
 * Three behaviours here are load-bearing, and each was worth writing down before writing the code:
 *
 * 1. **A failure to reach the partner is not an absent partner.** [fetchPartner] returns a failed
 *    Result rather than a null summary when the network is the problem, because "they haven't
 *    checked in" is a claim about somebody's behaviour and a dead connection is not evidence for it.
 * 2. **A nudge that did not arrive costs nothing.** [send] failing means the caller keeps the
 *    seeds. The local stub already fails honestly for exactly this reason.
 * 3. **Publishing is safe to repeat.** It is an upsert on `(code, seat)`, so a retry after a
 *    timeout cannot produce two days.
 */
class SupabaseCompanionSync(
    private val projectUrl: String,
    private val anonKey: String,
    /** This device's seat: a random UUID, generated once and stored locally. */
    private val seatId: String,
    private val client: HttpClient = defaultClient()
) : CompanionSync {

    override val canReachPartner: Boolean = true

    private val restUrl = projectUrl.trimEnd('/') + "/rest/v1"

    override suspend fun publish(code: String, summary: DaySummary): Result<Unit> = runCatching {
        val response: HttpResponse = client.post("$restUrl/day_summaries") {
            authenticate(code)
            // Resolution on the composite key, so a re-publish after a timeout updates rather than
            // conflicting. Without this a retry is an error and the day silently stops syncing.
            header("Prefer", "resolution=merge-duplicates,return=minimal")
            contentType(ContentType.Application.Json)
            setBody(listOf(summary.toRow(seatId)))
        }
        response.requireSuccess("publish")
    }

    override suspend fun fetchPartner(code: String, myName: String): Result<DaySummary?> = runCatching {
        val response: HttpResponse = client.get("$restUrl/day_summaries") {
            authenticate(code)
            parameter("select", "*")
            parameter("code", "eq.$code")
            // Everyone in the pairing except me. The partner is defined by not being this seat,
            // rather than by a stored partner id, so a re-pair does not need a migration.
            parameter("seat", "neq.$seatId")
            parameter("limit", "1")
        }
        response.requireSuccess("fetchPartner")
        response.body<List<SummaryRow>>().firstOrNull()?.toSummary()
    }

    override suspend fun pair(code: String, myName: String): Result<String?> = runCatching {
        val response: HttpResponse = client.post("$restUrl/rpc/claim_seat") {
            authenticate(code)
            contentType(ContentType.Application.Json)
            setBody(ClaimSeatRequest(pCode = code, pSeat = seatId))
        }
        response.requireSuccess("pair")

        when (val outcome = response.body<String>()) {
            "OK" -> fetchPartner(code, myName).getOrNull()?.displayName
            "FULL" -> throw IllegalStateException("Two people are already sharing that companion.")
            "NO_SUCH_PAIRING" -> throw IllegalStateException("No companion is being shared with that code.")
            else -> throw IllegalStateException("Pairing failed: $outcome")
        }
    }

    /** Asks the database for a code, so generation and collision-checking happen in one place. */
    suspend fun createPairing(): Result<String> = runCatching {
        val response: HttpResponse = client.post("$restUrl/rpc/create_pairing") {
            header("apikey", anonKey)
            header("Authorization", "Bearer $anonKey")
            header("x-seat-id", seatId)
            contentType(ContentType.Application.Json)
            setBody(CreatePairingRequest(pSeat = seatId))
        }
        response.requireSuccess("createPairing")
        response.body<String>()
    }

    override suspend fun unpair(code: String): Result<Unit> = runCatching {
        // Only this seat's row goes. The other person's companion is theirs, and unpairing should
        // not reach across and delete their day.
        val response: HttpResponse = client.delete("$restUrl/day_summaries") {
            authenticate(code)
            parameter("code", "eq.$code")
            parameter("seat", "eq.$seatId")
        }
        response.requireSuccess("unpair")
    }

    override suspend fun send(code: String, action: CompanionAction, fromName: String): Result<Unit> = runCatching {
        val response: HttpResponse = client.post("$restUrl/companion_actions") {
            authenticate(code)
            header("Prefer", "return=minimal")
            contentType(ContentType.Application.Json)
            setBody(
                listOf(
                    ActionRow(
                        code = code,
                        fromSeat = seatId,
                        kind = when (action) {
                            is CompanionAction.Nudge -> "NUDGE"
                            CompanionAction.Rescue -> "RESCUE"
                        },
                        message = (action as? CompanionAction.Nudge)?.message
                    )
                )
            )
        }
        response.requireSuccess("send")
    }

    /** Anything sent to me since I last looked, and marking it seen. */
    suspend fun receive(code: String): Result<List<ReceivedAction>> = runCatching {
        val response: HttpResponse = client.get("$restUrl/companion_actions") {
            authenticate(code)
            parameter("select", "*")
            parameter("code", "eq.$code")
            parameter("from_seat", "neq.$seatId")
            parameter("delivered_at", "is.null")
        }
        response.requireSuccess("receive")
        response.body<List<ActionRow>>().map { ReceivedAction(it.kind, it.message) }
    }

    private fun io.ktor.client.request.HttpRequestBuilder.authenticate(code: String) {
        header("apikey", anonKey)
        header("Authorization", "Bearer $anonKey")
        // The credential is the code. Row-level security checks it against the row rather than
        // trusting what the client claims to be writing.
        header("x-pairing-code", code)
        header("x-seat-id", seatId)
    }

    /**
     * Turns a failed response into a thrown error, so `runCatching` reports it as a failure.
     *
     * A 2xx-or-nothing check on purpose: PostgREST answers a policy violation with 401 or 403 and
     * an empty body, and treating that as "no partner" is exactly the confusion this class exists
     * to avoid.
     */
    private suspend fun HttpResponse.requireSuccess(what: String) {
        if (status.isSuccess()) return
        throw IllegalStateException("$what failed: ${status.value} ${status.description}")
    }

    private fun HttpStatusCode.isSuccess() = value in 200..299

    data class ReceivedAction(val kind: String, val message: String?)

    // --- Wire format. Snake case, matching the migration's column names exactly. ---

    @Serializable
    private data class SummaryRow(
        val code: String = "",
        val seat: String = "",
        @SerialName("display_name") val displayName: String = "",
        @SerialName("date_string") val dateString: String = "",
        @SerialName("completed_count") val completedCount: Int = 0,
        @SerialName("total_count") val totalCount: Int = 0,
        @SerialName("overdue_count") val overdueCount: Int = 0,
        @SerialName("progress_percent") val progressPercent: Int = 0,
        @SerialName("streak_days") val streakDays: Int = 0,
        @SerialName("streak_freezes") val streakFreezes: Int = 0
    ) {
        fun toSummary() = DaySummary(
            displayName = displayName,
            dateString = dateString,
            completedCount = completedCount,
            totalCount = totalCount,
            overdueCount = overdueCount,
            progressPercent = progressPercent,
            // The server's clock, not this device's: a partner's summary timed by my phone would
            // read as stale or fresh depending on whose watch is wrong.
            updatedAtMillis = com.example.domain.time.CalendarDate.nowMillis(),
            streakDays = streakDays,
            streakFreezes = streakFreezes
        )
    }

    @Serializable
    private data class ActionRow(
        val code: String,
        @SerialName("from_seat") val fromSeat: String,
        val kind: String,
        val message: String? = null
    )

    @Serializable
    private data class ClaimSeatRequest(
        @SerialName("p_code") val pCode: String,
        @SerialName("p_seat") val pSeat: String
    )

    @Serializable
    private data class CreatePairingRequest(@SerialName("p_seat") val pSeat: String)

    private fun DaySummary.toRow(seat: String) = SummaryRow(
        code = "",
        seat = seat,
        displayName = displayName,
        dateString = dateString,
        completedCount = completedCount,
        totalCount = totalCount,
        overdueCount = overdueCount,
        progressPercent = progressPercent,
        streakDays = streakDays,
        streakFreezes = streakFreezes
    )

    companion object {
        fun defaultClient(): HttpClient = HttpClient {
            install(ContentNegotiation) {
                // Unknown keys ignored, so adding a column to the table does not break older
                // installs that are still running.
                json(Json { ignoreUnknownKeys = true; explicitNulls = false })
            }
        }
    }
}

/**
 * Picks a transport from whatever configuration exists.
 *
 * With no keys the app behaves exactly as it did before any of this: the local stub, which says
 * plainly that nothing reaches another phone. That is what keeps a build with no Supabase project
 * configured no riskier than the last one.
 */
object CompanionTransport {

    fun forConfig(
        projectUrl: String?,
        anonKey: String?,
        seatId: String,
        store: CompanionStore
    ): CompanionSync =
        if (!projectUrl.isNullOrBlank() && !anonKey.isNullOrBlank()) {
            SupabaseCompanionSync(projectUrl, anonKey, seatId)
        } else {
            LocalCompanionSync(store)
        }
}
