alter table public.nurva_groups
  add column if not exists deletion_started_at timestamptz;

alter table public.nurva_theme_items
  drop constraint if exists nurva_theme_items_wallpaper_revision_id_fkey;
alter table public.nurva_theme_items
  add constraint nurva_theme_items_wallpaper_revision_id_fkey
  foreign key (wallpaper_revision_id) references public.nurva_wallpaper_revisions(id) on delete cascade;

create or replace function public.nurva_assert_active_device(p_group uuid,p_device uuid,p_secret text)
returns boolean
language sql
stable
security definer
set search_path=''
as $$
  select auth.uid() is not null and p_secret is not null and exists (
    select 1
    from public.nurva_devices d
    join public.nurva_group_members m on m.group_id=d.group_id and m.user_id=d.user_id
    join public.nurva_groups g on g.id=d.group_id
    where d.id=p_device and d.group_id=p_group and d.user_id=auth.uid()
      and d.revoked_at is null and m.removed_at is null and g.deletion_started_at is null
      and d.secret_hash=encode(extensions.digest(convert_to(p_secret,'UTF8'),'sha256'),'hex')
  );
$$;
revoke all on function public.nurva_assert_active_device(uuid,uuid,text) from public,anon,authenticated;

create or replace function public.nurva_begin_group_deletion(
  p_group uuid,
  p_device uuid,
  p_secret text
)
returns text[]
language plpgsql
security definer
set search_path=''
as $$
declare
  group_owner uuid;
  object_paths text[];
begin
  if auth.uid() is null or p_secret is null then
    raise exception 'Requester device not authorized' using errcode='42501';
  end if;

  select owner_user_id into group_owner
  from public.nurva_groups
  where id=p_group
  for update;
  if group_owner is null then
    raise exception 'Group not found' using errcode='22023';
  end if;
  if group_owner<>auth.uid() then
    raise exception 'Only the group owner can delete this group' using errcode='42501';
  end if;
  if not exists (
    select 1 from public.nurva_devices d
    join public.nurva_group_members m on m.group_id=d.group_id and m.user_id=d.user_id
    where d.id=p_device and d.group_id=p_group and d.user_id=auth.uid()
      and d.revoked_at is null and m.removed_at is null and m.role='owner'
      and d.secret_hash=encode(extensions.digest(convert_to(p_secret,'UTF8'),'sha256'),'hex')
  ) then
    raise exception 'Requester device not authorized' using errcode='42501';
  end if;

  update public.nurva_groups
  set deletion_started_at=coalesce(deletion_started_at,now())
  where id=p_group;

  select coalesce(array_agg(o.name order by o.name),array[]::text[])
  into object_paths
  from storage.objects o
  where o.bucket_id='nurva-wallpapers'
    and left(o.name,char_length(p_group::text)+1)=p_group::text||'/';
  return object_paths;
end
$$;

revoke all on function public.nurva_begin_group_deletion(uuid,uuid,text) from public,anon;
grant execute on function public.nurva_begin_group_deletion(uuid,uuid,text) to authenticated;

create or replace function public.nurva_reject_group_mutation_during_deletion()
returns trigger
language plpgsql
security definer
set search_path=''
as $$
declare
  deletion_started timestamptz;
begin
  select deletion_started_at into deletion_started
  from public.nurva_groups
  where id=new.group_id
  for share;
  if deletion_started is not null then
    raise exception 'Group deletion is in progress' using errcode='55000';
  end if;
  return new;
end
$$;
revoke all on function public.nurva_reject_group_mutation_during_deletion() from public,anon,authenticated;

drop trigger if exists nurva_pending_uploads_block_during_deletion on public.nurva_pending_uploads;
create trigger nurva_pending_uploads_block_during_deletion
before insert or update on public.nurva_pending_uploads
for each row execute function public.nurva_reject_group_mutation_during_deletion();

drop trigger if exists nurva_wallpaper_revisions_block_during_deletion on public.nurva_wallpaper_revisions;
create trigger nurva_wallpaper_revisions_block_during_deletion
before insert or update on public.nurva_wallpaper_revisions
for each row execute function public.nurva_reject_group_mutation_during_deletion();

create or replace function public.nurva_finalize_group_deletion(p_group uuid)
returns boolean
language plpgsql
security definer
set search_path=''
as $$
declare
  affected integer;
begin
  delete from public.nurva_groups
  where id=p_group and deletion_started_at is not null;
  get diagnostics affected=row_count;
  return affected=1;
end
$$;

revoke all on function public.nurva_finalize_group_deletion(uuid) from public,anon,authenticated;
grant execute on function public.nurva_finalize_group_deletion(uuid) to service_role;
