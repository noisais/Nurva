import { errorResponse, getContext, HttpError, jsonResponse, readJson, requirePost } from "../_shared/nurva.ts";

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
    await readJson(req);
    const { user, userClient, admin } = await getContext(req);
    const { data: prepared, error: prepareError } = await userClient.rpc("nurva_prepare_account_deletion");
    if (prepareError) {
      if (prepareError.message.includes("Transfer ownership or delete your groups")) {
        throw new HttpError("Transfer ownership or delete your groups before deleting your account.", 409);
      }
      throw new HttpError("Could not prepare account data for deletion", 502);
    }
    if (prepared !== true) throw new HttpError("Could not prepare account data for deletion", 502);

    const { error: deleteError } = await admin.auth.admin.deleteUser(user.id);
    if (deleteError) throw new HttpError("Account deletion could not be completed", 502);
    return jsonResponse({ deleted: true });
  } catch (error) {
    return errorResponse(error);
  }
});
