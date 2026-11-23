const google = 'https://airquality.googleapis.com/v1/currentConditions:lookup';
const center = { latitude: -6.5971, longitude: 106.8060 };
export function readGoogleAir(value) {
  const index = value?.indexes?.find(x => x.code === 'uaqi');
  if (value?.regionCode?.toUpperCase() !== 'ID' || !Number.isFinite(Date.parse(value.dateTime)) ||
      !Number.isInteger(index?.aqi) || index.aqi < 0 || index.aqi > 100 ||
      typeof index.category !== 'string' || !index.category.trim()) throw new Error('invalid Google response');
  return {aqi:index.aqi, category:index.category, time:value.dateTime};
}

// Mount only behind pilot authentication and a server-side quota. No arbitrary coordinates or URLs.
function roundedArea(url) {
  const fields = [...new URL(url).searchParams];
  if (fields.length !== 2) return null;
  const point = Object.fromEntries(fields);
  if (![point.lat, point.lon].every(value => typeof value === 'string' && /^-?\d{1,3}(?:\.\d{1,2})?$/.test(value))) return null;
  const latitude = Number(point.lat), longitude = Number(point.lon);
  return Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180 ? {latitude, longitude} : null;
}

export function airHandler({key, authorize, request=fetch, area=false, claim}) {
  return async function handle(incoming) {
    const json = (body,status) => Response.json(body,{status,headers:{'Cache-Control':'no-store'}});
    if (incoming.method !== 'GET') return json({error:'method_not_allowed'},405);
    if (!key || typeof authorize !== 'function' || (area && typeof claim !== 'function')) return json({error:'not_configured'},503);
    try {
      if (!await authorize(incoming)) return json({error:'unauthorized'},401);
      const location = area ? roundedArea(incoming.url) : center;
      if (!location) return json({error:'invalid_area'},400);
      if (claim && !await claim()) return json({error:'rate_limit'},429);
      const response = await request(google, {method:'POST',redirect:'error',signal:AbortSignal.timeout(7000),
        headers:{'Content-Type':'application/json','X-Goog-Api-Key':key}, body:JSON.stringify({location,languageCode:'id',universalAqi:true})});
      if (!response.ok) return json({error:'provider_unavailable'},502);
      return json(readGoogleAir(await response.json()),200);
    } catch { return json({error:'provider_unavailable'},502); }
  };
}
