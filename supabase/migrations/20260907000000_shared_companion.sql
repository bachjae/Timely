-- The shared companion.
--
-- Timely has gone to real trouble to need no account: calendars are read from the phone,
-- geocoding is keyless, everything else is on the device. This is the one feature that cannot
-- obey that rule, because two phones cannot agree about anything without something in between.
--
-- So the design goal is to bend the rule as little as possible. There are no user accounts here.
-- A pairing is a six-character code two people read to each other, and a "seat" is a random UUID
-- each phone generates and keeps locally. Neither identifies a person anywhere outside this table.

create extension if not exists "pgcrypto";

-- ---------------------------------------------------------------------------------------------
-- Pairings
-- ---------------------------------------------------------------------------------------------

create table if not exists public.pairings (
    -- The alphabet excludes characters that look or sound like another when read aloud -- no O
    -- against 0, no I against 1 -- because the entire flow is one person reading six characters
    -- to another.
    code        text primary key check (code ~ '^[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{6}$'),
    created_at  timestamptz not null default now(),
    -- Two seats, and only two. The code is short enough to guess eventually, and a third person
    -- silently joining someone else's pairing is the one abuse worth designing against.
    seat_a      uuid,
    seat_b      uuid,
    closed_at   timestamptz
);

-- ---------------------------------------------------------------------------------------------
-- What actually gets shared
-- ---------------------------------------------------------------------------------------------

-- Counts and a name. No titles, no times, no locations, no notes.
--
-- Sharing a pet should not mean sharing a calendar: a partner learns that you have three of five
-- blocks done and nothing overdue, not what any of them are. The columns are spelled out rather
-- than stored as a JSON blob precisely so this stays true -- a blob would carry whatever a future
-- careless change put in it.
create table if not exists public.day_summaries (
    code             text not null references public.pairings(code) on delete cascade,
    seat             uuid not null,
    display_name     text not null,
    date_string      text not null,
    completed_count  int  not null default 0,
    total_count      int  not null default 0,
    overdue_count    int  not null default 0,
    progress_percent int  not null default 0 check (progress_percent between 0 and 100),
    streak_days      int  not null default 0,
    streak_freezes   int  not null default 0,
    updated_at       timestamptz not null default now(),
    primary key (code, seat)
);

-- A nudge or a rescue. Deleted once delivered: this is a doorbell, not an inbox.
create table if not exists public.companion_actions (
    id           bigserial primary key,
    code         text not null references public.pairings(code) on delete cascade,
    from_seat    uuid not null,
    kind         text not null check (kind in ('NUDGE', 'RESCUE')),
    message      text,
    created_at   timestamptz not null default now(),
    delivered_at timestamptz
);

create index if not exists idx_actions_undelivered
    on public.companion_actions (code) where delivered_at is null;

-- ---------------------------------------------------------------------------------------------
-- Claiming a seat
-- ---------------------------------------------------------------------------------------------

-- Pairing has one race worth naming: both people opening the code at the same moment. It is
-- settled in the database rather than the client, so it cannot be lost to a lost round trip.
create or replace function public.claim_seat(p_code text, p_seat uuid)
returns text
language plpgsql
security definer
set search_path = public
as $$
begin
    update public.pairings
       set seat_a = coalesce(seat_a, p_seat),
           seat_b = case
                      when seat_a is not null and seat_a <> p_seat then coalesce(seat_b, p_seat)
                      else seat_b
                    end
     where code = p_code and closed_at is null;

    if not found then
        return 'NO_SUCH_PAIRING';
    end if;

    if exists (select 1 from public.pairings
                where code = p_code and (seat_a = p_seat or seat_b = p_seat)) then
        return 'OK';
    end if;

    return 'FULL';
end;
$$;

-- Creating a pairing is also a function, so the code can be generated and checked for collision
-- in one place rather than by each client guessing and retrying.
create or replace function public.create_pairing(p_seat uuid)
returns text
language plpgsql
security definer
set search_path = public
as $$
declare
    alphabet text := 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
    candidate text;
    attempt int := 0;
begin
    loop
        attempt := attempt + 1;
        candidate := '';
        for _ in 1..6 loop
            candidate := candidate || substr(alphabet, 1 + floor(random() * length(alphabet))::int, 1);
        end loop;

        begin
            insert into public.pairings (code, seat_a) values (candidate, p_seat);
            return candidate;
        exception when unique_violation then
            -- 32^6 is about a billion, so this effectively never fires; the guard is here because
            -- "effectively never" and "never" are different and one of them loops forever.
            if attempt >= 10 then
                raise exception 'Could not allocate a pairing code';
            end if;
        end;
    end loop;
end;
$$;

-- ---------------------------------------------------------------------------------------------
-- Row-level security
-- ---------------------------------------------------------------------------------------------

-- The whole model is "you can see the pairing whose code you hold". The code and the seat are
-- passed as request headers and checked here rather than trusted from the row being written --
-- otherwise one half of a pair could publish a day on the other's behalf, and "your partner had a
-- terrible day" is exactly the thing someone would forge to make a shared streak look worse.

alter table public.pairings          enable row level security;
alter table public.day_summaries     enable row level security;
alter table public.companion_actions enable row level security;

create or replace function public.request_code() returns text
language sql stable as $$
    select nullif(current_setting('request.headers', true)::json ->> 'x-pairing-code', '')
$$;

create or replace function public.request_seat() returns uuid
language sql stable as $$
    select nullif(current_setting('request.headers', true)::json ->> 'x-seat-id', '')::uuid
$$;

drop policy if exists read_own_pairing on public.pairings;
create policy read_own_pairing on public.pairings
    for select using (code = public.request_code());

drop policy if exists read_pair_summaries on public.day_summaries;
create policy read_pair_summaries on public.day_summaries
    for select using (code = public.request_code());

drop policy if exists write_own_summary on public.day_summaries;
create policy write_own_summary on public.day_summaries
    for insert with check (code = public.request_code() and seat = public.request_seat());

drop policy if exists update_own_summary on public.day_summaries;
create policy update_own_summary on public.day_summaries
    for update using (code = public.request_code() and seat = public.request_seat())
             with check (code = public.request_code() and seat = public.request_seat());

drop policy if exists read_pair_actions on public.companion_actions;
create policy read_pair_actions on public.companion_actions
    for select using (code = public.request_code());

drop policy if exists send_own_actions on public.companion_actions;
create policy send_own_actions on public.companion_actions
    for insert with check (code = public.request_code() and from_seat = public.request_seat());

-- Marking an action delivered is the only update anyone needs, and either seat may do it.
drop policy if exists mark_delivered on public.companion_actions;
create policy mark_delivered on public.companion_actions
    for update using (code = public.request_code()) with check (code = public.request_code());

-- ---------------------------------------------------------------------------------------------
-- Housekeeping
-- ---------------------------------------------------------------------------------------------

-- Nothing here is worth keeping once a pairing goes quiet. Run from a scheduled job, or not at
-- all -- the table is tiny either way, and this is a companion, not a system of record.
create or replace function public.forget_stale_pairings(older_than interval default interval '90 days')
returns int
language sql
security definer
set search_path = public
as $$
    with gone as (
        delete from public.pairings
         where code in (
             select p.code from public.pairings p
              left join public.day_summaries s on s.code = p.code
             group by p.code
            having coalesce(max(s.updated_at), p.created_at) < now() - older_than
         )
        returning 1
    )
    select count(*)::int from gone;
$$;
