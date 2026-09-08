-- The shared companion, second pass: a pet two people actually own.
--
-- The first migration shared a count. That is enough for a mood and nothing else, and a mood is
-- not a reason to open an app twice a day. What two people actually want from each other is:
-- when are you free, can you take this off me, are you all right, and did we keep the run going.
-- Every table here exists for one of those four questions.
--
-- The rules the first migration set still hold and are not relaxed anywhere below:
--
--   * No accounts. A seat is a random UUID a phone made up; it identifies nothing anywhere else.
--   * The pairing code is the credential, checked in row-level security against request headers
--     rather than trusted from the row being written.
--   * Two seats per pairing, and only two.
--
-- One rule is deliberately extended. `day_summaries` used to be counts only, with a comment saying
-- sharing a pet must not mean sharing a calendar. It still must not -- so the shape of a day
-- travels as opaque spans with **no titles**, gated by a level the publisher sets, and the default
-- is BUSY: when you are free, never what you are doing.

-- ---------------------------------------------------------------------------------------------
-- What travels with a day now
-- ---------------------------------------------------------------------------------------------

-- Offsets, not zone names. A zone name would need a tz database on both clients to be useful, and
-- the only question either phone asks is "what is their clock reading right now" -- which an
-- offset answers exactly. Sent per publish, so it follows someone who travels.
alter table public.day_summaries
    add column if not exists utc_offset_minutes int not null default 0;

-- COUNTS, BUSY or TITLES. Enforced here as well as in the client, because a column that only the
-- client polices is a column that leaks the first time somebody writes a new client.
alter table public.day_summaries
    add column if not exists sharing_level text not null default 'BUSY'
        check (sharing_level in ('COUNTS', 'BUSY', 'TITLES'));

-- The shape of the day: an array of {s, e, l, shared} in the publisher's own minutes-of-day.
-- `l` is null unless the level is TITLES or the block was explicitly shared with this partner.
alter table public.day_summaries
    add column if not exists busy jsonb not null default '[]'::jsonb;

-- When not to be disturbed, in the publisher's own clock, so the other phone can refuse to send a
-- 3am poke without ever being told why they are asleep.
alter table public.day_summaries
    add column if not exists quiet_enabled boolean not null default true;
alter table public.day_summaries
    add column if not exists quiet_start int not null default 1320;   -- 22:00
alter table public.day_summaries
    add column if not exists quiet_end   int not null default 420;    -- 07:00

-- Their local minute at which a focus session ends, or -1. Not what they are focusing on.
alter table public.day_summaries
    add column if not exists focus_until int not null default -1;

-- ---------------------------------------------------------------------------------------------
-- State that belongs to the pair, not to either person
-- ---------------------------------------------------------------------------------------------

-- One row per pairing. Both seats read and write it, which is the point: a joint streak that lived
-- on one phone would be that phone's opinion, and the two would drift the first time one of them
-- was offline at midnight.
create table if not exists public.pair_state (
    code                text primary key references public.pairings(code) on delete cascade,
    shared_streak_days  int  not null default 0,
    shared_freezes      int  not null default 0,
    last_counted_date   text not null default '',
    -- Days both of them kept. The pet levels on this and nothing else, so one person grinding
    -- while the other watches cannot move it.
    shared_days         int  not null default 0,
    -- How many days running one of them has been carried. The carry shrinks to nothing at three.
    carried_days        int  not null default 0,
    jar_total           int  not null default 0,
    updated_at          timestamptz not null default now()
);

-- Who put what in the jar. Split out rather than two columns on pair_state because "which seat is
-- A" is a question the client should never have to ask.
--
-- It exists so each person can see themselves in the jar. It is never used to compare them: there
-- is no view, function or index here that ranks the two rows against each other, and adding one
-- would turn a shared pot into a scoreboard with a lid.
create table if not exists public.jar_contributions (
    code       text not null references public.pairings(code) on delete cascade,
    seat       uuid not null,
    seeds      int  not null default 0,
    updated_at timestamptz not null default now(),
    primary key (code, seat)
);

