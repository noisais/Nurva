create or replace function public.nurva_list_wallpaper_revisions(p_group uuid,p_device uuid,p_secret text)
returns table(
  revision_id uuid,
  revision bigint,
  storage_path text,
  sha256 text,
  mime_type text,
  byte_size bigint,
  image_width integer,
  image_height integer,
  title text,
  created_at timestamptz
)
language plpgsql stable security definer set search_path=''
as $$
begin
  if not public.nurva_assert_active_device(p_group,p_device,p_secret) then
    raise exception 'Device not authorized' using errcode='42501';
  end if;
  return query
    select r.id,r.revision,r.storage_path,r.sha256,r.mime_type,r.byte_size,r.image_width,r.image_height,r.title,r.created_at
    from public.nurva_wallpaper_revisions r
    where r.group_id=p_group
    order by r.revision desc;
end $$;
revoke all on function public.nurva_list_wallpaper_revisions(uuid,uuid,text) from public,anon;
grant execute on function public.nurva_list_wallpaper_revisions(uuid,uuid,text) to authenticated;
