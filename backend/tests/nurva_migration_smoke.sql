DO $test$
<<smoke>>
DECLARE
  owner_id uuid := '10000000-0000-4000-8000-000000000001';
  member_id uuid := '10000000-0000-4000-8000-000000000002';
  new_owner_id uuid := '10000000-0000-4000-8000-000000000003';
  owner_device uuid := '20000000-0000-4000-8000-000000000001';
  member_device uuid := '20000000-0000-4000-8000-000000000002';
  new_owner_device uuid := '20000000-0000-4000-8000-000000000003';
  asset_id uuid := '30000000-0000-4000-8000-000000000001';
  mosaic_asset_id uuid := '30000000-0000-4000-8000-000000000002';
  group_id uuid;
  token text;
  revoked_token text;
  invite_to_revoke uuid;
  published jsonb;
  mosaic_published jsonb;
  revision_id uuid;
  theme_id uuid;
  schedule_id uuid;
  sync_state jsonb;
  schedule_next timestamptz;
  schedule_runs integer;
  deletion_paths text[];
  denied boolean := false;
BEGIN
  INSERT INTO auth.users(id) VALUES(owner_id),(member_id),(new_owner_id);
  PERFORM set_config('request.jwt.claim.sub',owner_id::text,false);
  group_id := public.nurva_create_group('SQL smoke test',owner_device,repeat('a',64),'Owner phone');
  IF NOT public.nurva_register_push_device(owner_device,repeat('a',64),'fcm',repeat('f',64)) THEN
    RAISE EXCEPTION 'Push device registration failed';
  END IF;
  IF NOT public.nurva_unregister_push_device(owner_device,repeat('a',64),'fcm') THEN
    RAISE EXCEPTION 'Push device unregistration failed';
  END IF;
  IF EXISTS(SELECT 1 FROM public.nurva_push_devices p WHERE p.device_id=owner_device AND p.enabled) THEN
    RAISE EXCEPTION 'Push device remained enabled after unregister';
  END IF;
  denied:=false;
  PERFORM set_config('request.jwt.claim.sub',member_id::text,false);
  BEGIN
    PERFORM public.nurva_register_push_device(owner_device,repeat('c',64),'fcm',repeat('g',64));
  EXCEPTION WHEN insufficient_privilege THEN denied:=true;
  END;
  IF NOT denied THEN RAISE EXCEPTION 'Another account registered a push token for an owner device'; END IF;
  PERFORM set_config('request.jwt.claim.sub',owner_id::text,false);

  INSERT INTO storage.objects(bucket_id,name) VALUES('nurva-wallpapers',group_id::text||'/'||asset_id::text);
  INSERT INTO public.nurva_pending_uploads(asset_id,group_id,user_id,device_id,storage_path,expires_at)
    VALUES(asset_id,group_id,owner_id,owner_device,group_id::text||'/'||asset_id::text,now()+interval '2 hours');
  published := public.nurva_publish_wallpaper_revision(group_id,owner_device,owner_id,asset_id,repeat('b',64),'image/png',24,4,4,'Test image');
  IF (published->>'revision')::bigint<>1 THEN RAISE EXCEPTION 'Revision should start at 1'; END IF;
  revision_id := (published->>'revisionId')::uuid;

  SELECT invite_token INTO token FROM public.nurva_create_invite(group_id,owner_device,repeat('a',64),'editor',now()+interval '1 hour',1);
  IF token IS NULL OR length(token)<32 THEN RAISE EXCEPTION 'Invite token not generated'; END IF;
  IF EXISTS(SELECT 1 FROM public.nurva_invites WHERE token_hash=token) THEN RAISE EXCEPTION 'Raw invite token stored'; END IF;
  IF (SELECT count(*) FROM public.nurva_list_invites(group_id,owner_device,repeat('a',64)))<>1 THEN
    RAISE EXCEPTION 'Owner could not list active invitations';
  END IF;
  SELECT invite_id,invite_token INTO invite_to_revoke,revoked_token
    FROM public.nurva_create_invite(group_id,owner_device,repeat('a',64),'viewer',now()+interval '1 hour',1);
  IF NOT public.nurva_revoke_invite(group_id,invite_to_revoke,owner_device,repeat('a',64)) THEN
    RAISE EXCEPTION 'Owner could not revoke an invitation';
  END IF;
  BEGIN
    PERFORM * FROM public.nurva_join_with_invite(revoked_token,member_device,repeat('c',64),'Revoked phone','lock','manual');
    RAISE EXCEPTION 'A revoked invitation was accepted';
  EXCEPTION WHEN invalid_parameter_value THEN NULL;
  END;

  PERFORM set_config('request.jwt.claim.sub',member_id::text,false);
  PERFORM * FROM public.nurva_join_with_invite(token,member_device,repeat('c',64),'Member phone','both','manual');
  IF NOT public.nurva_update_device_preferences(group_id,member_device,repeat('c',64),'both','manual') THEN RAISE EXCEPTION 'Device preference update failed'; END IF;
  IF NOT public.nurva_mark_revision_applied(group_id,member_device,repeat('c',64),1) THEN RAISE EXCEPTION 'Applied-revision acknowledgement failed'; END IF;
  IF NOT EXISTS(SELECT 1 FROM public.nurva_devices WHERE id=member_device AND last_applied_revision=1) THEN RAISE EXCEPTION 'Device applied revision was not persisted'; END IF;
  IF (SELECT count(*) FROM public.nurva_list_wallpaper_revisions(group_id,member_device,repeat('c',64)))<>1 THEN
    RAISE EXCEPTION 'Remote wallpaper history did not include the published revision';
  END IF;

  PERFORM set_config('request.jwt.claim.sub',owner_id::text,false);
  INSERT INTO storage.objects(bucket_id,name) VALUES('nurva-wallpapers',group_id::text||'/'||mosaic_asset_id::text);
  INSERT INTO public.nurva_pending_uploads(asset_id,group_id,user_id,device_id,storage_path,expires_at)
    VALUES(mosaic_asset_id,group_id,owner_id,owner_device,group_id::text||'/'||mosaic_asset_id::text,now()+interval '2 hours');
  mosaic_published := public.nurva_publish_wallpaper_revision_mosaic(
    group_id,owner_device,owner_id,mosaic_asset_id,repeat('d',64),'image/png',24,8,4,'Panorama test',
    jsonb_build_array(
      jsonb_build_object('deviceId',owner_device::text,'tileIndex',0,'rowIndex',0,'columnIndex',0,
        'cropLeft',0.275,'cropTop',0,'cropRight',0.5,'cropBottom',1,'outputWidth',1080,'outputHeight',2400),
      jsonb_build_object('deviceId',member_device::text,'tileIndex',1,'rowIndex',0,'columnIndex',1,
        'cropLeft',0.5,'cropTop',0,'cropRight',0.725,'cropBottom',1,'outputWidth',1440,'outputHeight',3200)
    )
  );
  IF (mosaic_published->>'revision')::bigint<>2 OR mosaic_published->>'mosaic'<>'true' THEN
    RAISE EXCEPTION 'Atomic mosaic revision was not published';
  END IF;
  IF (SELECT count(*) FROM public.nurva_list_wallpaper_revisions(group_id,owner_device,repeat('a',64)))<>2 THEN
    RAISE EXCEPTION 'Remote wallpaper history did not include both revisions';
  END IF;
  IF (SELECT count(*) FROM public.nurva_mosaic_tiles mt WHERE mt.group_id IN (SELECT g.id FROM public.nurva_groups g WHERE g.owner_user_id=owner_id AND g.display_name='SQL smoke test') AND mt.revision=2)<>2 THEN
    RAISE EXCEPTION 'Atomic mosaic tile assignments were not stored';
  END IF;

  PERFORM set_config('request.jwt.claim.sub',member_id::text,false);
  sync_state := public.nurva_get_sync_state(group_id,member_device,repeat('c',64));
  IF (sync_state->'group'->>'currentRevision')::bigint<>2 OR
     (sync_state->'currentWallpaper'->>'revision')::bigint<>2 THEN
    RAISE EXCEPTION 'Reconnecting device did not receive the latest authoritative revision';
  END IF;
  IF NOT EXISTS (
    SELECT 1 FROM jsonb_array_elements(sync_state->'devices') AS device(item)
    WHERE item->>'id'=member_device::text AND (item->>'lastAppliedRevision')::bigint=1
  ) THEN RAISE EXCEPTION 'Offline device acknowledgement was not preserved'; END IF;
  IF NOT public.nurva_mark_revision_applied(group_id,member_device,repeat('c',64),2) THEN
    RAISE EXCEPTION 'Reconnecting device could not acknowledge the latest revision';
  END IF;
  IF NOT EXISTS(SELECT 1 FROM public.nurva_devices WHERE id=member_device AND last_applied_revision=2) THEN
    RAISE EXCEPTION 'Reconnected device did not persist the latest revision acknowledgement';
  END IF;

  PERFORM set_config('request.jwt.claim.sub',owner_id::text,false);
  sync_state := public.nurva_get_sync_state(group_id,owner_device,repeat('a',64));
  IF jsonb_array_length(sync_state->'mosaicTiles')<>2 THEN RAISE EXCEPTION 'Mosaic tiles missing from sync state'; END IF;
  IF NOT EXISTS(SELECT 1 FROM public.nurva_devices WHERE id=owner_device AND last_seen_at IS NOT NULL) THEN
    RAISE EXCEPTION 'Sync-state refresh did not update the device last-seen timestamp';
  END IF;
  IF NOT EXISTS (
    SELECT 1 FROM jsonb_array_elements(sync_state->'devices') AS device(item)
    WHERE item->>'id'=owner_device::text AND item->>'userId'=owner_id::text AND item->>'role'='owner'
  ) THEN RAISE EXCEPTION 'Device roster did not include owner identity and role'; END IF;
  IF NOT EXISTS (
    SELECT 1 FROM jsonb_array_elements(sync_state->'devices') AS device(item)
    WHERE item->>'id'=member_device::text AND item->>'userId'=member_id::text AND item->>'role'='editor'
  ) THEN RAISE EXCEPTION 'Device roster did not include invited member role'; END IF;

  theme_id := public.nurva_save_theme(group_id,owner_device,repeat('a',64),null,'Test theme','shared',jsonb_build_array(jsonb_build_object('revisionId',revision_id::text,'deviceId',null)),true);
  schedule_id := public.nurva_save_schedule(group_id,owner_device,repeat('a',64),null,theme_id,127,9,0,'UTC',true,false);
  IF schedule_id IS NULL THEN RAISE EXCEPTION 'Schedule not created'; END IF;
  SELECT next_run_at INTO schedule_next FROM public.nurva_schedules WHERE id=schedule_id;
  IF schedule_next IS NULL OR schedule_next<=now() THEN RAISE EXCEPTION 'Enabled schedule has no future run time'; END IF;
  IF public.nurva_next_schedule_at(64,2,30,'America/New_York','2026-03-08 06:00:00+00')
      <> '2026-03-08 07:30:00+00'::timestamptz THEN
    RAISE EXCEPTION 'Spring DST gap did not advance to the corresponding valid local time';
  END IF;
  IF public.nurva_next_schedule_at(64,1,30,'America/New_York','2026-11-01 05:45:00+00')
      <> '2026-11-01 06:30:00+00'::timestamptz THEN
    RAISE EXCEPTION 'Fall DST overlap did not choose the next future occurrence';
  END IF;
  IF public.nurva_next_schedule_at(64,2,30,'America/New_York','2026-03-09 12:00:00+00')
      <> '2026-03-15 06:30:00+00'::timestamptz THEN
    RAISE EXCEPTION 'A missed weekly schedule did not advance to its next future occurrence';
  END IF;
  UPDATE public.nurva_groups SET current_theme_id=NULL WHERE id=group_id;
  UPDATE public.nurva_schedules SET next_run_at=now()-interval '1 minute' WHERE id=schedule_id;
  schedule_runs := public.nurva_process_due_theme_schedules(group_id,owner_device,repeat('a',64));
  IF schedule_runs<>1 THEN RAISE EXCEPTION 'Due theme schedule was not processed exactly once'; END IF;
  IF (SELECT current_theme_id FROM public.nurva_groups WHERE id=group_id)<>theme_id THEN RAISE EXCEPTION 'Due schedule did not activate its theme'; END IF;
  IF (SELECT next_run_at FROM public.nurva_schedules WHERE id=schedule_id)<=now() THEN RAISE EXCEPTION 'Due schedule was not advanced to its next occurrence'; END IF;
  schedule_runs := public.nurva_process_due_theme_schedules(group_id,owner_device,repeat('a',64));
  IF schedule_runs<>0 THEN RAISE EXCEPTION 'A processed schedule ran twice'; END IF;
  sync_state := public.nurva_get_sync_state(group_id,owner_device,repeat('a',64));
  IF jsonb_array_length(sync_state->'schedules')<>1 THEN RAISE EXCEPTION 'Schedule missing from sync snapshot'; END IF;
  IF NOT EXISTS (SELECT 1 FROM jsonb_array_elements(sync_state->'themes') AS theme(item), jsonb_array_elements(item->'items') AS theme_item(item) WHERE theme_item.item->>'mimeType'='image/png') THEN RAISE EXCEPTION 'Theme wallpaper asset metadata missing from sync snapshot'; END IF;
  PERFORM public.nurva_save_mosaic_tiles(group_id,owner_device,repeat('a',64),1,jsonb_build_array(jsonb_build_object(
    'deviceId',owner_device::text,'tileIndex',0,'rowIndex',0,'columnIndex',0,
    'cropLeft',0,'cropTop',0,'cropRight',1,'cropBottom',1,'outputWidth',1080,'outputHeight',2400
  )));
  IF NOT public.nurva_remove_member(group_id,member_id,owner_device,repeat('a',64)) THEN RAISE EXCEPTION 'Member removal failed'; END IF;
  IF NOT EXISTS(SELECT 1 FROM public.nurva_devices WHERE id=member_device AND revoked_at IS NOT NULL) THEN RAISE EXCEPTION 'Removed member device not revoked'; END IF;

  PERFORM set_config('request.jwt.claim.sub',member_id::text,false);
  BEGIN
    PERFORM public.nurva_get_sync_state(group_id,member_device,repeat('c',64));
  EXCEPTION WHEN insufficient_privilege THEN denied:=true;
  END;
  IF NOT denied THEN RAISE EXCEPTION 'Removed member read group state'; END IF;

  PERFORM set_config('request.jwt.claim.sub',owner_id::text,false);
  denied:=false;
  BEGIN
    PERFORM public.nurva_publish_wallpaper_revision(group_id,owner_device,owner_id,asset_id,repeat('b',64),'image/png',24,4,4,'duplicate');
  EXCEPTION WHEN invalid_parameter_value THEN denied:=true;
  END;
  IF NOT denied THEN RAISE EXCEPTION 'Single-use upload could be published twice'; END IF;

  token := (SELECT invite_token FROM public.nurva_create_invite(
    group_id,owner_device,repeat('a',64),'viewer',now()+interval '1 hour',1
  ));
  PERFORM set_config('request.jwt.claim.sub',new_owner_id::text,false);
  PERFORM * FROM public.nurva_join_with_invite(token,new_owner_device,repeat('e',64),'New owner phone','lock','manual');

  denied:=false;
  BEGIN
    PERFORM public.nurva_transfer_group_ownership(group_id,owner_id,new_owner_device,repeat('e',64));
  EXCEPTION WHEN insufficient_privilege THEN denied:=true;
  END;
  IF NOT denied THEN RAISE EXCEPTION 'Non-owner transferred group ownership'; END IF;

  PERFORM set_config('request.jwt.claim.sub',owner_id::text,false);
  IF NOT public.nurva_transfer_group_ownership(group_id,new_owner_id,owner_device,repeat('a',64)) THEN
    RAISE EXCEPTION 'Group ownership transfer was not confirmed';
  END IF;
  IF (SELECT owner_user_id FROM public.nurva_groups WHERE id=group_id)<>new_owner_id THEN
    RAISE EXCEPTION 'Group owner was not updated';
  END IF;
  IF (SELECT m.role FROM public.nurva_group_members m WHERE m.group_id=smoke.group_id AND m.user_id=owner_id AND m.removed_at IS NULL)<>'admin' THEN
    RAISE EXCEPTION 'Previous owner did not retain admin access';
  END IF;
  IF (SELECT m.role FROM public.nurva_group_members m WHERE m.group_id=smoke.group_id AND m.user_id=new_owner_id AND m.removed_at IS NULL)<>'owner' THEN
    RAISE EXCEPTION 'Ownership was not assigned to the selected member';
  END IF;
  denied:=false;
  BEGIN
    PERFORM public.nurva_transfer_group_ownership(group_id,owner_id,owner_device,repeat('a',64));
  EXCEPTION WHEN insufficient_privilege THEN denied:=true;
  END;
  IF NOT denied THEN RAISE EXCEPTION 'Previous owner retained ownership-transfer authority'; END IF;

  PERFORM set_config('request.jwt.claim.sub',owner_id::text,false);
  denied:=false;
  BEGIN
    PERFORM public.nurva_begin_group_deletion(group_id,owner_device,repeat('a',64));
  EXCEPTION WHEN insufficient_privilege THEN denied:=true;
  END;
  IF NOT denied THEN RAISE EXCEPTION 'Previous owner deleted the transferred group'; END IF;

  PERFORM set_config('request.jwt.claim.sub',new_owner_id::text,false);
  denied:=false;
  BEGIN
    PERFORM public.nurva_prepare_account_deletion();
  EXCEPTION WHEN foreign_key_violation THEN denied:=true;
  END;
  IF NOT denied THEN RAISE EXCEPTION 'Account deletion proceeded while the user still owned a group'; END IF;

  PERFORM set_config('request.jwt.claim.sub',owner_id::text,false);
  IF NOT public.nurva_prepare_account_deletion() THEN
    RAISE EXCEPTION 'Account deletion preparation was not confirmed';
  END IF;
  IF EXISTS(SELECT 1 FROM public.nurva_wallpaper_revisions WHERE created_by=owner_id) OR
     EXISTS(SELECT 1 FROM public.nurva_themes WHERE created_by=owner_id) OR
     EXISTS(SELECT 1 FROM public.nurva_invites WHERE created_by=owner_id) THEN
    RAISE EXCEPTION 'Account-owned attribution was not anonymized before deletion';
  END IF;
  DELETE FROM auth.users WHERE id=owner_id;
  IF EXISTS(SELECT 1 FROM public.nurva_group_members m WHERE m.group_id=smoke.group_id AND m.user_id=owner_id) OR
     EXISTS(SELECT 1 FROM public.nurva_devices d WHERE d.id=owner_device) THEN
    RAISE EXCEPTION 'Account deletion did not remove memberships and devices';
  END IF;
  IF EXISTS(SELECT 1 FROM public.nurva_wallpaper_revisions r WHERE r.group_id=smoke.group_id AND r.created_by<>new_owner_id) OR
     EXISTS(SELECT 1 FROM public.nurva_themes t WHERE t.group_id=smoke.group_id AND t.created_by<>new_owner_id) OR
     EXISTS(SELECT 1 FROM public.nurva_invites i WHERE i.group_id=smoke.group_id AND i.created_by<>new_owner_id) THEN
    RAISE EXCEPTION 'Shared group history did not retain anonymized attribution';
  END IF;

  PERFORM set_config('request.jwt.claim.sub',new_owner_id::text,false);
  sync_state := public.nurva_get_sync_state(group_id,new_owner_device,repeat('e',64));
  IF sync_state->'group'->>'ownerUserId'<>new_owner_id::text THEN
    RAISE EXCEPTION 'New owner could not read the transferred group';
  END IF;

  PERFORM set_config('request.jwt.claim.sub',new_owner_id::text,false);
  deletion_paths := public.nurva_begin_group_deletion(group_id,new_owner_device,repeat('e',64));
  IF cardinality(deletion_paths)<>2 THEN RAISE EXCEPTION 'Group deletion did not enumerate all private wallpaper objects'; END IF;
  denied:=false;
  BEGIN
    PERFORM public.nurva_get_sync_state(group_id,new_owner_device,repeat('e',64));
  EXCEPTION WHEN insufficient_privilege THEN denied:=true;
  END;
  IF NOT denied THEN RAISE EXCEPTION 'Deleting group remained available to sync'; END IF;
  denied:=false;
  BEGIN
    INSERT INTO public.nurva_pending_uploads(asset_id,group_id,user_id,device_id,storage_path,expires_at)
      VALUES('30000000-0000-4000-8000-000000000003',group_id,new_owner_id,new_owner_device,
        group_id::text||'/late-upload',now()+interval '1 hour');
  EXCEPTION WHEN object_not_in_prerequisite_state THEN denied:=true;
  END;
  IF NOT denied THEN RAISE EXCEPTION 'New upload authorization was accepted during group deletion'; END IF;
  DELETE FROM storage.objects
  WHERE bucket_id='nurva-wallpapers' AND name=deletion_paths[1];
  deletion_paths := public.nurva_begin_group_deletion(group_id,new_owner_device,repeat('e',64));
  IF cardinality(deletion_paths)<>1 THEN RAISE EXCEPTION 'Retry did not resume from remaining private objects'; END IF;
  DELETE FROM storage.objects WHERE bucket_id='nurva-wallpapers' AND name=ANY(deletion_paths);
  IF NOT public.nurva_finalize_group_deletion(group_id) THEN RAISE EXCEPTION 'Group deletion finalization failed'; END IF;
  IF EXISTS(SELECT 1 FROM public.nurva_groups WHERE id=group_id) THEN RAISE EXCEPTION 'Deleted group remains in the database'; END IF;
  IF has_function_privilege('authenticated','public.nurva_finalize_group_deletion(uuid)','EXECUTE') THEN
    RAISE EXCEPTION 'Authenticated users can finalize group deletions directly';
  END IF;
  IF NOT has_function_privilege('service_role','public.nurva_finalize_group_deletion(uuid)','EXECUTE') THEN
    RAISE EXCEPTION 'Service role cannot finalize group deletions';
  END IF;
END $test$;
