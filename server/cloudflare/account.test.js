import test from 'node:test';
import assert from 'node:assert/strict';
import { DatabaseSync } from 'node:sqlite';
import { readFileSync } from 'node:fs';
import { deleteAccount } from './account.js';
import { handle } from './worker.js';

test('cloud account deletion removes only that account and its participation', async t => {
  const db = new DatabaseSync(':memory:');
  t.after(() => db.close());
  db.exec(readFileSync(new URL('schema.sql', import.meta.url), 'utf8'));
  const d1 = {
    prepare:sql => ({bind:key => () => db.prepare(sql).run(key)}),
    batch:async ops => ops.forEach(run => run()),
  };
  const row = (table,key,value) => db.prepare("INSERT INTO openwatch_rows VALUES(?,?,?,?,'','')")
    .run(table,key,value.userId ?? null,JSON.stringify(value));
  for (const name of ['alice','bob']) {
    db.prepare("INSERT INTO openwatch_sessions VALUES(?,?,'','',42)").run(name[0].repeat(64),name);
    row('profiles',name,{userId:name});
    row('contact_hashes',name,{userId:name});
  }
  row('friendships','f',{userA:'bob',userB:'alice'});
  row('shares','s',{ownerId:'alice',viewerId:'bob'});
  row('nudges','n',{fromId:'bob',toId:'alice'});
  row('challenges','single',{creatorId:'alice',memberIds:['alice'],invitedIds:['bob']});
  row('challenges','multi',{creatorId:'alice',memberIds:['alice','bob'],invitedIds:['cam'],winnerIds:['bob'],
    results:JSON.stringify([{userId:'alice',score:20},{userId:'bob',score:30}])});
  row('challenges','other',{creatorId:'bob',memberIds:['bob'],invitedIds:['alice'],winnerIds:[],results:null});
  await deleteAccount(d1,'alice');
  const rows = db.prepare('select * from openwatch_rows').all();
  assert.equal(rows.length,4);
  assert.equal(JSON.stringify(rows).includes('alice'),false);
  assert.equal(db.prepare('select user_id from openwatch_sessions').get().user_id,'bob');
  const multi = JSON.parse(rows.find(r => r.row_id==='multi').data);
  assert.equal(multi.creatorId,'bob');
  assert.deepEqual(JSON.parse(multi.results),[{userId:'bob',score:30}]);
  assert.deepEqual(multi.invitedIds,['cam']);
  assert.equal(JSON.parse(rows.find(r => r.row_id==='other').data).results,null);
});

test('deletion always requires explicit confirmation and a second Google check', async () => {
  const env = {DB:{},OPENWATCH_ENABLED:'true',GOOGLE_WEB_CLIENT_ID:'test',LOGIN_LIMITER:{limit:async()=>({success:true})}};
  const ask = data => handle(new Request('https://example.invalid/account/delete',{
    method:'POST',headers:{authorization:'Bearer ow_'+'b'.repeat(64),'content-type':'application/json'},
    body:JSON.stringify(data),
  }),env,{},async()=>({$id:'bob',email:'bob@example.invalid'}));
  assert.equal((await ask({})).status,400);
  assert.equal((await ask({idToken:'invalid',confirm:'delete'})).status,403);
});
