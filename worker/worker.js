const ALLOWED_PREFIXES = [
  "/3/search/",
  "/3/movie/",
  "/3/tv/",
  "/3/configuration",
  "/3/find/",
  "/3/trending/",
  "/3/discover/",
  "/3/person/",
  "/3/genre/",
];

export default {
  async fetch(request, env, ctx) {
    if (request.method !== "GET") {
      return new Response("Method Not Allowed", { status: 405 });
    }

    const clientKey = request.headers.get("X-MonoTV-Key");
    if (!env.MONOTV_WORKER_KEY || clientKey !== env.MONOTV_WORKER_KEY) {
      return new Response("Unauthorized", { status: 401 });
    }

    const url = new URL(request.url);
    const isAllowed = ALLOWED_PREFIXES.some((prefix) => url.pathname.startsWith(prefix));
    if (!isAllowed) {
      return new Response("Not Found", { status: 404 });
    }

    const tmdbUrl = new URL(`https://api.themoviedb.org${url.pathname}${url.search}`);
    tmdbUrl.searchParams.set("api_key", env.TMDB_API_KEY);

    const cache = caches.default;
    const cacheKey = new Request(url.toString(), { method: "GET" });
    let response = await cache.match(cacheKey);
    if (response) return response;

    const upstream = await fetch(tmdbUrl.toString(), {
      headers: { Accept: "application/json" },
    });

    response = new Response(upstream.body, upstream);
    if (upstream.ok) {
      response.headers.set("Cache-Control", "public, max-age=86400"); // 24h edge cache
      ctx.waitUntil(cache.put(cacheKey, response.clone()));
    }
    return response;
  },
};