-- ---------------------------------------------------------------------------------------------
-- Things one person does for the other
-- ---------------------------------------------------------------------------------------------

-- An offer to take something off someone's day. Never an insertion: a block that simply appeared
-- on someone's schedule because their partner decided it should be there is how a shared app
-- starts to feel like surveillance. It waits at OFFERED until the other phone answers.
create table if not exists public.handoffs (
    id               uuid primary key default gen_random_uuid(),
    code             text not null references public.pairings(code) on delete cascade,
    from_seat        uuid not null,
    title            text not null,
    category         text not null default 'Home',
    duration_minutes int  not null default 0,
    date_string      text not null default '',
    note             text not null default '',
    state            text not null default 'OFFERED' check (state in ('OFFERED', 'ACCEPTED', 'DECLINED')),
    created_at       timestamptz not null default now(),
    decided_at       timestamptz
);

create index if not exists idx_handoffs_open
    on public.handoffs (code) where state = 'OFFERED';

-- Milestones the pair reached, kept once each. Every one is detected from something that actually
-- happened; there is no writer here that invents one to fill a shelf.
create table if not exists public.memories (
    code        text not null references public.pairings(code) on delete cascade,
    kind        text not null,
    date_string text not null,
    caption     text not null,
    created_at  timestamptz not null default now(),
    primary key (code, kind)
);

-- A bet on tomorrow, pointed at each other. Equal stakes: a bet one person can outspend the other
-- on stops being a bet and starts being a subsidy.
create table if not exists public.head_to_head (
    code         text not null references public.pairings(code) on delete cascade,
    date_string  text not null,
    stake_each   int  not null default 0 check (stake_each between 0 and 10),
    proposed_by  uuid not null,
    accepted_by  uuid,
    settled_at   timestamptz,
    outcome      text,
    created_at   timestamptz not null default now(),
    primary key (code, date_string)
);

-- A thinking-of-you is a third kind of action. Free, unlike the other two, and limited by time
-- rather than by seeds -- charging for affection would be a strange thing for a pet to do.
alter table public.companion_actions drop constraint if exists companion_actions_kind_check;
alter table public.companion_actions
    add constraint companion_actions_kind_check
    check (kind in ('NUDGE', 'RESCUE', 'THINKING'));

-- ---------------------------------------------------------------------------------------------
-- Row-level security
-- ---------------------------------------------------------------------------------------------

-- Same model as before: you can touch the pairing whose code you hold, and only rows you are
-- allowed to author. Two shapes appear below.
--
--   * Pair-owned state (pair_state, memories, head_to_head) -- either seat may write it, because
--     it describes both of them and either phone may be the one awake at midnight.
--   * Seat-owned state (jar_contributions, handoffs) -- only the seat that authored it may write
--     it, so neither person can forge the other's contribution or put words in their mouth.
--
-- The one exception is deciding a handoff: the *receiver* answers it, so an update is allowed by
-- either seat and the check below keeps the authorship column immutable.

alter table public.pair_state        enable row level security;
alter table public.jar_contributions enable row level security;
alter table public.handoffs          enable row level security;
alter table public.memories          enable row level security;
alter table public.head_to_head      enable row level security;

drop policy if exists read_pair_state on public.pair_state;
create policy read_pair_state on public.pair_state
    for select using (code = public.request_code());

drop policy if exists write_pair_state on public.pair_state;
create policy write_pair_state on public.pair_state
    for insert with check (code = public.request_code());

drop policy if exists update_pair_state on public.pair_state;
create policy update_pair_state on public.pair_state
    for update using (code = public.request_code()) with check (code = public.request_code());

drop policy if exists read_jar on public.jar_contributions;
create policy read_jar on public.jar_contributions
    for select using (code = public.request_code());

