import {test} from 'node:test';
import assert from 'node:assert/strict';
import { readGoogleAir } from './handler.mjs';
test('selects Universal AQI and preserves Google observation time',()=>assert.deepEqual(readGoogleAir({regionCode:'ID',dateTime:'2026-11-23T05:00:00Z',indexes:[{code:'other',aqi:1},{code:'uaqi',aqi:62,category:'Good'}]}),{aqi:62,category:'Good',time:'2026-11-23T05:00:00Z'}));
test('does not accept missing or invalid readings',()=>{assert.throws(()=>readGoogleAir({indexes:[]})); assert.throws(()=>readGoogleAir({regionCode:'ID',dateTime:'2026-11-23T05:00:00Z',indexes:[{code:'uaqi',aqi:101,category:'Good'}]}));});

test('denied callers do not reach Google',async()=>{ const {airHandler}=await import('./handler.mjs'); const handle=airHandler({key:'fixture',authorize:async()=>false,request:()=>assert.fail('provider must not be called')}); assert.equal((await handle(new Request('https://example.test/air'))).status,401); });

test('sends only the fixed city center and exposes no provider key',async()=>{
  const {airHandler}=await import('./handler.mjs');
  const handle=airHandler({key:'fixture',authorize:async()=>true,request:async(url,options)=>{
    assert.equal(url,'https://airquality.googleapis.com/v1/currentConditions:lookup');
    assert.equal(options.headers['X-Goog-Api-Key'],'fixture');
    assert.deepEqual(JSON.parse(options.body).location,{latitude:-6.5971,longitude:106.806});
    return Response.json({regionCode:'id',dateTime:'2026-11-23T05:00:00Z',indexes:[{code:'uaqi',aqi:62,category:'Good'}]});
  }});
  const response=await handle(new Request('https://example.test/air?latitude=30'));
  assert.equal(response.status,200); assert.equal(response.headers.get('Cache-Control'),'no-store');
  assert.deepEqual(await response.json(),{aqi:62,category:'Good',time:'2026-11-23T05:00:00Z'});
});

test('private area lookup forwards only an approved rounded point', async () => {
  const {airHandler} = await import('./handler.mjs');
  let calls = 0;
  const handle = airHandler({key:'fixture', authorize:()=>true, area:true, claim:()=>true,
    request: async (_, {body}) => {
      calls++;
      assert.deepEqual(JSON.parse(body).location, {latitude:-6.56, longitude:106.81});
      return Response.json({regionCode:'ID',dateTime:'2026-11-23T05:00:00Z',indexes:[{code:'uaqi',aqi:62,category:'Good'}]});
    }});
  assert.equal((await handle(new Request('https://example.test/air?lat=-6.56&lon=106.81'))).status,200);
  for (const query of ['', '?lat=-6.561&lon=106.81', '?lat=-6.56&lon=106.81&lat=-6.55', '?lat=100&lon=106.81']) {
    assert.equal((await handle(new Request('https://example.test/air'+query))).status,400);
  }
  assert.equal(calls,1);
});

test('private area lookup never calls Google after its rate limit', async () => {
  const {airHandler} = await import('./handler.mjs');
  const handle = airHandler({key:'fixture', authorize:()=>true, area:true, claim:()=>false,
    request:()=>assert.fail('quota must be checked before calling Google')});
  assert.equal((await handle(new Request('https://example.test/air?lat=-6.56&lon=106.81'))).status,429);
});
