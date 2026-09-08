# The shared companion: what a backend has to do

Designed, not built. You said Supabase, and not yet — so this is the specification, ready to
implement when you are. Nothing in the app reaches a network as a result of this document.

## Why there has to be one at all

Timely has gone to real trouble to need no account: calendars are read from the phone, geocoding is
keyless, everything is stored locally. The shared companion is the one feature that cannot obey
that rule, because two phones cannot agree about anything without something in between.

That is why `CompanionSync` exists as an interface with a local-only implementation. The pairing
flow, the joint-mood rules and every screen are already real and already tested. Adding a transport
is a new implementation of four methods and no change anywhere else.

## What actually gets shared

Deliberately almost nothing:

```kotlin
data class DaySummary(
    val displayName: String,
    val dateString: String,
    val completedCount: Int,
    val totalCount: Int,
    val overdueCount: Int,
    val progressPercent: Int,
    val updatedAtMillis: Long,
    val streakDays: Int,
    val streakFreezes: Int
)
```

Counts and a name. **No titles, no times, no locations, no notes.** Sharing a pet should not mean
sharing a calendar: your partner learns that you have three of five blocks done and nothing
overdue, not what any of them are. Whatever transport carries this should never be able to carry
more, which is why the table below has columns for exactly these fields rather than a JSON blob.

## Schema

```sql
-- A pairing is two people and a code. The code is the only identifier; there are no user accounts,
-- because adding them to get a shared hamster would be a poor trade.
create table pairings (
    code            text primary key check (code ~ '^[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{6}$'),
    created_at      timestamptz not null default now(),
    -- Two seats. A third person joining someone else's pairing is the one abuse worth designing
    -- against, since the code is short enough to guess eventually.
    seat_a          uuid,
    seat_b          uuid,
    closed_at       timestamptz
);

-- One row per person per pairing: the latest thing their phone published.
create table day_summaries (
    code            text not null references pairings(code) on delete cascade,
    seat            uuid not null,
    display_name    text not null,
    date_string     text not null,
    completed_count int  not null default 0,
    total_count     int  not null default 0,
    overdue_count   int  not null default 0,
    progress_percent int not null default 0,
    streak_days     int  not null default 0,
    streak_freezes  int  not null default 0,
    updated_at      timestamptz not null default now(),
    primary key (code, seat)
);

-- Nudges and rescues. Deleted once delivered: this is a doorbell, not an inbox.
create table companion_actions (
    id              bigserial primary key,
    code            text not null references pairings(code) on delete cascade,
    from_seat       uuid not null,
    kind            text not null check (kind in ('NUDGE', 'RESCUE')),
    message         text,
    created_at      timestamptz not null default now(),
    delivered_at    timestamptz
);
```

`seat` is a random UUID the app generates on first pair and keeps locally. It is not a user
account and identifies nothing outside this pairing — which is the point: two people can share a
companion without either of them having signed up for anything.

### Row-level security

The whole security model is "you can only see the pairing whose code you hold", so:

```sql
alter table pairings         enable row level security;
alter table day_summaries    enable row level security;
alter table companion_actions enable row level security;

-- The anon key plus a code is the credential. The code is passed as a request header and checked
-- here rather than trusted from the row, so a client cannot read someone else's pairing by asking.
create policy read_own_pairing on day_summaries for select
    using (code = current_setting('request.headers', true)::json->>'x-pairing-code');

create policy write_own_seat on day_summaries for insert with check (
    code = current_setting('request.headers', true)::json->>'x-pairing-code'
    and seat::text = current_setting('request.headers', true)::json->>'x-seat-id'
);
```

The seat check on writes is what stops one half of a pair publishing a day on the other's behalf —
worth having, because "your partner had a terrible day" is exactly the thing someone would forge
to make a shared streak look worse.

### Claiming a seat

Pairing has one race worth naming: both people opening the code at the same moment. Handled in the
database rather than the client, so it cannot be lost:

```sql
create or replace function claim_seat(p_code text, p_seat uuid)
returns text language plpgsql security definer as $$
begin
    update pairings
       set seat_a = coalesce(seat_a, p_seat),
           seat_b = case when seat_a is not null and seat_a <> p_seat
                         then coalesce(seat_b, p_seat) else seat_b end
     where code = p_code and closed_at is null;

    if not found then return 'NO_SUCH_PAIRING'; end if;
    if (select seat_a = p_seat or seat_b = p_seat from pairings where code = p_code) then
        return 'OK';
    end if;
    return 'FULL';  -- both seats taken by other people
end $$;
```

## The client side

One new implementation, replacing `LocalCompanionSync`:

```kotlin
class SupabaseCompanionSync(
    private val projectUrl: String,
    private val anonKey: String,
    private val seatId: String,
    private val http: HttpClient
) : CompanionSync {

    override val canReachPartner = true

    override suspend fun publish(code: String, summary: DaySummary): Result<Unit>
    override suspend fun fetchPartner(code: String, myName: String): Result<DaySummary?>
    override suspend fun pair(code: String, myName: String): Result<String?>
    override suspend fun unpair(code: String): Result<Unit>
    override suspend fun send(code: String, action: CompanionAction, fromName: String): Result<Unit>
}
```

It belongs in `shared/src/commonMain` so both apps use the same one. Ktor is the HTTP client that
works on Android and iOS; the Supabase Kotlin SDK is Android-only at the time of writing, so the
REST endpoints are the safer target.

Three behaviours worth writing down because they are easy to get wrong:

1. **A failure to reach the partner is not an absent partner.** `fetchPartner` returning a failure
   must not be rendered as "they haven't checked in" — that is a claim about someone's behaviour
   based on a dead network. `SharedCompanion` already distinguishes these; the transport must not
   collapse them.
2. **A nudge that did not arrive does not cost a seed.** `send` returning a failure means the
   caller keeps the seeds. The local implementation already fails honestly for this reason.
3. **Publishing is safe to repeat.** It is an upsert on `(code, seat)`, so a retry after a timeout
   cannot produce two days.

## What to do when you are ready

1. Create the project, run the SQL above.
2. Put the URL and anon key in `local.properties` (already git-ignored) and read them through the
   existing secrets plugin — they should not be in the repository, even though an anon key with
   this RLS is not much of a secret.
3. Implement `SupabaseCompanionSync` in `commonMain` against the existing interface.
4. Swap the binding: `LocalCompanionSync` becomes `SupabaseCompanionSync` in one place on each
   platform. Nothing else changes, which is the entire reason the interface was written first.

## What this does not do

No presence, no chat, no shared calendar, no photos. Every one of those has been considered and
rejected for the same reason: the value of this feature is that someone else can see you are
drifting, and everything above adds surface without adding that.
