create or replace function public.nurva_prepare_account_deletion()
returns boolean
language plpgsql
security definer
set search_path=''
as $$
declare
  user_id uuid:=auth.uid();
begin
  if user_id is null then
    raise exception 'Sign in before deleting your account' using errcode='42501';
  end if;
  perform 1 from public.nurva_groups where owner_user_id=user_id for update;
  if found then
    raise exception 'Transfer ownership or delete your groups before deleting your account' using errcode='23503';
  end if;

  update public.nurva_wallpaper_revisions r
  set created_by=g.owner_user_id
  from public.nurva_groups g
  where r.group_id=g.id and r.created_by=user_id;
  update public.nurva_themes t
  set created_by=g.owner_user_id
  from public.nurva_groups g
  where t.group_id=g.id and t.created_by=user_id;
  update public.nurva_invites i
  set created_by=g.owner_user_id
  from public.nurva_groups g
  where i.group_id=g.id and i.created_by=user_id;
  return true;
end
$$;

revoke all on function public.nurva_prepare_account_deletion() from public,anon;
grant execute on function public.nurva_prepare_account_deletion() to authenticated;
