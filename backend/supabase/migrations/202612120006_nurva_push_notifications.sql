create table if not exists public.nurva_push_devices (
  user_id uuid not null references auth.users(id) on delete cascade,
  device_id uuid not null references public.nurva_devices(id) on delete cascade,
  provider text not null check (provider in ('fcm','apns','other')),
  token text not null,
  enabled boolean not null default true,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  primary key (device_id,provider)
);
create index if not exists nurva_push_devices_user_idx on public.nurva_push_devices(user_id);
alter table public.nurva_push_devices enable row level security;
revoke all on public.nurva_push_devices from anon,authenticated;
grant select,insert,update,delete on public.nurva_push_devices to service_role;

create or replace function public.nurva_register_push_device(p_device uuid,p_secret text,p_provider text,p_token text)
returns boolean language plpgsql security definer set search_path=''
as $$
declare u uuid:=auth.uid();
begin
  if u is null then raise exception 'Authentication required' using errcode='28000'; end if;
  if p_provider is null or p_provider not in ('fcm','apns','other') then
    raise exception 'Invalid push provider' using errcode='22023';
  end if;
  if p_token is null or char_length(trim(p_token))<20 then
    raise exception 'Invalid push token' using errcode='22023';
  end if;
  if not exists (
    select 1 from public.nurva_devices d
    where d.id=p_device and d.user_id=u and d.revoked_at is null
      and d.secret_hash=encode(extensions.digest(convert_to(p_secret,'UTF8'),'sha256'),'hex')
  ) then raise exception 'Device not authorized' using errcode='42501'; end if;
  insert into public.nurva_push_devices(user_id,device_id,provider,token,enabled,updated_at)
    values(u,p_device,p_provider,trim(p_token),true,now())
    on conflict (device_id,provider) do update set
      user_id=excluded.user_id,token=excluded.token,enabled=true,updated_at=now();
  return true;
end $$;
revoke all on function public.nurva_register_push_device(uuid,text,text,text) from public,anon;
grant execute on function public.nurva_register_push_device(uuid,text,text,text) to authenticated;

create or replace function public.nurva_unregister_push_device(p_device uuid,p_secret text,p_provider text)
returns boolean language plpgsql security definer set search_path=''
as $$
declare u uuid:=auth.uid(); n integer;
begin
  if u is null then raise exception 'Authentication required' using errcode='28000'; end if;
  if not exists (
    select 1 from public.nurva_devices d
    where d.id=p_device and d.user_id=u and d.revoked_at is null
      and d.secret_hash=encode(extensions.digest(convert_to(p_secret,'UTF8'),'sha256'),'hex')
  ) then raise exception 'Device not authorized' using errcode='42501'; end if;
  update public.nurva_push_devices set enabled=false,updated_at=now()
    where device_id=p_device and provider=p_provider;
  get diagnostics n=row_count;
  return n=1;
end $$;
revoke all on function public.nurva_unregister_push_device(uuid,text,text) from public,anon;
grant execute on function public.nurva_unregister_push_device(uuid,text,text) to authenticated;
