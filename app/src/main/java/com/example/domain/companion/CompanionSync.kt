package com.example.domain.companion

/**
 * The seam where a shared Timmy meets the network.
 *
 * Timely is offline-first with no accounts, and two phones cannot share anything without something
 * in between — so this is the one place that rule would have to bend. Rather than bend it now, the
 * whole feature is built against this interface, and the only implementation today is
 * [LocalCompanionSync], which keeps everything on the device.
 *
 * That means the pairing flow, the joint-mood rules and the UI are all real and settled. Adding a
 * transport later is a new implementation of these four methods and nothing else — no change to
 * the domain, the storage, or any screen.
 */
interface CompanionSync {

    /** Whether this implementation can actually reach another person's phone. */
    val canReachPartner: Boolean

    /**
     * Publishes my day so a paired partner can see it.
     *
     * Succeeds locally even with no transport: the snapshot is still worth keeping, because it is
     * what a future sync would send, and it is what the widget and the joint view read.
     */
    suspend fun publish(code: String, summary: DaySummary): Result<Unit>

    /**
     * The partner's most recent day, or null when they have not published one.
     *
     * A failure here is a transport failure, not an absent partner: the two are different, and
     * showing "they haven't checked in" for what is actually a dead network would be a lie about
     * someone else's behaviour.
     */
    suspend fun fetchPartner(code: String, myName: String): Result<DaySummary?>

    /** Claims a pairing code. Returns the partner's name once both sides hold the same code. */
    suspend fun pair(code: String, myName: String): Result<String?>

    suspend fun unpair(code: String): Result<Unit>
}

/**
 * The on-device implementation: everything is stored locally and nothing leaves the phone.
 *
 * [canReachPartner] is false, which the UI uses to say so plainly rather than leaving someone
 * waiting for a partner who can never arrive. Publishing still records the snapshot, so the moment
 * a real transport is dropped in, there is already a day to send.
 */
class LocalCompanionSync(
    private val store: CompanionStore
) : CompanionSync {

    override val canReachPartner: Boolean = false

    override suspend fun publish(code: String, summary: DaySummary): Result<Unit> =
        runCatching { store.saveMySummary(code, summary) }

    override suspend fun fetchPartner(code: String, myName: String): Result<DaySummary?> =
        runCatching { store.readPartnerSummary(code) }

    override suspend fun pair(code: String, myName: String): Result<String?> =
        runCatching {
            store.savePairing(code, myName)
            store.readPartnerName(code)
        }

    override suspend fun unpair(code: String): Result<Unit> = runCatching { store.clearPairing(code) }
}

/** Where a [LocalCompanionSync] keeps what it knows. Implemented over Room by the repository. */
interface CompanionStore {
    suspend fun saveMySummary(code: String, summary: DaySummary)
    suspend fun readPartnerSummary(code: String): DaySummary?
    suspend fun savePairing(code: String, myName: String)
    suspend fun readPartnerName(code: String): String?
    suspend fun clearPairing(code: String)
}

/**
 * Makes a pairing code that is easy to read aloud.
 *
 * Deliberately excludes characters that are the same shape as another when handwritten or spoken
 * — no O against 0, no I against 1 — because the entire flow is one person reading six characters
 * to another.
 */
object PairingCode {

    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    const val LENGTH = 6

    fun generate(random: kotlin.random.Random = kotlin.random.Random.Default): String =
        (1..LENGTH).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("")

    /** Normalises what someone typed: case and spacing should never be the reason pairing fails. */
    fun normalise(raw: String): String =
        raw.uppercase().filter { it in ALPHABET }.take(LENGTH)

    fun isValid(raw: String): Boolean = normalise(raw).length == LENGTH
}
