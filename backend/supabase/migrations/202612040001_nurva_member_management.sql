-- Member Management 1.0
-- Prevent self-removal and preserve the existing role hierarchy.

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
  r text;
  tr text;
  n integer;
begin
  if not public.nurva_assert_active_device(
    p_group,
    p_requester,
    p_secret
  ) then
    raise exception 'Requester device not authorized'
      using errcode='42501';
  end if;

  if p_user is null then
    raise exception 'Target member is required'
      using errcode='22023';
  end if;

  if p_user = auth.uid() then
    raise exception 'You cannot remove yourself from the group'
      using errcode='42501';
  end if;

  select role into r
  from public.nurva_group_members
  where group_id=p_group
    and user_id=auth.uid()
    and removed_at is null;

  select role into tr
  from public.nurva_group_members
  where group_id=p_group
    and user_id=p_user
    and removed_at is null;

  if coalesce(r,'') not in ('owner','admin') then
    raise exception 'Not permitted'
      using errcode='42501';
  end if;

  if tr is null then
    return false;
  end if;

  if tr='owner' then
    raise exception 'Transfer ownership before removing owner'
      using errcode='42501';
  end if;

  if r='admin' and tr in ('owner','admin') then
    raise exception 'Admin cannot remove owner or admin'
      using errcode='42501';
  end if;

  update public.nurva_group_members
  set removed_at=now()
  where group_id=p_group
    and user_id=p_user
    and removed_at is null;

  get diagnostics n=row_count;

  update public.nurva_devices
  set revoked_at=now()
  where group_id=p_group
    and user_id=p_user
    and revoked_at is null;

  return n=1;
end
$$;

revoke all on function
  public.nurva_remove_member(uuid,uuid,uuid,text)
  from public,anon;

grant execute on function
  public.nurva_remove_member(uuid,uuid,uuid,text)
  to authenticated;
