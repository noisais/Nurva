import { errorResponse, getContext, HttpError, isUuid, jsonResponse, readJson, requirePost } from "../_shared/nurva.ts";

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") {
    return new Response("ok", {
      headers: {
        "Access-Control-Allow-Origin": "*",
        "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-client-info",
        "Access-Control-Allow-Methods": "POST, OPTIONS",
      },
    });
  }
  try {
    requirePost(req);
    const body = await readJson(req);
    const { user, userClient, admin } = await getContext(req);
    const { groupId, deviceId, deviceSecret } = body;
    if (
      !isUuid(groupId) || !isUuid(deviceId) ||
      typeof deviceSecret !== "string" || deviceSecret.length < 32 || deviceSecret.length > 256
    ) {
      throw new HttpError("Invalid group deletion request", 400);
    }

    const { data: existingGroup, error: groupError } = await admin.from("nurva_groups")
      .select("id")
      .eq("id", groupId)
      .maybeSingle();
    if (groupError) throw new HttpError("Could not check group deletion status", 502);
    if (!existingGroup) return jsonResponse({ deleted: true, groupId });

    const { data: paths, error: prepareError } = await userClient.rpc("nurva_begin_group_deletion", {
      p_group: groupId,
      p_device: deviceId,
      p_secret: deviceSecret,
    });
    if (prepareError || !Array.isArray(paths) || paths.some((path) =>
      typeof path !== "string" || !path.startsWith(`${groupId}/`)
    )) {
      const { data: currentGroup, error: currentGroupError } = await admin.from("nurva_groups")
        .select("id")
        .eq("id", groupId)
        .maybeSingle();
      if (!currentGroupError && !currentGroup) return jsonResponse({ deleted: true, groupId });
      throw new HttpError("Could not authorize group deletion", 403);
    }

    const { data: activeUploads, error: uploadsError } = await admin.from("nurva_pending_uploads")
      .select("asset_id")
      .eq("group_id", groupId)
      .is("consumed_at", null)
      .gt("expires_at", new Date().toISOString())
      .limit(1);
    if (uploadsError) throw new HttpError("Could not check pending wallpaper uploads", 502);
    if (activeUploads?.length) {
      throw new HttpError("A wallpaper upload is still authorized. Retry group deletion after it expires.", 409);
    }

    for (let offset = 0; offset < paths.length; offset += 100) {
      const batch = paths.slice(offset, offset + 100);
      const { data, error } = await admin.storage.from("nurva-wallpapers").remove(batch);
      if (error || !data || data.length !== batch.length) {
        throw new HttpError("Group storage cleanup is incomplete. Retry deletion to continue.", 502);
      }
    }

    const { data: deleted, error: deleteError } = await admin.rpc("nurva_finalize_group_deletion", {
      p_group: groupId,
    });
    if (deleteError || deleted !== true) {
      throw new HttpError("Group files were removed, but database cleanup did not finish. Retry deletion.", 502);
    }
    return jsonResponse({ deleted: true, groupId, requestedBy: user.id });
  } catch (error) {
    return errorResponse(error);
  }
});
