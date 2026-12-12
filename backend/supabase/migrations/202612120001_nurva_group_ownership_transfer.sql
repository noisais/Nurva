create or replace function public.nurva_transfer_group_ownership(
  p_group uuid,
  p_new_owner uuid,
  p_device uuid,
  p_secret text
)
returns boolean
language plpgsql
security definer
set search_path=''
as $$
declare
  current_owner uuid;
  target_role text;
begin
  if auth.uid() is null or not public.nurva_assert_active_device(p_group,p_device,p_secret) then
    raise exception 'Requester device not authorized' using errcode='42501';
  end if;

  select owner_user_id into current_owner
  from public.nurva_groups
  where id=p_group
  for update;
  if current_owner is null then
    raise exception 'Group not found' using errcode='22023';
  end if;
  if current_owner<>auth.uid() then
    raise exception 'Only the current owner can transfer ownership' using errcode='42501';
  end if;
  if p_new_owner is null or p_new_owner=auth.uid() then
    raise exception 'Choose another active group member' using errcode='22023';
  end if;

  select role into target_role
  from public.nurva_group_members
  where group_id=p_group and user_id=p_new_owner and removed_at is null
  for update;
  if target_role is null then
    raise exception 'New owner must be an active group member' using errcode='22023';
  end if;

  update public.nurva_group_members
  set role='admin'
  where group_id=p_group and user_id=auth.uid() and removed_at is null;
  update public.nurva_group_members
  set role='owner'
  where group_id=p_group and user_id=p_new_owner and removed_at is null;
  update public.nurva_groups
  set owner_user_id=p_new_owner, updated_at=now()
  where id=p_group;

  return true;
end
$$;

revoke all on function public.nurva_transfer_group_ownership(uuid,uuid,uuid,text) from public,anon;
grant execute on function public.nurva_transfer_group_ownership(uuid,uuid,uuid,text) to authenticated;

create or replace function public.nurva_remove_member(
  p_group uuid,
  p_user uuid,
  p_requester uuid,
  p_secret text
)
returns boolean
language plpgsql
security definer
set search_path=''
as $$
declare
  requester_role text;
  target_role text;
  affected integer;
begin
  if not public.nurva_assert_active_device(p_group,p_requester,p_secret) then
    raise exception 'Requester device not authorized' using errcode='42501';
  end if;
  if p_user is null then
    raise exception 'Target member is required' using errcode='22023';
  end if;
  if p_user=auth.uid() then
    raise exception 'You cannot remove yourself from the group' using errcode='42501';
  end if;

  select role into requester_role
  from public.nurva_group_members
  where group_id=p_group and user_id=auth.uid() and removed_at is null
  for update;
  select role into target_role
  from public.nurva_group_members
  where group_id=p_group and user_id=p_user and removed_at is null
  for update;

  if coalesce(requester_role,'') not in ('owner','admin') then
    raise exception 'Not permitted' using errcode='42501';
  end if;
  if target_role is null then
    return false;
  end if;
  if target_role='owner' then
    raise exception 'Transfer ownership before removing owner' using errcode='42501';
  end if;
  if requester_role='admin' and target_role='admin' then
    raise exception 'Admin cannot remove another admin' using errcode='42501';
  end if;

  update public.nurva_group_members
  set removed_at=now()
  where group_id=p_group and user_id=p_user and removed_at is null;
  get diagnostics affected=row_count;
  update public.nurva_devices
  set revoked_at=now()
  where group_id=p_group and user_id=p_user and revoked_at is null;
  return affected=1;
end
$$;

revoke all on function public.nurva_remove_member(uuid,uuid,uuid,text) from public,anon;
grant execute on function public.nurva_remove_member(uuid,uuid,uuid,text) to authenticated;
