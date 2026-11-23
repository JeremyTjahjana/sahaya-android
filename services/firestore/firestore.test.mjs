import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { after, before, beforeEach, test } from 'node:test';
import { assertFails, assertSucceeds, initializeTestEnvironment } from '@firebase/rules-unit-testing';
import {
  collection, deleteDoc, doc, FieldPath, getDocFromServer, getDocsFromServer, limit, query,
  runTransaction, serverTimestamp, setDoc, setLogLevel, Timestamp, updateDoc, writeBatch,
} from 'firebase/firestore';

const PROJECT_ID = 'demo-sahaya-pilot-rules';
const PROPOSAL = 'restProposals/warung';
const PUBLIC = 'publicRestPlaces/warung';
const AUTHOR = 'author';
const REVIEWERS = ['reviewer-1', 'reviewer-2', 'reviewer-3', 'reviewer-4', 'reviewer-5', 'reviewer-6'];
const payload = {
  name: 'Warung Contoh', category: 'Food', lat: -6.6, lon: 106.8,
  facilities: ['shade', 'parking'], priceMin: 0, priceMax: 15000, note: '',
};
let env;

before(async () => {
  const address = process.env.FIRESTORE_EMULATOR_HOST?.match(/^(127\.0\.0\.1|localhost):(\d{1,5})$/);
  assert.ok(address && Number(address[2]) > 0 && Number(address[2]) <= 65535,
    'Set FIRESTORE_EMULATOR_HOST to a dedicated local Firestore emulator, e.g. 127.0.0.1:8080');
  setLogLevel('silent');
  const rules = await readFile(new URL('../../firestore.rules', import.meta.url), 'utf8');
  env = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { host: address[1], port: Number(address[2]), rules },
  });
});
beforeEach(() => env.clearFirestore());
after(() => env?.cleanup());

function client(uid, provider = 'google.com') {
  return env.authenticatedContext(uid, { firebase: { sign_in_provider: provider } }).firestore();
}

function guest() {
  return env.unauthenticatedContext().firestore();
}

function submit(db, overrides = {}) {
  return setDoc(doc(db, PROPOSAL), {
    payload, authorUid: AUTHOR, votes: {}, createdAt: serverTimestamp(), ...overrides,
  });
}

function get(db, path) {
  return getDocFromServer(doc(db, path));
}

test('a Google user outside the pilot can submit and read their own pending proposal', async () => {
  const author = client(AUTHOR);
  await assertSucceeds(submit(author));
  const proposal = (await assertSucceeds(get(author, PROPOSAL))).data();
  assert.deepEqual(proposal.payload, payload);
  assert.equal(proposal.authorUid, AUTHOR);
  assert.deepEqual(proposal.votes, {});
  assert.ok(proposal.createdAt instanceof Timestamp);
});

test('guest and non-Google sessions cannot submit', async () => {
  await assertFails(submit(guest()));
  await assertFails(submit(client(AUTHOR, 'password')));
});

test('submissions cannot forge ownership, votes, or timestamps, or add extra fields', async () => {
  const author = client(AUTHOR);
  for (const overrides of [
    { authorUid: REVIEWERS[0] }, { votes: { [REVIEWERS[0]]: true } }, { votes: [] },
    { createdAt: Timestamp.fromMillis(0) }, { status: 'published' },
  ]) {
    await assertFails(submit(author, overrides));
  }
});

test('submissions accept each category, global coordinate boundaries and a wholly unknown price', async () => {
  for (const [i, category] of ['Food', 'Coffee', 'Shop', 'Toilet'].entries()) {
    const data = { ...payload, category, lat: i % 2 ? 90 : -90, lon: i % 2 ? 180 : -180,
      name: 'a'.repeat(80), facilities: [], priceMin: null, priceMax: null, note: 'a'.repeat(240) };
    await assertSucceeds(setDoc(doc(client(AUTHOR), `restProposals/place-${i}`), {
      payload: data, authorUid: AUTHOR, votes: {}, createdAt: serverTimestamp(),
    }));
  }
});

