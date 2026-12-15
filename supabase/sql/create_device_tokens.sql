-- Run this once in the Supabase SQL Editor for the Home Quest project.
create table if not exists public.device_tokens (
    token text primary key,
    user_id uuid not null references auth.users(id) on delete cascade,
    household_id uuid not null references public.households(id) on delete cascade,
    platform text not null default 'android',
    updated_at timestamptz not null default now()
);

create index if not exists device_tokens_household_id_idx
    on public.device_tokens (household_id);

alter table public.device_tokens enable row level security;

drop policy if exists "Members can register their own household device tokens" on public.device_tokens;
create policy "Members can register their own household device tokens"
on public.device_tokens
for insert to authenticated
with check (
    user_id = (select auth.uid())
    and exists (
        select 1
        from public.household_members hm
        where hm.household_id = device_tokens.household_id
          and hm.user_id = (select auth.uid())
    )
);

drop policy if exists "Members can view their own device tokens" on public.device_tokens;
create policy "Members can view their own device tokens"
on public.device_tokens
for select to authenticated
using (user_id = (select auth.uid()));

drop policy if exists "Members can update their own household device tokens" on public.device_tokens;
create policy "Members can update their own household device tokens"
on public.device_tokens
for update to authenticated
using (user_id = (select auth.uid()))
with check (
    user_id = (select auth.uid())
    and exists (
        select 1
        from public.household_members hm
        where hm.household_id = device_tokens.household_id
          and hm.user_id = (select auth.uid())
    )
);

drop policy if exists "Members can delete their own device tokens" on public.device_tokens;
create policy "Members can delete their own device tokens"
on public.device_tokens
for delete to authenticated
using (user_id = (select auth.uid()));

grant usage on schema public to authenticated;
grant select, insert, update, delete on public.device_tokens to authenticated;