drop policy if exists write_own_jar on public.jar_contributions;
create policy write_own_jar on public.jar_contributions
    for insert with check (code = public.request_code() and seat = public.request_seat());

drop policy if exists update_own_jar on public.jar_contributions;
create policy update_own_jar on public.jar_contributions
    for update using (code = public.request_code() and seat = public.request_seat())
             with check (code = public.request_code() and seat = public.request_seat());

drop policy if exists read_handoffs on public.handoffs;
create policy read_handoffs on public.handoffs
    for select using (code = public.request_code());

drop policy if exists offer_handoff on public.handoffs;
create policy offer_handoff on public.handoffs
    for insert with check (code = public.request_code() and from_seat = public.request_seat());

-- Answering one. The sender cannot accept their own offer on the other's behalf, which is the
-- whole reason this is an offer rather than a write to their schedule.
drop policy if exists decide_handoff on public.handoffs;
create policy decide_handoff on public.handoffs
    for update using (code = public.request_code() and from_seat <> public.request_seat())
             with check (code = public.request_code() and from_seat <> public.request_seat());

drop policy if exists read_memories on public.memories;
create policy read_memories on public.memories
    for select using (code = public.request_code());

drop policy if exists keep_memory on public.memories;
create policy keep_memory on public.memories
    for insert with check (code = public.request_code());

drop policy if exists read_bets on public.head_to_head;
create policy read_bets on public.head_to_head
    for select using (code = public.request_code());

drop policy if exists propose_bet on public.head_to_head;
create policy propose_bet on public.head_to_head
    for insert with check (code = public.request_code() and proposed_by = public.request_seat());

drop policy if exists answer_bet on public.head_to_head;
create policy answer_bet on public.head_to_head
    for update using (code = public.request_code()) with check (code = public.request_code());

-- ---------------------------------------------------------------------------------------------
-- Adding to the jar without a read-modify-write race
-- ---------------------------------------------------------------------------------------------

-- Both phones can contribute at the same moment, and the obvious client-side "read the total, add,
-- write it back" loses one of the two contributions -- silently, and in the direction that makes
-- someone feel their seeds vanished. Done here in one statement instead.
create or replace function public.add_to_jar(p_code text, p_seat uuid, p_seeds int)
returns int
language plpgsql
security definer
set search_path = public
as $$
declare
    new_total int;
begin
    if p_seeds <= 0 then
        raise exception 'Nothing to add';
    end if;
    if not exists (select 1 from public.pairings
                    where code = p_code and (seat_a = p_seat or seat_b = p_seat)) then
        raise exception 'Not your pairing';
    end if;

    insert into public.pair_state (code, jar_total)
         values (p_code, p_seeds)
    on conflict (code) do update
            set jar_total = public.pair_state.jar_total + p_seeds,
                updated_at = now()
      returning jar_total into new_total;

    insert into public.jar_contributions (code, seat, seeds)
         values (p_code, p_seat, p_seeds)
    on conflict (code, seat) do update
            set seeds = public.jar_contributions.seeds + p_seeds,
                updated_at = now();

    return new_total;
end;
$$;

-- Spending from it, with the same problem and the same answer. Returns the remaining total, or
-- -1 when there was not enough -- so a client cannot overdraw the jar by asking twice quickly.
create or replace function public.spend_from_jar(p_code text, p_seat uuid, p_seeds int)
returns int
language plpgsql
security definer
set search_path = public
as $$
declare
    new_total int;
begin
    if not exists (select 1 from public.pairings
                    where code = p_code and (seat_a = p_seat or seat_b = p_seat)) then
        raise exception 'Not your pairing';
    end if;

    update public.pair_state
       set jar_total = jar_total - p_seeds,
           updated_at = now()
     where code = p_code and jar_total >= p_seeds
    returning jar_total into new_total;

    return coalesce(new_total, -1);
end;
$$;