test('submissions reject invalid or extra payload fields', async () => {
  const author = client(AUTHOR);
  for (const overrides of [
    { name: '' }, { name: ' \t\n' }, { name: 'a'.repeat(81) }, { category: 'food' },
    { lat: -90.1 }, { lon: 180.1 }, { lat: '-6.6' }, { lat: NaN },
    { facilities: ['shade', 'shade'] }, { facilities: ['unknown'] }, { facilities: [true] },
    { priceMin: null }, { priceMin: -1 }, { priceMin: 15001 }, { priceMax: 15000.5 },
    { priceMax: 10000001 }, { note: true }, { note: 'a'.repeat(241) },
    { photo: 'not accepted' }, { route: [{ lat: -6.6, lon: 106.8 }] },
  ]) {
    await assertFails(submit(author, { payload: { ...payload, ...overrides } }));
  }
  const { note, ...missingNote } = payload;
  await assertFails(submit(author, { payload: missingNote }));
});

async function seedEntries(entries) {
  await env.withSecurityRulesDisabled(async context => {
    const db = context.firestore();
    const batch = writeBatch(db);
    for (const [path, data] of entries) batch.set(doc(db, path), data);
    await batch.commit();
  });
}

function pilot(uid) {
  return `pilotDrivers/${uid}`;
}

test('pilot enrollment is an authenticated self-get only; clients cannot change it', async () => {
  const [uid, other] = REVIEWERS;
  await seedEntries([[pilot(uid), { active: true }], [pilot(other), { active: false }]]);
  const reviewer = client(uid);
  assert.deepEqual((await assertSucceeds(get(reviewer, pilot(uid)))).data(), { active: true });
  assert.deepEqual((await assertSucceeds(get(client(other), pilot(other)))).data(), { active: false });
  assert.equal((await assertSucceeds(get(client(AUTHOR), pilot(AUTHOR)))).exists(), false);
  await assertFails(get(guest(), pilot(uid)));
  await assertFails(get(reviewer, pilot(other)));
  await assertFails(getDocsFromServer(query(collection(reviewer, 'pilotDrivers'), limit(50))));
  await assertFails(setDoc(doc(client(AUTHOR), pilot(AUTHOR)), { active: true }));
  await assertFails(updateDoc(doc(client(other), pilot(other)), { active: true }));
  await assertFails(deleteDoc(doc(reviewer, pilot(uid))));
});

test('only the author or active pilots can get a private proposal', async () => {
  const [active, inactive] = REVIEWERS;
  const author = client(AUTHOR);
  await submit(author);
  await seedEntries([[pilot(active), { active: true }], [pilot(inactive), { active: false }]]);
  assert.ok((await assertSucceeds(get(client(active), PROPOSAL))).exists());
  assert.ok((await assertSucceeds(get(author, PROPOSAL))).exists());
  await assertFails(get(client(inactive), PROPOSAL));
  await assertFails(get(client('outsider'), PROPOSAL));
  await assertFails(get(guest(), PROPOSAL));
});

test('a Google user can read a missing proposal and create it in a transaction', async () => {
  const author = client(AUTHOR);
  await assertFails(get(client(AUTHOR, 'password'), PROPOSAL));
  await assertFails(get(guest(), PROPOSAL));
  await assertSucceeds(runTransaction(author, async tx => {
    const ref = doc(author, PROPOSAL);
    assert.equal((await tx.get(ref)).exists(), false);
    tx.set(ref, { payload, authorUid: AUTHOR, votes: {}, createdAt: serverTimestamp() });
  }));
  await assertFails(get(client('outsider'), PROPOSAL));
});

test('only active pilots can query proposals, with an explicit limit at most 50', async () => {
  const [active, inactive] = REVIEWERS;
  const author = client(AUTHOR);
  await submit(author);
  await seedEntries([[pilot(active), { active: true }], [pilot(inactive), { active: false }]]);
  const inbox = db => collection(db, 'restProposals');
  const reviewer = client(active);
  const result = await assertSucceeds(getDocsFromServer(query(inbox(reviewer), limit(50))));
  assert.deepEqual(result.docs.map(snap => snap.id), ['warung']);
  await assertFails(getDocsFromServer(inbox(reviewer)));
  await assertFails(getDocsFromServer(query(inbox(reviewer), limit(51))));
  for (const db of [author, client(inactive), client('outsider'), guest()]) {
    await assertFails(getDocsFromServer(query(inbox(db), limit(50))));
  }
});

