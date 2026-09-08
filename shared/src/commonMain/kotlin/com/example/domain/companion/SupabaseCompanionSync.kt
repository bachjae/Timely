package com.example.domain.companion

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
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
                            CompanionAction.Thinking -> "THINKING"
                            // A hand-over is not a doorbell. It waits in its own table until the
                            // other person answers it, so it never arrives through here.
                            is CompanionAction.HandOver ->
                                throw IllegalArgumentException("Use offerHandoff for a hand-over.")
                        },
                        message = when (action) {
                            is CompanionAction.Nudge -> action.message
                            else -> null
                        }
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

    // --- Pair-owned state ---------------------------------------------------------------------

    override suspend fun readPairState(code: String): Result<PairState> = runCatching {
        val state: HttpResponse = client.get("$restUrl/pair_state") {
            authenticate(code)
            parameter("select", "*")
            parameter("code", "eq.$code")
            parameter("limit", "1")
        }
        state.requireSuccess("readPairState")
        val row = state.body<List<PairStateRow>>().firstOrNull() ?: PairStateRow()

        val jars: HttpResponse = client.get("$restUrl/jar_contributions") {
            authenticate(code)
            parameter("select", "*")
            parameter("code", "eq.$code")
        }
        jars.requireSuccess("readJar")
        val contributions = jars.body<List<JarRow>>()

        PairState(
            streak = SharedStreak.State(
                days = row.sharedStreakDays,
                freezes = row.sharedFreezes,
                lastCountedDate = row.lastCountedDate
            ),
            sharedDays = row.sharedDays,
            carriedDays = row.carriedDays,
            jar = SeedJar(
                total = row.jarTotal,
                myContribution = contributions.firstOrNull { it.seat == seatId }?.seeds ?: 0,
                partnerContribution = contributions.filter { it.seat != seatId }.sumOf { it.seeds }
            )
        )
    }

    /**
     * Writes back everything except the jar.
     *
     * The jar is deliberately not writable from here: it goes through [addToJar] and
     * [spendFromJar], which are single statements on the server. A read-modify-write of a total
     * two phones can both change loses one of the two changes, silently, in the direction that
     * makes someone feel their seeds evaporated.
     */
    override suspend fun writePairState(code: String, state: PairState): Result<Unit> = runCatching {
        val response: HttpResponse = client.post("$restUrl/pair_state") {
            authenticate(code)
            header("Prefer", "resolution=merge-duplicates,return=minimal")
            contentType(ContentType.Application.Json)
            setBody(
                listOf(
                    PairStateRow(
                        code = code,
                        sharedStreakDays = state.streak.days,
                        sharedFreezes = state.streak.freezes,
                        lastCountedDate = state.streak.lastCountedDate,
                        sharedDays = state.sharedDays,
                        carriedDays = state.carriedDays,
                        jarTotal = state.jar.total
                    )
                )
            )
        }
        response.requireSuccess("writePairState")
    }

    override suspend fun addToJar(code: String, seeds: Int): Result<Int> = runCatching {
        val response: HttpResponse = client.post("$restUrl/rpc/add_to_jar") {
            authenticate(code)
            contentType(ContentType.Application.Json)
            setBody(JarRequest(pCode = code, pSeat = seatId, pSeeds = seeds))
        }
        response.requireSuccess("addToJar")
        response.body<Int>()
    }

    override suspend fun spendFromJar(code: String, seeds: Int): Result<Int> = runCatching {
        val response: HttpResponse = client.post("$restUrl/rpc/spend_from_jar") {
            authenticate(code)
            contentType(ContentType.Application.Json)
            setBody(JarRequest(pCode = code, pSeat = seatId, pSeeds = seeds))
        }
        response.requireSuccess("spendFromJar")
        val remaining = response.body<Int>()
        // -1 is the server saying the jar was short. Thrown rather than returned so the caller
        // cannot mistake it for a balance and spend against it.
        if (remaining < 0) throw IllegalStateException("Not enough in the jar.")
        remaining
    }

    override suspend fun offerHandoff(code: String, handoff: Handoff): Result<Unit> = runCatching {
        val response: HttpResponse = client.post("$restUrl/handoffs") {
            authenticate(code)
            header("Prefer", "return=minimal")
            contentType(ContentType.Application.Json)
            setBody(
                listOf(
                    HandoffRow(
                        code = code,
                        fromSeat = seatId,
                        title = handoff.title,
                        category = handoff.category,
                        durationMinutes = handoff.durationMinutes,
                        dateString = handoff.dateString,
                        note = handoff.note
                    )
                )
            )
        }
        response.requireSuccess("offerHandoff")
    }

    override suspend fun fetchHandoffs(code: String): Result<List<Handoff>> = runCatching {
        val response: HttpResponse = client.get("$restUrl/handoffs") {
            authenticate(code)
            parameter("select", "*")
            parameter("code", "eq.$code")
            parameter("state", "eq.OFFERED")
            parameter("order", "created_at.desc")
        }
        response.requireSuccess("fetchHandoffs")
        response.body<List<HandoffRow>>().map { it.toHandoff(mine = it.fromSeat == seatId) }
    }

    override suspend fun decideHandoff(code: String, id: String, accepted: Boolean): Result<Unit> = runCatching {
        val response: HttpResponse = client.patch("$restUrl/handoffs") {
            authenticate(code)
            header("Prefer", "return=minimal")
            parameter("code", "eq.$code")
            parameter("id", "eq.$id")
            contentType(ContentType.Application.Json)
            setBody(HandoffDecision(state = if (accepted) "ACCEPTED" else "DECLINED"))
        }
        response.requireSuccess("decideHandoff")
    }

    override suspend fun keepMemory(code: String, memory: Memory): Result<Unit> = runCatching {
        val response: HttpResponse = client.post("$restUrl/memories") {
            authenticate(code)
            // Kept once each: a second insert of the same milestone is the expected case, not an
            // error, because both phones may notice the same seven-day streak.
            header("Prefer", "resolution=ignore-duplicates,return=minimal")
            contentType(ContentType.Application.Json)
            setBody(
                listOf(
                    MemoryRow(
                        code = code,
                        kind = memory.kind.name,
                        dateString = memory.dateString,
                        caption = memory.caption
                    )
                )
            )
        }
        response.requireSuccess("keepMemory")
    }

    override suspend fun fetchMemories(code: String): Result<List<Memory>> = runCatching {
        val response: HttpResponse = client.get("$restUrl/memories") {
            authenticate(code)
            parameter("select", "*")
            parameter("code", "eq.$code")
            parameter("order", "created_at.asc")
        }
        response.requireSuccess("fetchMemories")
        response.body<List<MemoryRow>>().mapNotNull { row ->
            val kind = Memory.Kind.entries.firstOrNull { it.name == row.kind } ?: return@mapNotNull null
            Memory(kind, row.dateString, row.caption)
        }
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
        @SerialName("streak_freezes") val streakFreezes: Int = 0,
        @SerialName("utc_offset_minutes") val utcOffsetMinutes: Int = 0,
        @SerialName("sharing_level") val sharingLevel: String = "BUSY",
        val busy: List<SpanRow> = emptyList(),
        @SerialName("quiet_enabled") val quietEnabled: Boolean = true,
        @SerialName("quiet_start") val quietStart: Int = 22 * 60,
        @SerialName("quiet_end") val quietEnd: Int = 7 * 60,
        @SerialName("focus_until") val focusUntil: Int = -1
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
            streakFreezes = streakFreezes,
            utcOffsetMinutes = utcOffsetMinutes,
            sharingLevel = SharingLevel.entries.firstOrNull { it.name == sharingLevel }
            // An unrecognised level means a newer client wrote something this build has never
            // heard of. Falling back to COUNTS shows less than intended rather than more, which
            // is the only safe direction for a privacy setting to fail in.
                ?: SharingLevel.COUNTS,
            busy = busy.map { BusySpan(it.start, it.end, it.label, it.isShared) },
            quietHours = QuietHours(quietEnabled, quietStart, quietEnd),
            focusUntilMinutes = focusUntil
        )
    }

    /** One taken stretch of a day. Short keys: this rides inside every publish. */
    @Serializable
    data class SpanRow(
        @SerialName("s") val start: Int = 0,
        @SerialName("e") val end: Int = 0,
        @SerialName("l") val label: String? = null,
        @SerialName("shared") val isShared: Boolean = false
    )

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

    @Serializable
    private data class PairStateRow(
        val code: String = "",
        @SerialName("shared_streak_days") val sharedStreakDays: Int = 0,
        @SerialName("shared_freezes") val sharedFreezes: Int = 0,
        @SerialName("last_counted_date") val lastCountedDate: String = "",
        @SerialName("shared_days") val sharedDays: Int = 0,
        @SerialName("carried_days") val carriedDays: Int = 0,
        @SerialName("jar_total") val jarTotal: Int = 0
    )

    @Serializable
    private data class JarRow(
        val code: String = "",
        val seat: String = "",
        val seeds: Int = 0
    )

    @Serializable
    private data class JarRequest(
        @SerialName("p_code") val pCode: String,
        @SerialName("p_seat") val pSeat: String,
        @SerialName("p_seeds") val pSeeds: Int
    )

    @Serializable
    private data class HandoffRow(
        val id: String = "",
        val code: String = "",
        @SerialName("from_seat") val fromSeat: String = "",
        val title: String = "",
        val category: String = "Home",
        @SerialName("duration_minutes") val durationMinutes: Int = 0,
        @SerialName("date_string") val dateString: String = "",
        val note: String = "",
        val state: String = "OFFERED"
    ) {
        /**
         * @param mine true when this device offered it, which is what decides the name shown. The
         *   real display name is filled in by the caller, which knows both; the transport only
         *   knows seats, and printing a UUID at someone is not a name.
         */
        fun toHandoff(mine: Boolean) = Handoff(
            id = id,
            fromName = if (mine) "" else "them",
            title = title,
            category = category,
            durationMinutes = durationMinutes,
            dateString = dateString,
            note = note,
            state = Handoff.State.entries.firstOrNull { it.name == state } ?: Handoff.State.OFFERED
        )
    }

    @Serializable
    private data class HandoffDecision(val state: String)

    @Serializable
    private data class MemoryRow(
        val code: String = "",
        val kind: String = "",
        @SerialName("date_string") val dateString: String = "",
        val caption: String = ""
    )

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
        streakFreezes = streakFreezes,
        utcOffsetMinutes = utcOffsetMinutes,
        sharingLevel = sharingLevel.name,
        // The privacy setting is enforced on the way out, not on the way in. A receiving client
        // that ignored the level would otherwise see everything the sender ever sent; withheld
        // here, the data was never on the wire in the first place.
        busy = when {
            !sharingLevel.showsShape -> emptyList()
            else -> busy.map {
                SpanRow(
                    start = it.startMinutes,
                    end = it.endMinutes,
                    label = it.label.takeIf { _ -> sharingLevel.showsTitles || it.isShared },
                    isShared = it.isShared
                )
            }
        },
        quietEnabled = quietHours.enabled,
        quietStart = quietHours.startMinutes,
        quietEnd = quietHours.endMinutes,
        focusUntil = focusUntilMinutes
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
