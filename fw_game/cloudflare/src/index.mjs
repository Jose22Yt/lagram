import { MAX_LEVELS, PairRoom, parsePairId } from "./room_do.mjs";

export { PairRoom };

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type",
};

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }

    if (request.method === "GET" && url.pathname === "/health") {
      return Response.json(
        {
          ok: true,
          service: "lagram-fw-cloudflare",
          protocol: 3,
          levels: MAX_LEVELS,
        },
        { headers: CORS_HEADERS }
      );
    }

    if (request.method === "GET" && url.pathname.startsWith("/api/progress/")) {
      let rawId;
      try {
        rawId = decodeURIComponent(url.pathname.slice("/api/progress/".length));
      } catch {
        return Response.json({ ok: false, error: "pair_id inválido" }, { status: 400, headers: CORS_HEADERS });
      }
      const parsed = parsePairId(rawId);
      if (!parsed) {
        return Response.json({ ok: false, error: "pair_id inválido" }, { status: 400, headers: CORS_HEADERS });
      }
      const id = env.PAIR_ROOM.idFromName(parsed.pairId);
      const stub = env.PAIR_ROOM.get(id);
      const doReq = new Request(`${url.origin}/api/progress/${parsed.pairId}?pair=${parsed.pairId}`);
      const resp = await stub.fetch(doReq);
      const body = await resp.text();
      return new Response(body, {
        status: resp.status,
        headers: { ...CORS_HEADERS, "Content-Type": "application/json; charset=utf-8" },
      });
    }

    if (url.pathname === "/ws" || url.pathname === "/") {
      const rawPair = url.searchParams.get("pair") || "";
      const parsed = parsePairId(rawPair);
      if (!parsed) {
        return Response.json(
          { ok: false, error: "Se requiere ?pair=fw_<idA>_<idB>" },
          { status: 400, headers: CORS_HEADERS }
        );
      }
      const id = env.PAIR_ROOM.idFromName(parsed.pairId);
      const stub = env.PAIR_ROOM.get(id);
      return stub.fetch(request);
    }

    return Response.json({ ok: false, error: "not_found" }, { status: 404, headers: CORS_HEADERS });
  },
};