async function setupVoting() {
  await submit(client(AUTHOR));
  await seedEntries([...REVIEWERS, AUTHOR].map(uid => [pilot(uid), { active: true }]));
}

function vote(uid, db = client(uid)) {
  return updateDoc(doc(db, PROPOSAL), new FieldPath('votes', uid), true);
}

async function voteFour() {
  for (const uid of REVIEWERS.slice(0, 4)) await assertSucceeds(vote(uid));
}

test('four different reviewers can vote, without making a public place', async () => {
  await setupVoting();
  for (const [index, uid] of REVIEWERS.slice(0, 4).entries()) {
    await assertSucceeds(vote(uid));
    assert.deepEqual((await get(client(AUTHOR), PROPOSAL)).data().votes,
      Object.fromEntries(REVIEWERS.slice(0, index + 1).map(id => [id, true])));
    assert.equal((await assertSucceeds(get(guest(), PUBLIC))).exists(), false);
    const publicList = await assertSucceeds(
      getDocsFromServer(query(collection(guest(), 'publicRestPlaces'), limit(50))));
    assert.equal(publicList.size, 0);
  }
});

test('votes require an active Google reviewer other than the author', async () => {
  await setupVoting();
  const [reviewer, revoked] = REVIEWERS;
  await seedEntries([[pilot(revoked), { active: false }]]);
  await assertFails(vote(AUTHOR));
  await assertFails(vote('outsider'));
  await assertFails(vote(revoked));
  await assertFails(vote(reviewer, client(reviewer, 'password')));
  await assertFails(vote(reviewer, guest()));
  assert.deepEqual((await get(client(AUTHOR), PROPOSAL)).data().votes, {});
});

test('reviewers cannot replay, impersonate, change or remove a vote or mutate a proposal', async () => {
  await setupVoting();
  const [first, second, third] = REVIEWERS;
  await assertSucceeds(vote(first));
  await assertFails(vote(first));
  await assertFails(vote(third, client(second)));
  const ref = doc(client(second), PROPOSAL);
  for (const votes of [
    { [second]: true },
    { [first]: false, [second]: true },
    { [first]: true, [second]: 'true' },
    { [first]: true, [second]: true, [third]: true },
  ]) {
    await assertFails(updateDoc(ref, { votes }));
  }
  for (const change of [
    { 'payload.note': 'different' }, { authorUid: second },
    { createdAt: Timestamp.fromMillis(0) }, { status: 'published' },
  ]) {
    await assertFails(updateDoc(ref, { [`votes.${second}`]: true, ...change }));
  }
  await assertFails(deleteDoc(ref));
  await assertFails(deleteDoc(doc(client(AUTHOR), PROPOSAL)));
  assert.deepEqual((await get(client(AUTHOR), PROPOSAL)).data().votes, { [first]: true });
});

test('guests can get a public place or list at most 50, but cannot write it', async () => {
  await seedEntries([[PUBLIC, payload]]);
  const db = guest();
  assert.deepEqual((await assertSucceeds(get(db, PUBLIC))).data(), payload);
  assert.deepEqual((await assertSucceeds(getDocsFromServer(
    query(collection(db, 'publicRestPlaces'), limit(50))))).docs.map(snap => snap.data()), [payload]);
  await assertFails(getDocsFromServer(collection(db, 'publicRestPlaces')));
  await assertFails(getDocsFromServer(query(collection(db, 'publicRestPlaces'), limit(51))));
  await assertFails(setDoc(doc(db, 'publicRestPlaces/forged'), payload));
  await assertFails(updateDoc(doc(db, PUBLIC), { name: 'Tampered' }));
  await assertFails(deleteDoc(doc(db, PUBLIC)));
});

function ballotAndPublish(uid, data = payload, path = PUBLIC) {
  const db = client(uid);
  const batch = writeBatch(db);
  batch.update(doc(db, PROPOSAL), new FieldPath('votes', uid), true);
  batch.set(doc(db, path), data);
  return batch.commit();
}

