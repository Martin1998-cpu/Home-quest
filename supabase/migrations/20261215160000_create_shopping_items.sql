create table if not exists public.shopping_items (
  id uuid primary key default gen_random_uuid(),
  household_id uuid not null references public.households(id) on delete cascade,
  item text not null check (length(btrim(item)) between 1 and 200),
  checked boolean not null default false,
  created_by uuid references auth.users(id) on delete set null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index if not exists shopping_items_household_created_idx
  on public.shopping_items (household_id, created_at desc);
create index if not exists shopping_items_created_by_idx
  on public.shopping_items (created_by);

alter table public.shopping_items enable row level security;
grant select, insert, update, delete on public.shopping_items to authenticated;

do $$
begin
  if not exists (select 1 from pg_policies where schemaname = 'public' and tablename = 'shopping_items' and policyname = 'Household members can read shopping items') then
    create policy "Household members can read shopping items"
      on public.shopping_items for select to authenticated
      using (public.is_household_member(household_id));
  end if;
  if not exists (select 1 from pg_policies where schemaname = 'public' and tablename = 'shopping_items' and policyname = 'Household members can add shopping items') then
    create policy "Household members can add shopping items"
      on public.shopping_items for insert to authenticated
      with check (
        public.is_household_member(household_id)
        and (created_by is null or created_by = (select auth.uid()))
      );
  end if;
  if not exists (select 1 from pg_policies where schemaname = 'public' and tablename = 'shopping_items' and policyname = 'Household members can update shopping items') then
    create policy "Household members can update shopping items"
      on public.shopping_items for update to authenticated
      using (public.is_household_member(household_id))
      with check (public.is_household_member(household_id));
  end if;
  if not exists (select 1 from pg_policies where schemaname = 'public' and tablename = 'shopping_items' and policyname = 'Household members can delete shopping items') then
    create policy "Household members can delete shopping items"
      on public.shopping_items for delete to authenticated
      using (public.is_household_member(household_id));
  end if;
end $$;

do $$
begin
  if not exists (
    select 1 from pg_publication_tables
    where pubname = 'supabase_realtime'
      and schemaname = 'public'
      and tablename = 'shopping_items'
  ) then
    alter publication supabase_realtime add table public.shopping_items;
  end if;
end $$;