test('the fifth reviewer must publish the exact flat payload in the same transaction', async () => {
  await setupVoting();
  await voteFour();
  const uid = REVIEWERS[4];
  await assertFails(vote(uid));
  const db = client(uid);
  await assertFails(setDoc(doc(db, PUBLIC), payload));
  assert.equal(Object.keys((await get(client(AUTHOR), PROPOSAL)).data().votes).length, 4);
  assert.equal((await get(guest(), PUBLIC)).exists(), false);

  await assertSucceeds(runTransaction(db, async tx => {
    const proposal = doc(db, PROPOSAL);
    const snapshot = await tx.get(proposal);
    tx.update(proposal, new FieldPath('votes', uid), true);
    tx.set(doc(db, PUBLIC), snapshot.data().payload);
  }));
  assert.deepEqual((await get(guest(), PUBLIC)).data(), payload);
  assert.deepEqual((await get(client(AUTHOR), PROPOSAL)).data().votes,
    Object.fromEntries(REVIEWERS.slice(0, 5).map(id => [id, true])));
  await assertFails(get(client('outsider'), PROPOSAL));
  await assertFails(vote(REVIEWERS[5]));
  await assertFails(ballotAndPublish(REVIEWERS[5]));
  await assertFails(updateDoc(doc(db, PUBLIC), { name: 'Changed' }));
  await assertFails(deleteDoc(doc(db, PUBLIC)));
});

test('an early or malformed publication rolls back the entire vote batch', async () => {
  await setupVoting();
  await assertFails(ballotAndPublish(REVIEWERS[0]));
  assert.deepEqual((await get(client(AUTHOR), PROPOSAL)).data().votes, {});
  await voteFour();
  const last = REVIEWERS[4];
  for (const data of [
    { ...payload, name: 'Changed' }, { ...payload, authorUid: AUTHOR },
    { ...payload, votes: { [last]: true } }, { ...payload, createdAt: serverTimestamp() }, { payload },
  ]) {
    await assertFails(ballotAndPublish(last, data));
  }
  await assertFails(ballotAndPublish(last, payload, 'publicRestPlaces/wrong-id'));
  assert.equal(Object.keys((await get(client(AUTHOR), PROPOSAL)).data().votes).length, 4);
  assert.equal((await get(guest(), PUBLIC)).exists(), false);
  assert.equal((await get(guest(), 'publicRestPlaces/wrong-id')).exists(), false);
});

test('a pre-existing public row cannot satisfy or be overwritten by a fifth vote', async () => {
  await setupVoting();
  await voteFour();
  await seedEntries([[PUBLIC, payload]]);
  await assertFails(vote(REVIEWERS[4]));
  await assertFails(ballotAndPublish(REVIEWERS[4]));
  assert.equal(Object.keys((await get(client(AUTHOR), PROPOSAL)).data().votes).length, 4);
});

test('competing fifth reviews produce exactly one committed vote and projection', async () => {
  await setupVoting();
  await voteFour();
  const contenders = REVIEWERS.slice(4);
  const results = await Promise.allSettled(contenders.map(uid => ballotAndPublish(uid)));
  assert.equal(results.filter(r => r.status === 'fulfilled').length, 1);
  const loser = results.find(r => r.status === 'rejected');
  assert.equal(loser.reason.code, 'permission-denied');
  const winner = contenders[results.findIndex(r => r.status === 'fulfilled')];
  const votes = (await get(client(AUTHOR), PROPOSAL)).data().votes;
  assert.deepEqual(votes, Object.fromEntries([...REVIEWERS.slice(0, 4), winner].map(id => [id, true])));
  const published = await getDocsFromServer(query(collection(guest(), 'publicRestPlaces'), limit(50)));
  assert.deepEqual(published.docs.map(snap => [snap.id, snap.data()]), [['warung', payload]]);
});

test('unmatched paths and subcollections are denied', async () => {
  const db = client(AUTHOR);
  for (const path of ['unknown/secret', `${PROPOSAL}/private/data`, `${PUBLIC}/private/data`]) {
    await seedEntries([[path, { hidden: true }]]);
    await assertFails(get(db, path));
    await assertFails(setDoc(doc(db, path), { hidden: false }));
  }
});
